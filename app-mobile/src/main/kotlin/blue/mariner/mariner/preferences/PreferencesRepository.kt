package blue.mariner.mariner.preferences

import blue.mariner.mariner.account.AccountGateway
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PreferenceAppliedResponse
import blue.mariner.mariner.core.playback.PlaybackPreferences
import blue.mariner.mariner.core.playback.PlaybackProfile
import blue.mariner.mariner.core.playback.events.ViewerInvalidationTarget
import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.realtime.ViewerInvalidationBus
import blue.mariner.mariner.session.SessionGateway
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement

/**
 * App-wide profile preference store over `GET/PUT/DELETE /api/v1/me/preferences`.
 *
 * Mutations and session observation run on Main. Loading is foreground fenced; sign-out and account
 * switches clear the shared snapshot and reset effective playback defaults.
 * Load failures keep safe defaults and never block app or playback. Writes
 * apply an optimistic value while in flight, coalesce rapid updates to one
 * trailing write, validate the applied response and roll back to the last
 * confirmed snapshot with a per-row error. A 401 routes through session expiry
 * at most once per account generation.
 */
class PreferencesRepository(
    private val accountGateway: AccountGateway,
    sessionGateway: SessionGateway,
    private val errorMessages: MarinerErrorMessages,
    private val invalidations: ViewerInvalidationBus,
    private val scope: CoroutineScope,
    private val cache: PlaybackProfileCache? = null
) : PreferencesStore {
    private val mutableState = MutableStateFlow(PreferencesState())
    override val state: StateFlow<PreferencesState> = mutableState.asStateFlow()

    private val effectiveState = MutableStateFlow(PlaybackPreferences())
    override val playbackPreferences: StateFlow<PlaybackPreferences> =
        effectiveState.asStateFlow()

    private val session = PreferenceSession(sessionGateway, scope)

    override fun forViewer(viewer: SessionSignOutFence?): PlaybackPreferences =
        if (viewer != null && session.owner?.fence == viewer) {
            playbackPreferences.value
        } else {
            PlaybackPreferences()
        }

    private var foreground = false
    private var cachedProfile: PlaybackProfile? = null
    private var loadJob: Job? = null
    private val writes = mutableMapOf<String, Write>()
    private var revision = 0L
    private val confirmations = mutableMapOf<String, Confirmation>()

    init {
        session.observe {
            loadJob?.cancel()
            loadJob = null
            val previous = writes.values.toList()
            writes.clear()
            previous.forEach { it.job.cancel() }
            confirmations.clear()
            cachedProfile = null
            val expired = state.value.authExpired && session.owner == null
            publish(PreferencesState(authExpired = expired))
            ensureLoaded()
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
        publish(state.value.copy(loading = false))
    }

    override fun ensureLoaded() {
        if (!state.value.loaded && loadJob?.isActive != true) refresh()
    }

    override fun refresh() {
        if (!foreground) return
        val owner = session.owner ?: return
        loadJob?.cancel()
        publish(state.value.copy(loading = true, error = null, authExpired = false))
        val job = scope.launch(start = CoroutineStart.LAZY) {
            if (!session.isCurrent(owner)) return@launch
            if (!state.value.loaded && cachedProfile == null && cache != null) {
                val restored = cache.read(owner.fence)
                if (!isActive || !session.isCurrent(owner)) return@launch
                cachedProfile = restored
                publish(state.value)
            }
            try {
                val records = readSnapshot()
                if (!isActive || !session.isCurrent(owner)) return@launch
                publish(
                    state.value.copy(
                        preferences = records,
                        loaded = true,
                        loading = false,
                        error = null,
                        rowErrors = emptyMap()
                    )
                )
            } catch (error: MarinerError) {
                if (!isActive || !session.isCurrent(owner)) return@launch
                if (error is MarinerError.Unauthorized) {
                    expire(owner)
                } else {
                    publish(
                        state.value.copy(
                            loading = false,
                            loaded = state.value.preferences.isNotEmpty(),
                            error = errorMessages.preferencesLoadMessage(error)
                        )
                    )
                }
            }
        }
        loadJob = job
        job.start()
    }

    // Both foreground reads and post-reset reads can overlap confirmations on other rows.
    private suspend fun readSnapshot(): List<PreferenceRecord> {
        val started = revision
        return accountGateway.preferences().preferences.map { response ->
            val record = PreferenceRecord.from(response)
            val update = confirmations[record.key]
            if (update != null && update.revision > started) {
                record.withValue(update.response.value, update.response.source)
            } else {
                record
            }
        }
    }

    override fun submit(key: String, value: JsonElement) {
        if (key == PreferenceKeys.INTERFACE_LANGUAGE &&
            PreferenceJson.string(value)?.isBlank() == true
        ) {
            reset(key)
        } else {
            enqueue(key, Action.Save(value))
        }
    }

    override fun reset(key: String) = enqueue(key, Action.Reset)

    /** One job per key. A later intent replaces only the trailing action. */
    private fun enqueue(key: String, action: Action) {
        val owner = session.owner ?: return
        val active = writes[key]
        val write = active ?: Write(key, owner, action).also { writes[key] = it }
        if (active != null) active.pending = action
        val current = state.value
        publish(
            current.copy(
                savingKeys = current.savingKeys + key,
                optimisticValues = when (action) {
                    is Action.Save -> current.optimisticValues + (key to action.value)
                    Action.Reset -> current.optimisticValues - key
                },
                rowErrors = current.rowErrors - key,
                error = null
            )
        )
        if (active == null) write.start()
    }

    private inner class Write(val key: String, val owner: PreferenceOwner, initial: Action) {
        var pending: Action? = null
        val job: Job = scope.launch(start = CoroutineStart.LAZY) {
            var action: Action? = initial
            while (action != null && isActive && session.isCurrent(owner)) {
                action = perform(action)
            }
        }

        fun start() {
            job.invokeOnCompletion {
                if (writes[key] !== this) return@invokeOnCompletion
                writes.remove(key)
                val current = state.value
                publish(
                    current.copy(
                        savingKeys = current.savingKeys - key,
                        optimisticValues = current.optimisticValues - key
                    )
                )
            }
            job.start()
        }

        private fun current() = job.isActive && writes[key] === this && session.isCurrent(owner)

        private suspend fun perform(action: Action): Action? {
            val response = try {
                when (action) {
                    is Action.Save -> accountGateway.setPreference(key, action.value)
                    Action.Reset -> accountGateway.resetPreference(key)
                }
            } catch (error: MarinerError) {
                if (!current()) return null
                if (error is MarinerError.Unauthorized) {
                    expire(owner)
                    return null
                }
                return failed(action, error)
            }
            if (!current()) return null
            val wrongValue = action is Action.Save &&
                !PreferenceJson.equivalent(action.value, response.value)
            if (response.key != key || !response.applied || wrongValue) {
                val mismatch = MarinerError.Decoding(IllegalArgumentException("Mismatched value"))
                return failed(action, mismatch, mismatch = true)
            }
            confirm(response)
            if (!current()) return null
            if (action == Action.Reset) {
                reloadAfterReset()
                if (!current()) return null
            }
            val next = takePending(action)
            if (action is Action.Save &&
                next is Action.Save &&
                PreferenceJson.equivalent(next.value, response.value)
            ) {
                return null
            }
            return next
        }

        private fun takePending(action: Action): Action? {
            val next = pending
            pending = null
            return next.takeUnless { action == Action.Reset && it == Action.Reset }
        }

        private fun failed(
            action: Action,
            error: MarinerError,
            mismatch: Boolean = false
        ): Action? {
            val next = takePending(action)
            // A malformed PUT response only permits a queued reset, never another PUT.
            if (next != null && !(mismatch && action is Action.Save && next is Action.Save)) {
                return next
            }
            val message = errorMessages.preferencesSaveMessage(error)
            publish(state.value.copy(rowErrors = state.value.rowErrors + (key to message)))
            return null
        }

        private suspend fun reloadAfterReset() {
            try {
                val records = readSnapshot()
                if (!current()) return
                val current = state.value
                publish(
                    current.copy(
                        preferences = records,
                        loaded = true,
                        error = null,
                        rowErrors = current.rowErrors - key
                    )
                )
            } catch (error: MarinerError) {
                if (!current()) return
                if (error is MarinerError.Unauthorized) {
                    pending = null
                    expire(owner)
                } else {
                    publish(state.value.copy(error = errorMessages.preferencesLoadMessage(error)))
                }
            }
        }
    }

    private fun confirm(response: PreferenceAppliedResponse) {
        val key = response.key
        val current = state.value
        val previous = current.preferences.firstOrNull { it.key == key }?.value
        confirmations[key] = Confirmation(++revision, response)
        val updated = current.preferences.map { record ->
            if (record.key == key) record.withValue(response.value, response.source) else record
        }
        publish(current.copy(preferences = updated))
        if (key != PreferenceKeys.HOME_ORDERING &&
            key != PreferenceKeys.INTERFACE_LANGUAGE &&
            key != PreferenceKeys.SAVE_PERCENT &&
            key != PreferenceKeys.COMPLETION_PERCENT
        ) {
            return
        }
        if (previous == null || !PreferenceJson.equivalent(previous, response.value)) {
            invalidations.signal(setOf(ViewerInvalidationTarget.Home))
        }
    }

    private fun expire(owner: PreferenceOwner) {
        publish(state.value.copy(loading = false, authExpired = true))
        session.expire(owner)
    }

    private fun publish(next: PreferencesState) {
        val playback = next.effectivePlayback
        val owner = session.owner
        if (next.loaded && owner != null && cache != null && cachedProfile != playback.profile) {
            cachedProfile = playback.profile
            scope.launch {
                if (session.isCurrent(owner) && !cache.write(owner.fence, playback.profile)) {
                    if (session.isCurrent(owner)) cachedProfile = null
                }
            }
        }
        mutableState.value = next
        effectiveState.value = if (next.loaded) {
            playback
        } else {
            playback.copy(profile = cachedProfile ?: playback.profile)
        }
    }

    private data class Confirmation(val revision: Long, val response: PreferenceAppliedResponse)

    private sealed interface Action {
        data class Save(val value: JsonElement) : Action

        data object Reset : Action
    }
}
