package blue.mariner.mariner.preferences

import blue.mariner.mariner.account.AccountGateway
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackPreferences
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.realtime.ViewerInvalidationBus
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionGateway
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement

/**
 * App-wide profile preference store over `GET/PUT/DELETE /api/v1/me/preferences`.
 *
 * Loading is session/account and foreground fenced; sign-out and account
 * switches clear the shared snapshot and reset effective playback defaults.
 * Load failures keep safe defaults and never block app or playback. Writes
 * apply an optimistic value while in flight, coalesce rapid updates to one
 * trailing write, validate the applied response and roll back to the last
 * confirmed snapshot with a per-row error. A 401 routes through session expiry
 * at most once per account generation.
 */
class PreferencesRepository(
    internal val accountGateway: AccountGateway,
    private val sessionGateway: SessionGateway,
    internal val errorMessages: MarinerErrorMessages,
    internal val invalidations: ViewerInvalidationBus,
    private val scope: CoroutineScope
) : PreferencesStore {
    internal val lock = Any()
    private val mutableState = MutableStateFlow(PreferencesState())
    override val state: StateFlow<PreferencesState> = mutableState.asStateFlow()

    private val effectiveState = MutableStateFlow(PlaybackPreferences())
    override val playbackPreferences: StateFlow<PlaybackPreferences> =
        effectiveState.asStateFlow()

    private var observedAccount: AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)
    private var foreground = false
    private var accountGeneration = 0L
    private var loadGeneration = 0L
    internal var loadInFlight = false
    private var loadJob: Job? = null
    private var unauthorizedRouted = false

    internal val activeWrites = mutableSetOf<String>()
    internal val writeJobs = mutableMapOf<String, Job>()
    internal val queuedValues = mutableMapOf<String, JsonElement>()
    internal val pendingResets = mutableSetOf<String>()
    internal val writeTokens = mutableMapOf<String, Long>()
    internal var nextWriteToken = 0L
    internal val pendingLoadUpdates = mutableListOf<PreferenceUpdate>()

    init {
        scope.launch {
            sessionGateway.session.collect { session ->
                val account = session?.let(AccountIdentity::from)
                if (account != observedAccount) {
                    observedAccount = account
                    resetForAccountChange()
                    if (account != null && foreground) startLoad(force = true)
                }
            }
        }
    }

    override fun onForeground() {
        foreground = true
        ensureLoaded()
    }

    override fun onBackground() {
        foreground = false
        loadJob?.cancel()
        loadJob = null
        loadGeneration += 1L
        loadInFlight = false
        updateState { it.copy(loading = false) }
    }

    override fun ensureLoaded() {
        if (!foreground) return
        if (observedAccount == null) return
        val current = mutableState.value
        if (current.loaded || loadInFlight) return
        startLoad(force = false)
    }

    override fun refresh() {
        if (observedAccount == null) return
        startLoad(force = true)
    }

    override fun submit(key: String, value: JsonElement) {
        if (key == PreferenceKeys.INTERFACE_LANGUAGE &&
            PreferenceJson.string(value)?.isBlank() == true
        ) {
            reset(key)
            return
        }
        val account = observedAccount ?: return
        val generation = accountGeneration
        if (!isCurrentAccount(account, generation)) return
        synchronized(lock) {
            if (activeWrites.contains(key)) {
                queuedValues[key] = value
                pendingResets.remove(key)
                updateStateLocked { state ->
                    state.copy(
                        optimisticValues = state.optimisticValues + (key to value),
                        rowErrors = state.rowErrors - key,
                        error = null
                    )
                }
                return
            }
            activeWrites.add(key)
            queuedValues.remove(key)
            pendingResets.remove(key)
            val token = ++nextWriteToken
            writeTokens[key] = token
            updateStateLocked { state ->
                state.copy(
                    savingKeys = state.savingKeys + key,
                    optimisticValues = state.optimisticValues + (key to value),
                    rowErrors = state.rowErrors - key,
                    error = null
                )
            }
            val job = scope.launch(start = CoroutineStart.LAZY) {
                runWriteLoop(account, generation, key, value, token)
            }
            writeJobs[key] = job
            job.start()
        }
    }

    override fun reset(key: String) {
        val account = observedAccount ?: return
        val generation = accountGeneration
        if (!isCurrentAccount(account, generation)) return
        synchronized(lock) {
            if (activeWrites.contains(key)) {
                queuedValues.remove(key)
                pendingResets.add(key)
                updateStateLocked { state ->
                    state.copy(
                        optimisticValues = state.optimisticValues - key,
                        rowErrors = state.rowErrors - key,
                        error = null
                    )
                }
                return
            }
            activeWrites.add(key)
            queuedValues.remove(key)
            pendingResets.remove(key)
            val token = ++nextWriteToken
            writeTokens[key] = token
            updateStateLocked { state ->
                state.copy(
                    savingKeys = state.savingKeys + key,
                    optimisticValues = state.optimisticValues - key,
                    rowErrors = state.rowErrors - key,
                    error = null
                )
            }
            val job = scope.launch(start = CoroutineStart.LAZY) {
                runReset(account, generation, key, token)
            }
            writeJobs[key] = job
            job.start()
        }
    }

    private fun startLoad(force: Boolean) {
        val account = observedAccount ?: return
        if (!foreground) return
        val current = mutableState.value
        if (!force && (current.loaded || loadInFlight)) return
        val generation = accountGeneration
        val request = ++loadGeneration
        loadJob?.cancel()
        loadInFlight = true
        synchronized(lock) { pendingLoadUpdates.clear() }
        updateState { state ->
            state.copy(
                loading = true,
                error = null,
                authExpired = false
            )
        }
        loadJob = scope.launch {
            try {
                val response = accountGateway.preferences()
                if (!isCurrentLoad(request, account, generation)) return@launch
                val records = response.preferences.map(PreferenceRecord::from)
                val merged = synchronized(lock) {
                    val updates = pendingLoadUpdates.toList()
                    pendingLoadUpdates.clear()
                    merged(records, updates)
                }
                loadInFlight = false
                updateState { state ->
                    state.copy(
                        preferences = merged,
                        loaded = true,
                        loading = false,
                        error = null,
                        rowErrors = emptyMap()
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (!isCurrentLoad(request, account, generation)) return@launch
                loadInFlight = false
                if (error is MarinerError.Unauthorized) {
                    updateState { it.copy(loading = false) }
                    routeUnauthorized(account, generation)
                } else {
                    val message = errorMessages.preferencesLoadMessage(error)
                    updateState { state ->
                        state.copy(
                            loading = false,
                            loaded = state.preferences.isNotEmpty(),
                            error = message
                        )
                    }
                }
            } finally {
                if (loadGeneration == request) {
                    loadInFlight = false
                    loadJob = null
                }
            }
        }
    }

    private fun resetForAccountChange() {
        loadGeneration += 1L
        accountGeneration += 1L
        loadJob?.cancel()
        loadJob = null
        loadInFlight = false
        unauthorizedRouted = false
        synchronized(lock) {
            writeJobs.values.forEach { it.cancel() }
            writeJobs.clear()
            writeTokens.clear()
            activeWrites.clear()
            queuedValues.clear()
            pendingResets.clear()
            pendingLoadUpdates.clear()
        }
        val expired = mutableState.value.authExpired
        synchronized(lock) {
            updateStateLocked { PreferencesState(authExpired = expired) }
        }
    }

    internal fun applyConfirmed(key: String, value: JsonElement, source: String) {
        synchronized(lock) {
            val update = PreferenceUpdate(key, value, source)
            if (loadInFlight) pendingLoadUpdates.add(update)
            updateStateLocked { state ->
                val updated = state.preferences.map { record ->
                    if (record.key == key) record.withValue(value, source) else record
                }
                state.copy(preferences = updated)
            }
        }
    }

    internal fun clearOptimistic(key: String) {
        updateState { state ->
            state.copy(optimisticValues = state.optimisticValues - key)
        }
    }

    internal fun confirmedValue(key: String): JsonElement? =
        mutableState.value.preferences.firstOrNull { it.key == key }?.value

    internal suspend fun routeUnauthorized(account: AccountIdentity, generation: Long) {
        if (unauthorizedRouted) return
        if (observedAccount != account || accountGeneration != generation) return
        if (sessionGateway.session.value?.let(AccountIdentity::from) != account) return
        unauthorizedRouted = true
        updateState { it.copy(loading = false, authExpired = true) }
        try {
            sessionGateway.handleUnauthorized()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: SessionStorageException) {
            // The session gateway has already exposed the expiry notice.
        }
    }

    internal fun isCurrentAccount(account: AccountIdentity, generation: Long): Boolean {
        if (observedAccount != account || accountGeneration != generation) return false
        return sessionGateway.session.value?.let(AccountIdentity::from) == account
    }

    private fun isCurrentLoad(request: Long, account: AccountIdentity, generation: Long): Boolean =
        request == loadGeneration &&
            isCurrentAccount(account, generation)

    internal fun updateState(transform: (PreferencesState) -> PreferencesState) {
        synchronized(lock) { updateStateLocked(transform) }
    }

    internal fun updateStateLocked(transform: (PreferencesState) -> PreferencesState) {
        val next = transform(mutableState.value)
        mutableState.value = next
        effectiveState.value = next.effectivePlayback
    }

    private fun merged(
        records: List<PreferenceRecord>,
        updates: List<PreferenceUpdate>
    ): List<PreferenceRecord> {
        if (updates.isEmpty()) return records
        val byKey = updates.associateBy { it.key }
        return records.map { record ->
            val update = byKey[record.key]
            if (update != null) record.withValue(update.value, update.source) else record
        }
    }

    internal suspend fun reloadOutcome(
        response: blue.mariner.mariner.core.api.PreferencesResponse
    ): ReloadOutcome = ReloadOutcome.Success(response.preferences.map(PreferenceRecord::from))
}
