package blue.mariner.mariner.party

import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.party.PartyEndReason
import blue.mariner.mariner.core.playback.party.PartySessionInfo
import blue.mariner.mariner.core.playback.party.PartyTimebase
import blue.mariner.mariner.core.playback.party.PartyTransport
import blue.mariner.mariner.core.playback.party.PartyTransportDirective
import blue.mariner.mariner.core.playback.party.PartyTransportSyncPlanner
import blue.mariner.mariner.playback.PlaybackEngineEvent
import kotlin.math.ceil
import kotlin.math.roundToLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal class PartyPlaylistTimeout : Exception()

internal fun PartyLiveViewModel.applyTransport(
    transport: PartyTransport,
    durationSeconds: Double,
    operation: Long
) {
    if (closed || !isCurrent(operation) || backgrounded) return
    val session = transport.session ?: return
    if (session.sessionId.isBlank()) return
    val timebase = attachedTimebase?.takeIf { attachedSessionId == session.sessionId }
        ?.copy(contentDuration = durationSeconds)
        ?: PartyTimebase(session.sessionStartSeconds, durationSeconds)
    val directive = PartyTransportSyncPlanner.directive(
        transport = transport,
        attachedSessionId = attachingSessionId ?: attachedSessionId,
        timebase = timebase,
        playerSeconds = if (hasPreparedItem) engine.currentPositionMs() / 1000.0 else null,
        isReady = engineReady,
        hasItem = hasPreparedItem,
        isPlaying = engine.isPlaying()
    )
    when (directive) {
        PartyTransportDirective.Ignore -> return
        is PartyTransportDirective.Attach -> {
            authoritativePosition = transport.positionSeconds
            authoritativePlaying = transport.playing
            authoritativeObservedAt = clock.nowMillis()
            authoritativeSet = true
            reconcileSeekHold(transport)
            startAttach(directive.session, transport, durationSeconds, operation)
            publish()
        }
        is PartyTransportDirective.Update -> {
            authoritativePosition = transport.positionSeconds
            authoritativePlaying = transport.playing
            authoritativeObservedAt = clock.nowMillis()
            authoritativeSet = true
            reconcileSeekHold(transport)
            directive.update.seekPlayerSeconds?.let { seconds ->
                if (hasPreparedItem && engineReady) {
                    engine.seekTo((seconds * 1000.0).roundToLong().coerceAtLeast(0L))
                }
            }
            directive.update.localPlaybackChange?.let { play ->
                if (!backgrounded) {
                    if (play) engine.play() else engine.pause()
                }
            }
            publish()
        }
    }
}

internal fun PartyLiveViewModel.startAttach(
    session: PartySessionInfo,
    transport: PartyTransport,
    durationSeconds: Double,
    operation: Long
) {
    attachJob?.cancel()
    attachingSessionId = session.sessionId
    attachedSessionId = null
    attachedTimebase = PartyTimebase(session.sessionStartSeconds, durationSeconds)
    hasPreparedItem = false
    engineReady = false
    engineBuffering = false
    engineEnded = false
    attachJob = viewModelScope.launch {
        attachSession(session, transport, durationSeconds, operation)
    }
}

internal suspend fun PartyLiveViewModel.attachSession(
    session: PartySessionInfo,
    transport: PartyTransport,
    durationSeconds: Double,
    operation: Long
) {
    val isCurrentAttach = {
        !closed &&
            !backgrounded &&
            isCurrent(operation) &&
            attachingSessionId == session.sessionId
    }
    try {
        awaitPlaylistReady(session.sessionId, isCurrentAttach)
        if (!isCurrentAttach()) return
        val latest = mutableState.value.detail?.transport
            ?.takeIf { it.session?.sessionId == session.sessionId }
            ?: transport
        val timebase = PartyTimebase(session.sessionStartSeconds, durationSeconds)
        val request = partyGateway.partyHlsMediaRequest(session.sessionId)
        val startMs = (timebase.playerTime(latest.positionSeconds) * 1000.0)
            .roundToLong().coerceAtLeast(0L)
        try {
            engine.prepare(request, startMs, latest.playing && !backgrounded)
        } catch (_: RuntimeException) {
            if (isCurrent(operation) && !closed && !backgrounded) {
                failWith(context.getString(R.string.playback_errorMessage))
            }
            return
        }
        if (!isCurrentAttach()) return
        attachedSessionId = session.sessionId
        attachingSessionId = null
        attachedTimebase = timebase
        hasPreparedItem = true
        engineReady = false
        publish()
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: PartyPlaylistTimeout) {
        if (isCurrent(operation) && !closed && !backgrounded) {
            failWith(context.getString(R.string.playback_errorPlaylistTimeout))
        }
    } catch (error: MarinerError) {
        if (!isCurrent(operation) || closed) return
        if (error is MarinerError.Unauthorized) {
            routeUnauthorized(operation)
        } else if (!backgrounded) {
            failWith(errorMessages.partyMessage(error))
        }
    }
}

