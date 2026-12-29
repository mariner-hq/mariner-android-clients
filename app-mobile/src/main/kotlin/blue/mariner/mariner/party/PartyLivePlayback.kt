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

/** A pending attempt has its own identity even when reattaching the same shared session. */
internal sealed interface PartyLiveAttachment {
    val sessionId: String

    class Pending(override val sessionId: String) : PartyLiveAttachment

    class Prepared(override val sessionId: String, val timebase: PartyTimebase) :
        PartyLiveAttachment
}

private class PartyPlaylistTimeout : Exception()

internal fun PartyLiveViewModel.applyTransport(
    transport: PartyTransport,
    durationSeconds: Double,
    operation: Long
) {
    if (!isCurrent(operation) || backgrounded) return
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
    }
    val duration = durationSeconds.takeIf { it.isFinite() && it > 0.0 } ?: resolveDuration()
    if (duration > 0.0 &&
        transport.positionSeconds.isFinite() &&
        transport.positionSeconds >= duration
    ) {
        markSessionEnded(session.sessionId, pausePlayback = true)
        return
    }
    val timebase = prepared?.takeIf { it.sessionId == session.sessionId }?.timebase
        ?.copy(contentDuration = duration)
        ?: PartyTimebase(session.sessionStartSeconds, duration)
    val directive = PartyTransportSyncPlanner.directive(
        transport = transport,
        attachedSessionId = attachment?.sessionId,
        timebase = timebase,
        playerSeconds = if (prepared != null) engine.currentPositionMs() / 1000.0 else null,
        isReady = engineReady,
        hasItem = prepared != null,
        isPlaying = engine.isPlaying()
    )
    if (directive == PartyTransportDirective.Ignore) return
    observation = PartyTransportObservation(
        transport.positionSeconds,
        transport.playing,
        clock.nowMillis()
    )
    reconcileSeekHold(transport)
    when (directive) {
        PartyTransportDirective.Ignore -> return
        is PartyTransportDirective.Attach ->
            startAttach(directive.session, transport, duration, operation)
        is PartyTransportDirective.Update -> {
            directive.update.seekPlayerSeconds?.let { seconds ->
                if (prepared != null && engineReady) {
                    engine.seekTo((seconds * 1000.0).roundToLong().coerceAtLeast(0L))
                }
            }
            directive.update.localPlaybackChange?.let { play ->
                if (play) engine.play() else engine.pause()
            }
        }
    }
    publish()
}

internal fun PartyLiveViewModel.cancelPendingAttach() {
    if (attachment is PartyLiveAttachment.Pending) attachment = null
    attachJob?.cancel()
    attachJob = null
}

private fun PartyLiveViewModel.startAttach(
    session: PartySessionInfo,
    transport: PartyTransport,
    durationSeconds: Double,
    operation: Long
) {
    val previousSessionId = attachment?.sessionId
    if (prepared != null || engineReady) engine.pause()
    cancelPendingAttach()
    val attempt = PartyLiveAttachment.Pending(session.sessionId)
    attachment = attempt
    engineReady = false
    engineBuffering = false
    if (mutableState.value.phase is PartyLivePhase.PlaybackEnded ||
        (previousSessionId != null && previousSessionId != session.sessionId)
    ) {
        setPhase(PartyLivePhase.Loading)
    }
    attachJob = viewModelScope.launch {
        attachSession(attempt, session, transport, durationSeconds, operation)
    }
}

private suspend fun PartyLiveViewModel.attachSession(
    attempt: PartyLiveAttachment.Pending,
    session: PartySessionInfo,
    transport: PartyTransport,
    durationSeconds: Double,
    operation: Long
) {
    val isCurrentAttach = { attachment === attempt && !backgrounded && isCurrent(operation) }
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
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: RuntimeException) {
            if (isCurrentAttach()) {
                failWith(context.getString(R.string.playback_errorMessage))
            }
            return
        }
        if (!isCurrentAttach()) return
        attachment = PartyLiveAttachment.Prepared(session.sessionId, timebase)
        publish()
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: PartyPlaylistTimeout) {
        if (isCurrentAttach()) {
            failWith(context.getString(R.string.playback_errorPlaylistTimeout))
        }
    } catch (error: MarinerError) {
        if (!isCurrentAttach()) return
        if (error is MarinerError.Unauthorized) {
            routeUnauthorized(operation)
        } else {
            failWith(errorMessages.partyMessage(error))
        }
    }
}

private suspend fun PartyLiveViewModel.awaitPlaylistReady(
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
    // Until prepare replaces the player, callbacks still belong to the previous session.
    val session = prepared ?: return
    when (event) {
        PlaybackEngineEvent.Ready, PlaybackEngineEvent.Playing -> {
            engineReady = true
            engineBuffering = false
            if (backgrounded) engine.pause()
            val ready = event == PlaybackEngineEvent.Ready
            if (endedSessionId == null &&
                (ready || !backgrounded) &&
                mutableState.value.phase is PartyLivePhase.Loading
            ) {
                setPhase(PartyLivePhase.Ready)
            }
            val detail = mutableState.value.detail
            if (ready && endedSessionId == null) {
                detail?.transport?.let { applyTransport(it, detail.durationSeconds, generation) }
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
        PlaybackEngineEvent.Ended -> markSessionEnded(session.sessionId)
        is PlaybackEngineEvent.Failed -> handleEngineFailure(event)
    }
}

internal fun PartyLiveViewModel.markSessionEnded(
    sessionId: String,
    pausePlayback: Boolean = false
) {
    endedSessionId = sessionId
    engineBuffering = false
    if (pausePlayback && engine.isPlaying()) engine.pause()
    cancelPendingAttach()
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
    endRoom(PartyLivePhase.Failed(message, canRetry = retryable))
}

internal fun PartyLiveViewModel.releasePlayer() {
    cancelPendingAttach()
    attachment = null
    engineReady = false
    engineBuffering = false
    endedSessionId = null
    engine.release()
}

internal fun PartyLiveViewModel.publish() {
    val current = mutableState.value
    val detail = current.detail
    val duration = resolveDuration()
    val ended = endedSessionId != null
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
        sharedTierNames = detail?.transport?.session?.tierNames.orEmpty()
    )
}
