package blue.mariner.mariner.party

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.events.ViewerInvalidationTarget
import blue.mariner.mariner.core.playback.party.PartyDetail
import blue.mariner.mariner.core.playback.party.PartyState
import blue.mariner.mariner.core.playback.party.PartySummary
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.realtime.ViewerInvalidationBus
import blue.mariner.mariner.realtime.ViewerTrailingRefresh
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionGateway
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Pure rules for choosing the active room and per-item party from a list. */
object PartyDiscoverySelection {
    fun supportsTogetherActions(summary: PartySummary): Boolean = summary.id.isNotBlank() &&
        (summary.state == PartyState.Live || summary.state == PartyState.Lobby)

    fun activeRoom(parties: List<PartySummary>): PartySummary? {
        val usable = parties.filter(::supportsTogetherActions)
        return usable.firstOrNull { it.state == PartyState.Live }
            ?: usable.firstOrNull { it.state == PartyState.Lobby }
    }

    fun partyForItem(itemId: String, parties: List<PartySummary>): PartySummary? {
        if (itemId.isBlank()) return null
        return parties.firstOrNull { it.itemId == itemId && supportsTogetherActions(it) }
    }
}

/** Immutable session/account-scoped party discovery state. */
data class PartyDiscoveryState(
    val summaries: List<PartySummary> = emptyList(),
    val hasLoaded: Boolean = false,
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
    val authExpired: Boolean = false
) {
    /** True only after a successful refresh for the bound account. */
    val isAvailable: Boolean
        get() = hasLoaded && errorMessage == null && !authExpired

    val activeRoom: PartySummary?
        get() = if (isAvailable) PartyDiscoverySelection.activeRoom(summaries) else null

    val activeRooms: List<PartySummary>
        get() = if (isAvailable) {
            summaries.filter(PartyDiscoverySelection::supportsTogetherActions)
        } else {
            emptyList()
        }

    fun partyForItem(itemId: String): PartySummary? =
        if (isAvailable) PartyDiscoverySelection.partyForItem(itemId, summaries) else null
}

/**
 * App-facing party discovery surface shared by Home, Parties, ItemDetail and
 * the lobby hub.
 */
interface PartyDiscovery {
    val state: StateFlow<PartyDiscoveryState>

    suspend fun refresh()

    suspend fun refreshIfLoaded()

    fun apply(detail: PartyDetail)

    fun onVisible(owner: String)

    fun onHidden(owner: String)

    fun onForeground()

    fun onBackground()
}

/**
 * Shared, session/account-fenced party discovery store.
 *
 * Concurrent refreshes join one in-flight request. Sign-out and account
 * switches cancel shared work and fence late responses. Polling only runs
 * while a party screen is visible and the app is in the foreground
 * ([PartyTiming.discoveryActivePollIntervalMs] for a non-empty list,
 * [PartyTiming.discoveryIdlePollIntervalMs] for an empty list). Viewer
 * invalidation hints refresh an already-loaded snapshot, and failed or
 * unloaded lists never expose a stale active room.
 */
