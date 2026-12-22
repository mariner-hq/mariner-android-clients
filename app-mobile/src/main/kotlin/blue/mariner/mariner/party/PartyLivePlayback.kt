package blue.mariner.mariner.party

import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.party.PartySessionInfo
import blue.mariner.mariner.core.playback.party.PartyTimebase
import blue.mariner.mariner.core.playback.party.PartyTransport
import blue.mariner.mariner.core.playback.party.PartyTransportDirective
import blue.mariner.mariner.core.playback.party.PartyTransportSyncPlanner
import blue.mariner.mariner.playback.PlaybackEngineEvent
import kotlin.math.ceil
import kotlin.math.roundToLong
import kotlinx.coroutines.CancellationException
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
    val endedForSession = endedSessionId
    if (endedForSession != null) {
        if (session.sessionId == endedForSession) {
            if (mutableState.value.phase !is PartyLivePhase.PlaybackEnded) {
                setPhase(PartyLivePhase.PlaybackEnded)
            }
            publish()
            return
        }
        endedSessionId = null
        engineEnded = false
    }
    val duration = durationSeconds.takeIf { it.isFinite() && it > 0.0 } ?: resolveDuration()
    if (duration > 0.0 &&
        transport.positionSeconds.isFinite() &&
        transport.positionSeconds >= duration
    ) {
        markSessionEnded(session.sessionId, pausePlayback = true)
        return
    }
    val timebase = attachedTimebase?.takeIf { attachedSessionId == session.sessionId }
        ?.copy(contentDuration = duration)
        ?: PartyTimebase(session.sessionStartSeconds, duration)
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
            startAttach(directive.session, transport, duration, operation)
            publish()
        }
        is PartyTransportDirective.Update -> {
            authoritativePosition = transport.positionSeconds
            authoritativePlaying = transport.playing
            authoritativeObservedAt = clock.nowMillis()
            authoritativeSet = true
            reconcileSeekHold(transport)
            if (!engineEnded) {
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
    val hadActivePlayer = hasPreparedItem || attachedSessionId != null || engineReady
    val previousSessionId = attachedSessionId ?: attachingSessionId
    if (endedSessionId != null && endedSessionId != session.sessionId) {
        endedSessionId = null
        engineEnded = false
    }
    if (hadActivePlayer) engine.pause()
    attachJob?.cancel()
    attachingSessionId = session.sessionId
    attachedSessionId = null
    attachedTimebase = PartyTimebase(session.sessionStartSeconds, durationSeconds)
    hasPreparedItem = false
    engineReady = false
    engineBuffering = false
    engineEnded = false
    if (mutableState.value.phase is PartyLivePhase.PlaybackEnded ||
        (previousSessionId != null && previousSessionId != session.sessionId)
    ) {
        setPhase(PartyLivePhase.Loading)
    }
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
            engine.setVolume(preferencesSource.playbackPreferences.value.volumeFraction)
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
    when (event) {
        PlaybackEngineEvent.Ready -> {
            engineReady = true
            engineBuffering = false
            if (engineEnded) {
                if (backgrounded) engine.pause()
                publish()
                return
            }
            if (backgrounded) {
                engine.pause()
                if (mutableState.value.phase is PartyLivePhase.Loading) {
                    setPhase(PartyLivePhase.Ready)
                }
                publish()
                return
            }
            if (mutableState.value.phase is PartyLivePhase.Loading) {
                setPhase(PartyLivePhase.Ready)
            }
            mutableState.value.detail?.let { detail ->
                detail.transport?.let {
                    applyTransport(it, detail.durationSeconds, generation)
                }
            }
            publish()
        }
        PlaybackEngineEvent.Playing -> {
            engineReady = true
            engineBuffering = false
            if (engineEnded) {
                if (backgrounded) engine.pause()
                publish()
                return
            }
            if (backgrounded) {
                engine.pause()
            } else if (mutableState.value.phase is PartyLivePhase.Loading) {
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
            markSessionEnded(attachedSessionId ?: attachingSessionId)
        }
        is PlaybackEngineEvent.Failed -> handleEngineFailure(event)
    }
}

internal fun PartyLiveViewModel.markSessionEnded(
    sessionId: String?,
    pausePlayback: Boolean = false
) {
    val endedId = sessionId?.takeIf { it.isNotBlank() } ?: attachedSessionId ?: attachingSessionId
    endedSessionId = endedId
    engineEnded = true
    engineBuffering = false
    if (pausePlayback && engine.isPlaying()) engine.pause()
    attachJob?.cancel()
    attachJob = null
    if (attachedSessionId == null && attachingSessionId == endedId) {
        attachingSessionId = null
    }
    clearSeekHold()
    setPhase(PartyLivePhase.PlaybackEnded)
    publish()
}

internal fun PartyLiveViewModel.handleEngineFailure(event: PlaybackEngineEvent.Failed) {
    if (event.unauthorized || event.statusCode == 401) {
        routeUnauthorized(generation)
        return
    }
    if (event.statusCode == 404) {
        recoverFromSessionNotFound()
        return
    }
    val message = if (event.statusCode != null) {
        errorMessages.partyMessage(MarinerError.Server(event.statusCode, code = event.code))
    } else {
        context.getString(R.string.playback_errorMessage)
    }
    failWith(message, retryable = true)
}

internal fun PartyLiveViewModel.failWith(message: String, retryable: Boolean = true) {
    stopRoomStream()
    releasePlayer()
    clearSeekHold()
    setPhase(PartyLivePhase.Failed(message, canRetry = retryable))
    publish()
}

internal fun PartyLiveViewModel.releasePlayer() {
    attachJob?.cancel()
    attachJob = null
    engine.release()
    attachedSessionId = null
    attachingSessionId = null
    attachedTimebase = null
    hasPreparedItem = false
    engineReady = false
    engineBuffering = false
    engineEnded = false
    endedSessionId = null
}

internal fun PartyLiveViewModel.resetPlaybackFields() {
    attachedSessionId = null
    attachingSessionId = null
    attachedTimebase = null
    hasPreparedItem = false
    engineReady = false
    engineBuffering = false
    engineEnded = false
    endedSessionId = null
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
    val ended = engineEnded || endedSessionId != null
    mutableState.value = current.copy(
        title = detail?.itemTitle?.trim().orEmpty().ifEmpty { current.title },
        itemId = detail?.itemId ?: current.itemId,
        positionSeconds = computePositionSeconds(),
        durationSeconds = duration,
        isPlaying = detail?.transport?.playing == true && !ended,
        isBuffering = engineBuffering && !ended,
        isSynced = detail?.isSynced == true && !ended,
        watchingCount = detail?.watchingCount ?: 0,
        connectedSeats = detail?.connectedSeats.orEmpty(),
        pausedBy = detail?.transport?.pausedBy,
        controlPending = pendingControlCount > 0,
        actionError = actionError,
        sharedTierNames = detail?.transport?.session?.tierNames.orEmpty()
    )
}