internal suspend fun PartyLiveViewModel.awaitPlaylistReady(
    sessionId: String,
    isCurrent: () -> Boolean
) {
    val interval = timing.playlistPollIntervalMs.coerceAtLeast(1L)
    val maxAttempts = ceil(timing.playlistTimeoutMs.toDouble() / interval.toDouble())
        .toLong().coerceAtLeast(1L)
    val url = PartyHlsPaths.masterPlaylistUrl(sessionId)
    var attempt = 1L
    while (true) {
        if (!isCurrent()) return
        val status = partyGateway.hlsPlaylistStatus(url)
        if (!isCurrent()) return
        when {
            status in 200..299 -> return
            status == 401 -> throw MarinerError.Unauthorized()
            status == 404 || status == 503 -> {
                if (attempt >= maxAttempts) throw PartyPlaylistTimeout()
                sleeper.sleep(interval)
                attempt += 1
            }
            else -> throw MarinerError.Server(status)
        }
    }
}

internal fun PartyLiveViewModel.handleEngineEvent(event: PlaybackEngineEvent) {
    if (backgrounded && event !is PlaybackEngineEvent.Failed) return
    when (event) {
        PlaybackEngineEvent.Ready -> {
            engineReady = true
            engineBuffering = false
            if (mutableState.value.phase is PartyLivePhase.Loading) {
                setPhase(PartyLivePhase.Ready)
            }
            mutableState.value.detail?.transport?.let {
                applyTransport(it, mutableState.value.detail?.durationSeconds ?: 0.0, generation)
            }
            publish()
        }
        PlaybackEngineEvent.Playing -> {
            engineReady = true
            engineBuffering = false
            if (mutableState.value.phase is PartyLivePhase.Loading) {
                setPhase(PartyLivePhase.Ready)
            }
            publish()
        }
        PlaybackEngineEvent.Paused -> {
            engineBuffering = false
            publish()
        }
        PlaybackEngineEvent.Buffering -> {
            engineBuffering = true
            publish()
        }
        PlaybackEngineEvent.Ended -> {
            engineEnded = true
            engineBuffering = false
            publish()
        }
        is PlaybackEngineEvent.Failed -> handleEngineFailure(event)
    }
}

internal fun PartyLiveViewModel.handleEngineFailure(event: PlaybackEngineEvent.Failed) {
    if (event.unauthorized || event.statusCode == 401) {
        routeUnauthorized(generation)
        return
    }
    if (event.statusCode == 404) {
        endRoom(PartyLivePhase.Ended(PartyEndReason.ItemCompleted))
        return
    }
    val message = if (event.statusCode != null) {
        errorMessages.partyMessage(MarinerError.Server(event.statusCode, code = event.code))
    } else {
        context.getString(R.string.playback_errorMessage)
    }
    failWith(message)
}

internal fun PartyLiveViewModel.failWith(message: String) {
    stopRoomStream()
    releasePlayer()
    clearSeekHold()
    setPhase(PartyLivePhase.Failed(message))
    publish()
}

internal fun PartyLiveViewModel.releasePlayer() {
    engine.release()
    attachedSessionId = null
    attachingSessionId = null
    attachedTimebase = null
    hasPreparedItem = false
    engineReady = false
    engineBuffering = false
    engineEnded = false
}

internal fun PartyLiveViewModel.resetPlaybackFields() {
    attachedSessionId = null
    attachingSessionId = null
    attachedTimebase = null
    hasPreparedItem = false
    engineReady = false
    engineBuffering = false
    engineEnded = false
    pendingControlCount = 0
    actionError = null
    authoritativePosition = 0.0
    authoritativePlaying = false
    authoritativeObservedAt = 0L
    authoritativeSet = false
}

internal fun PartyLiveViewModel.publish() {
    val current = mutableState.value
    val detail = current.detail
    val duration = resolveDuration()
    mutableState.value = current.copy(
        title = detail?.itemTitle?.trim().orEmpty().ifEmpty { current.title },
        itemId = detail?.itemId ?: current.itemId,
        positionSeconds = computePositionSeconds(),
        durationSeconds = duration,
        isPlaying = detail?.transport?.playing == true,
        isBuffering = engineBuffering,
        isSynced = detail?.isSynced == true,
        watchingCount = detail?.watchingCount ?: 0,
        connectedSeats = detail?.connectedSeats.orEmpty(),
        pausedBy = detail?.transport?.pausedBy,
        controlPending = pendingControlCount > 0,
        actionError = actionError,
        sharedTierNames = detail?.transport?.session?.tierNames.orEmpty()
    )
}
