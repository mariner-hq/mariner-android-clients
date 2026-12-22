package blue.mariner.mariner.party

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.party.PartyDetail
import blue.mariner.mariner.core.playback.party.PartyEndReason
import blue.mariner.mariner.core.playback.party.PartyRoomEvent
import blue.mariner.mariner.core.playback.party.PartyRoomState
import blue.mariner.mariner.core.playback.party.PartyRoomUpdate
import blue.mariner.mariner.core.playback.party.PartySeekHold
import blue.mariner.mariner.core.playback.party.PartyTimebase
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.playback.PlaybackEngine
import blue.mariner.mariner.playback.PlaybackTicker
import blue.mariner.mariner.preferences.PlaybackPreferencesSource
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Owns the live watch-party player, authoritative transport sync, chat and shared subtitles. */
@HiltViewModel
class PartyLiveViewModel @Inject constructor(
    internal val sessionGateway: SessionGateway,
    internal val partyGateway: PartyGateway,
    internal val engine: PlaybackEngine,
    private val ticker: PlaybackTicker,
    internal val errorMessages: MarinerErrorMessages,
    internal val sleeper: PartySleeper,
    internal val timing: PartyTiming,
    internal val clock: PartyClock,
    internal val leaveDispatcher: PartyLeaveDispatcher,
    internal val preferencesSource: PlaybackPreferencesSource,
    @ApplicationContext internal val context: Context
) : ViewModel() {
    internal val mutableState = MutableStateFlow(PartyLiveUiState())
    val uiState: StateFlow<PartyLiveUiState> = mutableState.asStateFlow()

    internal val playbackEngine: PlaybackEngine get() = engine

    internal var observedAccount: AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)
    internal var partyId: String = ""
    internal var generation: Long = 0L
    internal var closed = false
    internal var backgrounded = false
    internal var loadedParty = false
    internal var unauthorizedRouted = false
    internal var loadJob: Job? = null
    internal var foregroundJob: Job? = null
    internal var attachJob: Job? = null
    internal var sessionRecoveryJob: Job? = null
    internal var seekHoldJob: Job? = null
    internal var roomState = PartyRoomState()
    internal var roomStream: PartyRoomStream? = null
    internal var chatManager: PartyChatManager? = null
    internal var subtitleController: PartySharedSubtitleController? = null
    internal var attachedSessionId: String? = null
    internal var attachingSessionId: String? = null
    internal var attachedTimebase: PartyTimebase? = null
    internal var hasPreparedItem = false
    internal var engineReady = false
    internal var engineBuffering = false
    internal var engineEnded = false
    internal var endedSessionId: String? = null
    internal var loadCancelledByBackground = false
    internal var pendingControlCount = 0
    internal var actionError: String? = null
    internal var viewerId: String = ""
    internal var seekHold: PartySeekHold? = null
    internal var authoritativePosition = 0.0
    internal var authoritativePlaying = false
    internal var authoritativeObservedAt = 0L
    internal var authoritativeSet = false

    init {
        viewModelScope.launch {
            sessionGateway.session.collect { session ->
                val account = session?.let(AccountIdentity::from)
                if (account != observedAccount) {
                    observedAccount = account
                    resetForSessionChange()
                }
            }
        }
        viewModelScope.launch {
            engine.events.collect { event ->
                if (!closed && loadedParty) handleEngineEvent(event)
            }
        }
        viewModelScope.launch {
            ticker.ticks().collect {
                if (!closed && loadedParty) onTick()
            }
        }
        viewModelScope.launch {
            preferencesSource.playbackPreferences.collect { preferences ->
                if (!closed && hasPreparedItem) {
                    engine.setVolume(preferences.volumeFraction)
                }
            }
        }
    }

    fun load(newPartyId: String) {
        if (newPartyId.isBlank() || closed) return
        val operation = ++generation
        teardownResources(releaseChat = true)
        unauthorizedRouted = false
        backgrounded = false
        loadedParty = false
        loadCancelledByBackground = false
        partyId = newPartyId
        viewerId = sessionGateway.session.value?.userId.orEmpty()
        roomState = PartyRoomState()
        seekHold = null
        clearSeekHold()
        resetPlaybackFields()
        mutableState.value = PartyLiveUiState(
            partyId = newPartyId,
            viewerId = viewerId,
            phase = PartyLivePhase.Loading
        )
        loadJob = viewModelScope.launch {
            try {
                val detail = partyGateway.party(newPartyId)
                if (!isCurrent(operation)) return@launch
                onPartyLoaded(detail, operation)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (!isCurrent(operation) || backgrounded) return@launch
                if (error is MarinerError.Unauthorized) {
                    routeUnauthorized(operation)
                } else if (error is MarinerError.Server &&
                    (error.statusCode == 404 || error.statusCode == 410)
                ) {
                    setPhase(PartyLivePhase.Ended(PartyEndReason.ItemCompleted))
                    publish()
                } else {
                    failWith(errorMessages.partyMessage(error))
                }
            }
        }
    }

    private suspend fun onPartyLoaded(detail: PartyDetail, operation: Long) {
        if (backgrounded || !isCurrent(operation)) return
        viewerId = sessionGateway.session.value?.userId ?: viewerId
        roomState = PartyRoomState(detail)
        updateDetail(detail)
        chatManager?.dispose()
        val chat = PartyChatManager(
            partyId = partyId,
            gateway = partyGateway,
            sleeper = sleeper,
            clock = { clock.nowMillis() },
            scope = viewModelScope,
            onUnauthorized = { routeUnauthorized(generation) },
            onChanged = { chatState -> mutableState.update { it.copy(chat = chatState) } }
        )
        chat.absorbHistory(detail.recentChat)
        chatManager = chat
        val subtitles = PartySharedSubtitleController(
            gateway = partyGateway,
            sleeper = sleeper,
            timing = timing,
            scope = viewModelScope,
            onChanged = { subtitleState ->
                mutableState.update { it.copy(subtitles = subtitleState) }
            },
            onUnauthorized = { routeUnauthorized(generation) },
            sendControl = { action -> sendControlAction(action) }
        )
        subtitleController = subtitles
        if (viewerId.isNotBlank() && detail.seatFor(viewerId) == null) {
            failWith(context.getString(R.string.party_notAMember), retryable = false)
            return
        }
        val transport = detail.transport
        val session = transport?.session
        if (transport == null || session == null || session.sessionId.isBlank()) {
            setPhase(PartyLivePhase.Ended(null))
            publish()
            return
        }
        loadedParty = true
        subtitles.discover(detail.itemId)
        subtitles.observeSharedTrack(session.subtitleTrackId)
        publish()
        startRoomStream(operation)
        applyTransport(transport, detail.durationSeconds, operation)
    }

    internal fun startRoomStream(operation: Long) {
        roomStream?.stop()
        val stream = PartyRoomStream(
            partyGateway = partyGateway,
            partyId = partyId,
            viewerId = viewerId,
            scope = viewModelScope,
            beginGeneration = { roomState.beginStream() },
            onEvent = { event, streamGeneration -> onRoomEvent(event, streamGeneration) },
            onResync = { fresh, streamGeneration -> onRoomResync(fresh, streamGeneration) },
            onUnauthorized = { routeUnauthorized(operation) },
            onAccessLost = { detail -> onAccessLost(detail) },
            onRoomRemoved = { onRoomRemoved() },
            sleeper = sleeper
        )
        roomStream = stream
        stream.start()
    }

    internal fun stopRoomStream() {
        roomStream?.stop()
        roomStream = null
    }

    private fun onRoomEvent(event: PartyRoomEvent, streamGeneration: Long) {
        val activeGeneration = generation
        if (closed || !loadedParty || !isCurrentAccount()) return
        val update = roomState.apply(event, streamGeneration, viewerId)
        if (update is PartyRoomUpdate.IgnoredStale || update is PartyRoomUpdate.IgnoredEnded) return
        when (update) {
            is PartyRoomUpdate.Applied -> {
                updateDetail(update.detail)
                if (event is PartyRoomEvent.Chat) {
                    chatManager?.receive(event.message)
                }
                val transport = update.detail.transport
                if (transport !=
                    null
                ) {
                    applyTransport(transport, update.detail.durationSeconds, activeGeneration)
                }
                publish()
            }
            is PartyRoomUpdate.AccessLost -> onAccessLost(update.detail)
            is PartyRoomUpdate.Ended -> {
                stopRoomStream()
                val reason = (event as? PartyRoomEvent.Ended)?.end?.reason
                endRoom(PartyLivePhase.Ended(reason))
            }
            PartyRoomUpdate.IgnoredNoDetail -> Unit
            PartyRoomUpdate.IgnoredStale, PartyRoomUpdate.IgnoredEnded -> Unit
        }
    }

    private fun onRoomResync(fresh: PartyDetail, streamGeneration: Long) {
        if (closed || !loadedParty || !isCurrentAccount()) return
        val update = roomState.applyResync(fresh, streamGeneration, viewerId)
        when (update) {
            is PartyRoomUpdate.IgnoredStale, PartyRoomUpdate.IgnoredEnded -> Unit
            is PartyRoomUpdate.AccessLost -> onAccessLost(update.detail)
            is PartyRoomUpdate.Applied -> {
                updateDetail(update.detail)
                chatManager?.absorbBackfill(fresh.recentChat)
                subtitleController?.observeSharedTrack(update.detail.sharedSubtitleTrackId)
                update.detail.transport?.let {
                    applyTransport(it, update.detail.durationSeconds, generation)
                }
                publish()
            }
            else -> Unit
        }
    }

    internal fun onAccessLost(detail: PartyDetail?) {
        if (closed) return
        stopRoomStream()
        if (detail != null) updateDetail(detail)
        endRoom(
            PartyLivePhase.Failed(context.getString(R.string.party_notAMember), canRetry = false)
        )
    }

    private fun onRoomRemoved() {
        if (closed) return
        stopRoomStream()
        endRoom(PartyLivePhase.Ended(PartyEndReason.ItemCompleted))
    }

    internal fun endRoom(phase: PartyLivePhase) {
        clearSeekHold()
        stopRoomStream()
        releasePlayer()
        setPhase(phase)
        publish()
    }

    internal fun updateDetail(detail: PartyDetail) {
        subtitleController?.observeSharedTrack(detail.sharedSubtitleTrackId)
        mutableState.update { it.copy(detail = detail) }
    }

    internal fun isTerminalPhase(): Boolean = mutableState.value.phase.isTerminal

    fun onChatDraftChanged(value: String) {
        if (isTerminalPhase()) return
        chatManager?.onDraftChanged(value)
    }

    fun sendChat() {
        if (isTerminalPhase()) return
        chatManager?.sendText()
    }

    fun sendReaction(emoji: String) {
        if (isTerminalPhase()) return
        chatManager?.sendReaction(emoji)
    }

    fun onChatOpenChanged(open: Boolean) {
        if (open && isTerminalPhase()) return
        chatManager?.setOpen(open)
    }

    fun dismissToast(id: Long) {
        chatManager?.dismissToast(id)
    }

    fun retrySharedSubtitles() {
        if (isTerminalPhase()) return
        subtitleController?.retry()
    }

    fun selectSharedSubtitle(trackId: String) {
        if (isTerminalPhase() || pendingControlCount > 0) return
        val duration = resolveDuration()
        viewModelScope.launch { subtitleController?.selectTrack(trackId, duration) }
    }

    fun clearSharedSubtitle() {
        if (isTerminalPhase() || pendingControlCount > 0) return
        val duration = resolveDuration()
        viewModelScope.launch { subtitleController?.clear(duration) }
    }

    private fun resetForSessionChange() {
        generation += 1
        teardownResources(releaseChat = true)
        loadedParty = false
        partyId = ""
        viewerId = ""
        unauthorizedRouted = false
        mutableState.value = PartyLiveUiState()
    }

    private fun onTick() {
        chatManager?.prune(nowSeconds())
        val hold = seekHold
        if (hold != null && hold.isExpired(nowSeconds())) clearSeekHold(hold)
        if (!engineEnded && attachedSessionId != null) {
            val duration = resolveDuration()
            val content = playerContentSeconds()
            if (duration > 0.0 && content != null && content >= duration) {
                markSessionEnded(attachedSessionId, pausePlayback = true)
            }
        }
        publish()
    }

    internal fun routeUnauthorized(operation: Long) {
        if (closed || unauthorizedRouted || operation != generation) return
        unauthorizedRouted = true
        stopRoomStream()
        releasePlayer()
        clearSeekHold()
        setPhase(
            PartyLivePhase.Failed(
                errorMessages.partyMessage(MarinerError.Unauthorized()),
                canRetry = false
            )
        )
        publish()
        viewModelScope.launch {
            try {
                sessionGateway.handleUnauthorized()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: SessionStorageException) {
                // The session gateway has already exposed the expiry notice.
            }
        }
    }

    internal fun isCurrent(operation: Long): Boolean =
        operation == generation && !closed && isCurrentAccount()

    private fun isCurrentAccount(): Boolean {
        val account = observedAccount ?: return false
        val active = sessionGateway.session.value?.let(AccountIdentity::from) ?: return false
        return active == account
    }

    internal fun setPhase(phase: PartyLivePhase) {
        mutableState.update { it.copy(phase = phase) }
    }

    override fun onCleared() {
        if (!closed) {
            teardownResources(releaseChat = true)
            closed = true
        }
    }
}
