package blue.mariner.mariner.tv.playback

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackPhase
import blue.mariner.mariner.core.playback.PlaybackPhaseEvent
import blue.mariner.mariner.core.playback.PlaybackProgressTrigger
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.gateway.TvServerIds
import blue.mariner.mariner.tv.session.TvAccountIdentity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal fun TvPlaybackSessionController.failPlayback(message: String) {
    val wasReady = machine.phase == PlaybackPhase.Ready && mode != null && playerActive
    if (wasReady) {
        val position = absolutePositionMs()
        chosenStartPositionMs = position
        requestProgressSave(cleanupScope, PlaybackProgressTrigger.Final, position)
    }
    generation += 1
    cancelAttemptJobs()
    machine.apply(PlaybackPhaseEvent.Fail(message))
    buffering = false
    playIntent = false
    parkedForBackground = false
    wasPlayingWhenParked = false
    publishState()
    endActiveHlsBestEffort()
    releaseEngine()
}

internal fun TvPlaybackSessionController.handleUnauthorizedFailure() {
    if (unauthorizedRouted) return
    val account = observedAccount
    if (account != null && !isCurrentAccount(account)) return
    unauthorizedRouted = true
    generation += 1
    cancelAttemptJobs()
    buffering = false
    playIntent = false
    parkedForBackground = false
    wasPlayingWhenParked = false
    mode = null
    machine.apply(
        PlaybackPhaseEvent.Unauthorized(context.getString(R.string.tvLogin_sessionExpired))
    )
    publishState()
    val sessionId = takeActiveHlsSession()
    releaseEngine()
    cleanupScope.launch {
        try {
            sessionGateway.handleUnauthorized()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: SessionStorageException) {
            // The session gateway has already exposed the expiry notice.
        }
    }
    if (sessionId != null) endHlsSessionBestEffort(sessionId)
}

internal fun TvPlaybackSessionController.resetForSessionChange() {
    generation += 1
    cancelAttemptJobs()
    buffering = false
    backgrounded = false
    parkedForBackground = false
    wasPlayingWhenParked = false
    playIntent = false
    mode = null
    hlsBaseOffsetMs = 0L
    hlsSessionDurationMs = 0L
    knownDurationMs = 0L
    plan = null
    probe = null
    hasFallenBack = false
    currentItemId = null
    currentTitle = ""
    started = false
    unauthorizedRouted = false
    chosenStartPositionMs = null
    progressSync.reset()
    machine.apply(PlaybackPhaseEvent.Reset)
    mutableState.value = TvPlaybackUiState()
}

internal fun TvPlaybackSessionController.requestProgressSave(
    scope: CoroutineScope,
    trigger: PlaybackProgressTrigger,
    positionOverrideMs: Long? = null
) {
    val itemId = currentItemId ?: return
    val duration = durationMs()
    if (duration <= 0L) return
    if (positionOverrideMs == null && trigger == PlaybackProgressTrigger.Final && !playerActive) {
        return
    }
    val position = positionOverrideMs ?: absolutePositionMs()
    val operation = generation
    progressSync.save(
        scope = scope,
        itemId = itemId,
        positionMs = position,
        durationMs = duration,
        trigger = trigger,
        isOperationCurrent = {
            operation == generation && currentItemId == itemId && !closed
        },
        account = observedAccount
    )
}

internal fun TvPlaybackSessionController.publishState() {
    val itemId = currentItemId.orEmpty()
    val position = absolutePositionMs()
    val duration = durationMs()
    mutableState.value = tvPlaybackUiState(
        itemId = currentItemId,
        title = currentTitle,
        phase = machine.phase,
        buffering = buffering,
        positionMs = position,
        durationMs = duration,
        isPlaying = playIntent && machine.phase == PlaybackPhase.Ready,
        mode = mode,
        reason = plan?.reason
    )
}

internal fun TvPlaybackSessionController.absolutePositionMs(): Long {
    if (playerActive && machine.phase != PlaybackPhase.Loading) {
        val raw = engine.currentPositionMs().coerceAtLeast(0L)
        return if (mode == PlaybackMode.Hls) hlsBaseOffsetMs + raw else raw
    }
    return chosenStartPositionMs?.coerceAtLeast(0L) ?: 0L
}

internal fun TvPlaybackSessionController.durationMs(): Long = when (mode) {
    PlaybackMode.Hls -> when {
        hlsSessionDurationMs > 0L -> hlsSessionDurationMs
        knownDurationMs > 0L -> knownDurationMs
        else -> 0L
    }
    PlaybackMode.Direct -> {
        val engineDuration = if (playerActive) engine.durationMs() else 0L
        if (engineDuration > 0L) engineDuration else knownDurationMs
    }
    null -> knownDurationMs
}

internal fun TvPlaybackSessionController.isBeyondSeekWindow(engineTargetMs: Long): Boolean {
    val seekableEnd = engine.seekableEndMs() ?: engine.durationMs().takeIf { it > 0L }
    return seekableEnd != null && engineTargetMs > seekableEnd
}

internal fun TvPlaybackSessionController.isCurrent(operation: Long): Boolean =
    operation == generation && !closed

internal fun TvPlaybackSessionController.isCurrentAccount(account: TvAccountIdentity?): Boolean =
    account != null && sessionGateway.session.value?.let(TvAccountIdentity::from) == account

internal fun TvPlaybackSessionController.cancelJobs() {
    loadJob?.cancel()
    loadJob = null
    engineJob?.cancel()
    engineJob = null
    tickerJob?.cancel()
    tickerJob = null
}

internal fun TvPlaybackSessionController.cancelAttemptJobs() {
    cancelJobs()
    endActiveHlsBestEffort()
    releaseEngine()
}

