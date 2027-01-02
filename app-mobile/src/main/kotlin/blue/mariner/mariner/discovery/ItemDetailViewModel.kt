package blue.mariner.mariner.discovery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackResumeBehaviour
import blue.mariner.mariner.core.playback.events.ViewerInvalidationTarget
import blue.mariner.mariner.discovery.DetailRequests.Action
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.party.PartyDiscovery
import blue.mariner.mariner.party.PartyGateway
import blue.mariner.mariner.preferences.PlaybackPreferencesSource
import blue.mariner.mariner.realtime.ViewerInvalidationBus
import blue.mariner.mariner.session.SessionGateway
import blue.mariner.mariner.session.expireIfCurrent
import blue.mariner.mariner.theme.shouldShowRatingText
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Loads item detail with request fencing and session-aware reset. */
@HiltViewModel
class ItemDetailViewModel @Inject constructor(
    private val discoveryGateway: DiscoveryGateway,
    private val sessionGateway: SessionGateway,
    private val contentMapper: DiscoveryContentMapper,
    private val errorMessages: MarinerErrorMessages,
    private val partyGateway: PartyGateway,
    private val partyDiscovery: PartyDiscovery,
    private val discoveryBreadthGateway: DiscoveryBreadthGateway =
        DiscoveryBreadthGateway.Unavailable,
    private val invalidations: ViewerInvalidationBus = ViewerInvalidationBus(),
    private val preferences: PlaybackPreferencesSource? = null
) : ViewModel() {
    private val requests = DetailRequests(viewModelScope, sessionGateway, ItemDetailUiState()) {
        it.state is ItemDetailState.Error
    }
    val uiState: StateFlow<ItemDetailUiState> = requests.uiState
    private val homeRevision = invalidations.revision(ViewerInvalidationTarget.Home)
    private var ownRevision: Long? = null
    private val watchedRequests = Mutex()

    init {
        viewModelScope.launch {
            // v0.6 has no watched SSE event. One subscription belongs to combine itself;
            // the lifecycle-aware route enables at most four extra GETs per minute.
            combine(requests.state.subscriptionCount, requests.state) { count, state ->
                requests.currentId?.takeIf { count > 1 && state.watched?.busy == false }
            }.distinctUntilChanged().collectLatest { id ->
                if (id == null) return@collectLatest
                var interval = WATCHED_INTERVAL
                while (isActive) {
                    delay(interval)
                    interval = if (pollWatched(id)) {
                        WATCHED_INTERVAL
                    } else {
                        (interval * 2).coerceAtMost(120_000L)
                    }
                }
            }
        }
        viewModelScope.launch {
            preferences?.playbackPreferences?.collect {
                requests.state.update { it.copy(restart = restart()) }
            }
        }
        viewModelScope.launch {
            partyDiscovery.state.collect { discovery ->
                val itemId = requests.currentId ?: return@collect
                val existing = discovery.partyForItem(itemId)?.id
                requests.state.update { state ->
                    state.copy(party = state.party.copy(existingPartyId = existing))
                }
            }
        }
    }

    private suspend fun pollWatched(id: String): Boolean = watchedRequests.withLock {
        val displayed = uiState.value.watched ?: return false
        val owner = sessionGateway.currentSignOutFence() ?: return false
        if (displayed.busy || requests.currentId != id) return false
        fun current() = requests.currentId == id && uiState.value.watched === displayed
        val next = try {
            discoveryGateway.resolveWatched(id, owner.userId, displayed, null, ::current)
        } catch (error: MarinerError) {
            if (!currentCoroutineContext().isActive || !current()) return false
            if (error is MarinerError.Unauthorized) {
                requests.discardContent()
                viewModelScope.launch { sessionGateway.expireIfCurrent(owner) }
            } else if (error is MarinerError.Server && error.statusCode in setOf(403, 404)) {
                val failed = ItemDetailState.Error(errorMessages.discoveryMessage(error))
                requests.discardContent(ItemDetailUiState(failed))
            }
            return false
        }
        if (!currentCoroutineContext().isActive || !current() || next.needsRead) return false
        if (next.snapshot != displayed.snapshot) publishWatched(displayed, next)
        true
    }

    fun load(itemId: String) = loadDetail(itemId, force = false)

    private fun restart() = preferences?.forViewer(sessionGateway.currentSignOutFence())
        ?.resumeBehaviour == PlaybackResumeBehaviour.Restart

    /** Recheck a retained detail on Back, including saves that finish after the player closes. */
    internal suspend fun show(itemId: String, onChanged: (String) -> Unit) {
        if (requests.currentId == itemId && uiState.value.state is ItemDetailState.Loaded) {
            refreshProgress(onChanged)
        } else {
            load(itemId)
        }
        homeRevision.drop(1).collect {
            if (it == ownRevision) return@collect
            // A final save can settle while the Back read is still in flight.
            uiState.first { state -> state.watched?.busy != true }
            if (requests.currentId == itemId) refreshProgress(onChanged)
        }
    }

    private fun refreshProgress(onChanged: (String) -> Unit) {
        readLocal()
        val watched = uiState.value.watched ?: return
        if (!watched.busy) updateWatched(watched, readOnly = true, onChanged = onChanged)
    }

    private fun readLocal() {
        requests.request(
            Action.LocalPlayback,
            start = { it },
            fetch = discoveryGateway::localPlayAction,
            failure = { requests.state.update { it.copy(localAction = null) } }
        ) { local -> requests.state.update { it.copy(localAction = local) } }
    }

    internal fun updateWatched(
        displayed: ItemWatched,
        readOnly: Boolean = false,
        onChanged: (String) -> Unit = {}
    ) {
        if (displayed.busy || displayed !== uiState.value.watched) return
        val id = requests.currentId ?: return
        val viewer = sessionGateway.currentSignOutFence()?.userId ?: return
        val command = if (readOnly) null else displayed.command()
        requests.request(
            Action.Watched,
            start = { it.copy(watched = displayed.copy(busy = true, conflict = false)) },
            fetch = {
                watchedRequests.withLock {
                    discoveryGateway.resolveWatched(id, viewer, displayed, command) {
                        requests.currentId == id
                    }
                }
            },
            failure = {
                val retry = displayed.copy(
                    needsRead = true,
                    conflict = false,
                    pending = command ?: displayed.pending
                )
                publishWatched(displayed, retry)
            }
        ) { next ->
            if (next.snapshot?.revision != displayed.snapshot?.revision &&
                (!readOnly || displayed.pending != null)
            ) {
                onChanged(id)
                ownRevision = homeRevision.value + 1
                invalidations.signal(setOf(ViewerInvalidationTarget.Home))
            }
            publishWatched(displayed, next)
        }
    }

    // Compose can conflate a brief busy transition. Preserve the still-displayed click target.
    private fun publishWatched(displayed: ItemWatched, next: ItemWatched) {
        val target = if (next == displayed) displayed else next
        requests.state.update { it.copy(watched = target) }
    }

    fun retry() {
        loadDetail(requests.currentId ?: return, force = true)
    }

    private fun loadDetail(itemId: String, force: Boolean) {
        requests.load(
            itemId,
            force,
            fetch = discoveryGateway::item,
            failure = {
                ItemDetailUiState(ItemDetailState.Error(errorMessages.discoveryMessage(it)))
            }
        ) { detail ->
            val mapped = contentMapper.itemDetail(
                detail,
                showRatingText = shouldShowRatingText(sessionGateway.session.value?.profileKind)
            )
            val existing = partyDiscovery.state.value.partyForItem(itemId)?.id
            requests.state.value = ItemDetailUiState(
                state = ItemDetailState.Loaded(mapped),
                watched = detail.watchedState(
                    itemId,
                    sessionGateway.currentSignOutFence()?.userId.orEmpty()
                ),
                restart = restart(),
                party = ItemDetailPartyUi(existingPartyId = existing)
            )
            if (isActive && requests.currentId == itemId) {
                readLocal()
                refreshParties()
            }
        }
    }

    private suspend fun refreshParties() {
        try {
            if (partyDiscovery.state.value.hasLoaded) {
                partyDiscovery.refreshIfLoaded()
            } else {
                partyDiscovery.refresh()
            }
        } catch (_: MarinerError) {
            // Party discovery owns its errors and never blocks the item detail.
        }
    }

    fun openExistingParty() {
        val existing = uiState.value.party.existingPartyId ?: return
        requests.state.update { it.copy(party = it.party.copy(openPartyId = existing)) }
    }

    fun consumeOpenParty() {
        requests.state.update { it.copy(party = it.party.copy(openPartyId = null)) }
    }

    fun startParty() {
        val state = uiState.value
        val loaded = state.state as? ItemDetailState.Loaded ?: return
        if (!loaded.detail.canStartParty) return
        if (state.party.isBusy || state.party.existingPartyId != null) return
        val itemId = requests.currentId ?: return
        requests.request(
            Action.Party,
            start = { it.copy(party = it.party.copy(isBusy = true, errorMessage = null)) },
            fetch = partyGateway::createParty,
            failure = { error ->
                requests.state.update {
                    it.copy(
                        party = it.party.copy(
                            isBusy = false,
                            errorMessage = errorMessages.partyMessage(error)
                        )
                    )
                }
            }
        ) { created ->
            partyDiscovery.apply(created)
            if (isActive && requests.currentId == itemId) {
                requests.state.update {
                    it.copy(
                        party = ItemDetailPartyUi(
                            existingPartyId = created.id,
                            openPartyId = created.id
                        )
                    )
                }
            }
        }
    }

    /** Adds or removes the favorite; UI state changes only on confirmed success. */
    fun toggleFavorite() {
        val loaded = uiState.value.state as? ItemDetailState.Loaded ?: return
        if (loaded.detail.id.isBlank() || uiState.value.favorite.isBusy) return
        val wasFavorited = loaded.detail.favorited
        requests.request(
            Action.Favorite,
            start = { it.copy(favorite = ItemFavoriteUi(isBusy = true)) },
            fetch = { itemId ->
                if (wasFavorited) {
                    discoveryBreadthGateway.removeFavorite(itemId)
                } else {
                    discoveryBreadthGateway.addFavorite(itemId)
                }
            },
            failure = { error ->
                val message = errorMessages.favoriteMessage(error)
                requests.state.update { it.copy(favorite = ItemFavoriteUi(errorMessage = message)) }
            }
        ) {
            requests.state.update {
                it.copy(
                    state = ItemDetailState.Loaded(loaded.detail.copy(favorited = !wasFavorited)),
                    favorite = ItemFavoriteUi()
                )
            }
        }
    }
}

private const val WATCHED_INTERVAL = 15_000L