class PartyDiscoveryStore(
    private val sessionGateway: SessionGateway,
    private val partyGateway: PartyGateway,
    private val errorMessages: MarinerErrorMessages,
    private val invalidations: ViewerInvalidationBus,
    private val sleeper: PartySleeper,
    private val timing: PartyTiming,
    private val scope: CoroutineScope
) : PartyDiscovery {
    private val mutableState = MutableStateFlow(PartyDiscoveryState())
    override val state: StateFlow<PartyDiscoveryState> = mutableState.asStateFlow()

    private var observedAccount: AccountIdentity? = null
    private var currentSession: Session? = null
    private var generation: Long = 0L
    private var authRevision: Long = 0L
    private var unauthorizedRouted = false
    private var activeRefresh: ActiveRefresh? = null
    private val refreshQueue = ViewerTrailingRefresh(scope)
    private var monitorJob: Job? = null
    private val visibleScreens = mutableSetOf<String>()
    private var foreground = false

    init {
        onSessionChanged(sessionGateway.session.value)
        scope.launch {
            sessionGateway.session.collect(::onSessionChanged)
        }
        invalidations.observe(
            target = ViewerInvalidationTarget.Parties,
            scope = scope,
            refresher = refreshQueue,
            enabled = { mutableState.value.hasLoaded && currentSession != null }
        ) {
            runInvalidationRefresh()
        }
    }

    override suspend fun refresh() {
        if (currentSession == null) return
        val active = activeRefresh
        if (active != null) {
            active.done.await()
            return
        }
        val run = ActiveRefresh()
        activeRefresh = run
        refreshQueue.request { executeRefreshRun(run) }
        run.done.await()
    }

    override suspend fun refreshIfLoaded() {
        val snapshot = mutableState.value
        if (!snapshot.hasLoaded || snapshot.authExpired || currentSession == null) return
        refresh()
    }

    override fun apply(detail: PartyDetail) {
        val account = observedAccount ?: return
        val current = currentSession ?: return
        if (AccountIdentity.from(current) != account) return
        invalidateRefresh()
        val summary = PartySummary(
            id = detail.id,
            itemId = detail.itemId,
            itemTitle = detail.itemTitle,
            posterUrl = detail.posterUrl,
            state = detail.state,
            seatCount = detail.connectedSeats.size,
            createdByName = detail.createdBy.displayName,
            createdByAvatarKey = detail.createdBy.avatarKey
        )
        mutableState.update { state ->
            val next = state.summaries
                .filterNot { it.id == summary.id || it.itemId == summary.itemId }
            state.copy(
                summaries = listOf(summary) + next,
                hasLoaded = true,
                errorMessage = if (state.authExpired) state.errorMessage else null
            )
        }
    }

    override fun onVisible(owner: String) {
        visibleScreens += owner
        ensureMonitor()
    }

    override fun onHidden(owner: String) {
        visibleScreens -= owner
        if (visibleScreens.isEmpty()) stopMonitor()
    }

    override fun onForeground() {
        foreground = true
        if (isActiveForPolling()) {
            ensureMonitor()
            refreshIfLoadedInBackground()
        }
    }

    override fun onBackground() {
        foreground = false
        stopMonitor()
    }

    private fun onSessionChanged(session: Session?) {
        val account = session?.let(AccountIdentity::from)
        if (account == observedAccount && session == currentSession) return
        observedAccount = account
        currentSession = session
        generation += 1
        authRevision += 1
        unauthorizedRouted = false
        activeRefresh?.let { run ->
            activeRefresh = null
            run.done.complete(Unit)
        }
        refreshQueue.cancel()
        stopMonitor()
        mutableState.value = PartyDiscoveryState()
        if (account != null && foreground) ensureMonitor()
    }

    private fun ensureMonitor() {
        if (!isActiveForPolling()) return
        if (monitorJob?.isActive == true) return
        monitorJob = scope.launch {
            while (isActive && isActiveForPolling()) {
                refresh()
                if (!isActiveForPolling()) break
                val interval = if (mutableState.value.summaries.isEmpty()) {
                    timing.discoveryIdlePollIntervalMs
                } else {
                    timing.discoveryActivePollIntervalMs
                }
                sleeper.sleep(interval)
            }
        }
    }

    private fun stopMonitor() {
        monitorJob?.cancel()
        monitorJob = null
    }

    private fun isActiveForPolling(): Boolean =
        foreground && visibleScreens.isNotEmpty() && currentSession != null

    private fun refreshIfLoadedInBackground() {
        if (!mutableState.value.hasLoaded) return
        scope.launch { refreshIfLoaded() }
    }

    private fun invalidateRefresh() {
        generation += 1
        activeRefresh?.let { run ->
            activeRefresh = null
            run.done.complete(Unit)
        }
        refreshQueue.cancel()
        mutableState.update { it.copy(isRefreshing = false) }
    }

    private suspend fun runInvalidationRefresh() {
        if (currentSession == null || !mutableState.value.hasLoaded) return
        val run = ActiveRefresh()
        activeRefresh = run
        executeRefreshRun(run)
    }

    private suspend fun executeRefreshRun(run: ActiveRefresh) {
        try {
            val operation = generation
            val account = observedAccount ?: return
            performRefresh(operation, account)
        } finally {
            if (activeRefresh === run) activeRefresh = null
            run.done.complete(Unit)
        }
    }

    private class ActiveRefresh {
        val done = CompletableDeferred<Unit>()
    }

    private suspend fun performRefresh(operation: Long, account: AccountIdentity) {
        if (!isCurrent(operation, account)) return
        mutableState.update { it.copy(isRefreshing = true) }
        val requestAuthRevision = authRevision
        try {
            val parties = partyGateway.listParties()
            if (!isCurrent(operation, account)) return
            mutableState.update { state ->
                state.copy(
                    summaries = parties,
                    hasLoaded = true,
                    isRefreshing = false,
                    errorMessage = null,
                    authExpired = if (authRevision == requestAuthRevision) {
                        false
                    } else {
                        state.authExpired
                    }
                )
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            if (!isCurrent(operation, account)) return
            if (error is MarinerError.Unauthorized) {
                authRevision += 1
                mutableState.update {
                    it.copy(
                        isRefreshing = false,
                        authExpired = true,
                        errorMessage = errorMessages.partyMessage(error)
                    )
                }
                if (!unauthorizedRouted) {
                    unauthorizedRouted = true
                    handleUnauthorized()
                }
            } else {
                mutableState.update {
                    it.copy(
                        isRefreshing = false,
                        errorMessage = errorMessages.partyMessage(error)
                    )
                }
            }
        }
    }

    private fun isCurrent(operation: Long, account: AccountIdentity): Boolean {
        if (operation != generation) return false
        val active = sessionGateway.session.value ?: return false
        return AccountIdentity.from(active) == account
    }

    private suspend fun handleUnauthorized() {
        try {
            sessionGateway.handleUnauthorized()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: SessionStorageException) {
            // The session gateway has already exposed the expiry notice.
        }
    }
}