internal fun TvPlaybackSessionController.releaseEngine() {
    if (!playerActive) return
    playerActive = false
    engine.release()
}

internal fun TvPlaybackSessionController.takeActiveHlsSession(): String? {
    val sessionId = activeHlsSessionId
    activeHlsSessionId = null
    return sessionId
}

internal fun TvPlaybackSessionController.endActiveHlsBestEffort() {
    takeActiveHlsSession()?.let(::endHlsSessionBestEffort)
}

internal fun TvPlaybackSessionController.endStartedHlsSessionBestEffort(sessionId: String) {
    if (TvServerIds.isValid(sessionId)) {
        endHlsSessionBestEffort(sessionId)
    }
}

internal fun TvPlaybackSessionController.endHlsSessionBestEffort(sessionId: String) {
    if (!TvServerIds.isValid(sessionId)) return
    cleanupScope.launch {
        withTimeoutOrNull(timing.hlsDeleteTimeoutMs.coerceAtLeast(1L)) {
            try {
                gateway.endHlsSession(sessionId, clientSessionId)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: MarinerError) {
                // Best-effort session cleanup; the server idle timeout backstops it.
            } catch (_: RuntimeException) {
                // Best-effort session cleanup; the server idle timeout backstops it.
            }
        }
    }
}

internal fun TvPlaybackSessionController.onBackground() {
    if (closed || backgrounded) return
    backgrounded = true
    if (!started) return
    when (machine.phase) {
        PlaybackPhase.Ready -> parkForBackground(
            wasPlaying = playIntent,
            positionMs = absolutePositionMs()
        )
        PlaybackPhase.Loading -> parkForBackground(
            wasPlaying = playIntent,
            positionMs = null
        )
        is PlaybackPhase.Failed -> {
            playIntent = false
            parkedForBackground = false
            wasPlayingWhenParked = false
        }
        PlaybackPhase.Ended -> {
            playIntent = false
            parkedForBackground = false
            wasPlayingWhenParked = false
            endActiveHlsBestEffort()
            releaseEngine()
        }
        PlaybackPhase.Idle -> Unit
    }
}

internal fun TvPlaybackSessionController.onForeground() {
    if (closed) return
    backgrounded = false
    if (!parkedForBackground) return
    parkedForBackground = false
    val shouldPlay = wasPlayingWhenParked
    wasPlayingWhenParked = false
    startAttempt(
        fallback = false,
        fallbackPositionMs = 0L,
        playWhenReady = shouldPlay,
        startAtZero = false,
        fixedStartMs = chosenStartPositionMs,
        preservedDurationMs = knownDurationMs
    )
}

private fun TvPlaybackSessionController.parkForBackground(wasPlaying: Boolean, positionMs: Long?) {
    if (positionMs != null) {
        chosenStartPositionMs = positionMs
        requestProgressSave(cleanupScope, PlaybackProgressTrigger.Final, positionMs)
    }
    playIntent = false
    parkedForBackground = true
    wasPlayingWhenParked = wasPlaying
    generation += 1
    if (playerActive) engine.pause()
    cancelAttemptJobs()
    machine.apply(PlaybackPhaseEvent.BeginLoading)
    buffering = false
    publishState()
}

internal fun TvPlaybackSessionController.handleEngineEvent(
    event: TvPlaybackEngineEvent,
    operation: Long
) {
    when (event) {
        TvPlaybackEngineEvent.Ready -> {
            machine.apply(PlaybackPhaseEvent.ItemReady)
            buffering = false
            if (mode == PlaybackMode.Direct) {
                val engineDuration = engine.durationMs()
                if (engineDuration > 0L) knownDurationMs = engineDuration
            }
            publishState()
        }
        TvPlaybackEngineEvent.Buffering -> {
            buffering = true
            publishState()
        }
        TvPlaybackEngineEvent.Playing -> {
            playIntent = true
            publishState()
        }
        TvPlaybackEngineEvent.Paused -> {
            playIntent = false
            buffering = false
            publishState()
        }
        TvPlaybackEngineEvent.Ended -> {
            machine.apply(PlaybackPhaseEvent.End)
            buffering = false
            playIntent = false
            val endPosition = durationMs().takeIf { it > 0L } ?: absolutePositionMs()
            chosenStartPositionMs = endPosition
            requestProgressSave(cleanupScope, PlaybackProgressTrigger.Final, endPosition)
            endActiveHlsBestEffort()
            publishState()
        }
        is TvPlaybackEngineEvent.Failed -> handleEngineFailure(event, operation)
    }
}

internal fun TvPlaybackSessionController.handleEngineFailure(
    event: TvPlaybackEngineEvent.Failed,
    operation: Long
) {
    if (event.unauthorized) {
        if (observedAccount == null || isCurrentAccount(observedAccount)) {
            handleUnauthorizedFailure()
        } else {
            failPlayback(context.getString(R.string.tvPlayback_errorMessage))
        }
        return
    }
    if (mode == PlaybackMode.Direct && !hasFallenBack) {
        val position = absolutePositionMs()
        val shouldPlay = playIntent && !backgrounded
        if (!isCurrent(operation)) return
        chosenStartPositionMs = position
        startAttempt(
            fallback = true,
            fallbackPositionMs = position,
            playWhenReady = shouldPlay,
            startAtZero = false,
            fixedStartMs = null,
            preservedDurationMs = knownDurationMs
        )
        return
    }
    val message = when (event.statusCode) {
        404, 416 -> context.getString(R.string.tvPlayback_errorUnavailable)
        422 -> context.getString(R.string.tvPlayback_errorNotPlayable)
        else -> context.getString(R.string.tvPlayback_errorMessage)
    }
    failPlayback(message)
}
