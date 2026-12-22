package blue.mariner.mariner.playback

import blue.mariner.mariner.core.playback.PlaybackPhase
import blue.mariner.mariner.core.playback.PlaybackPhaseEvent
import blue.mariner.mariner.core.playback.PlaybackProgressTrigger
import blue.mariner.mariner.core.playback.PlaybackResumeBehaviour
import kotlinx.coroutines.cancel

/** User transport, lifecycle and teardown intents for the playback controller. */
internal fun PlaybackSessionController.togglePlayPause() {
    if (closed || machine.phase != PlaybackPhase.Ready) return
    val parked = lifecycle.parked
    if (parked != null) {
        if (lifecycle.backgrounded) return
        playFromParked(parked)
        return
    }
    if (lifecycle.playIntent) {
        lifecycle.setPlayIntent(false)
        playbackEngine.pause()
        publishState()
        requestCurrentProgressSave(scope, PlaybackProgressTrigger.Final)
    } else {
        lifecycle.setPlayIntent(true)
        playbackEngine.play()
        publishState()
    }
}

private fun PlaybackSessionController.playFromParked(parked: ParkedSoloPlayback) {
    val itemId = currentItemId ?: return
    if (parked.itemId != itemId) return
    val currentPlan = plan ?: return
    val currentProbe = probe
    val targetMs = parked.positionMs.coerceAtLeast(0L)
    val preservedDurationMs = parked.durationMs.takeIf { it > 0L }
        ?: timeline.knownDurationMs
    val operation = ++generation
    cancelAttemptCore()
    buffering = false
    lifecycle.beginAttempt(playWhenReady = true)
    lifecycle.useSource(playbackSourceOwner(currentPlan.mode, local = false))
    preparer.clearSessionState()
    machine.apply(PlaybackPhaseEvent.BeginLoading)
    timeline.mode = currentPlan.mode
    timeline.hlsBaseOffsetMs = 0L
    timeline.hlsSessionDurationMs = 0L
    timeline.knownDurationMs = preservedDurationMs
    chosenStartPositionMs = targetMs
    extras.releasePreviewResources()
    publishState()
    loadJob = attemptLauncher.launch(operation) {
        val resolved = ResolvedPlayback(
            probe = currentProbe,
            plan = currentPlan,
            resumeMs = targetMs,
            knownDurationMs = preservedDurationMs,
            playWhenReady = true
        )
        applyResolved(itemId, resolved, operation)
    }
}

internal fun PlaybackSessionController.onBackground() {
    if (closed || lifecycle.backgrounded) return
    val phase = machine.phase
    val wasParked = lifecycle.parked != null
    val wasSoloHls = lifecycle.owner == PlaybackSourceOwner.SoloHls
    val capturedPosition = currentPositionMs()
    val capturedDuration = currentDurationMs()
    lifecycle.setBackgrounded(true)
    extras.onBackground()
    if (wasParked) {
        publishState()
        return
    }
    if (wasSoloHls) {
        detachSoloHlsForBackground(phase, capturedPosition, capturedDuration)
        return
    }
    if (phase == PlaybackPhase.Ready) {
        requestCurrentProgressSave(
            scope = cleanupScope,
            trigger = PlaybackProgressTrigger.Final,
            positionOverrideMs = capturedPosition,
            durationOverrideMs = capturedDuration
        )
    }
    if (resources.isPlayerActive()) playbackEngine.pause()
    resources.endActiveHlsBestEffort()
    publishState()
}

private fun PlaybackSessionController.detachSoloHlsForBackground(
    phase: PlaybackPhase,
    positionMs: Long,
    durationMs: Long
) {
    if (resources.isPlayerActive()) playbackEngine.pause()
    if (phase == PlaybackPhase.Ready) {
        requestCurrentProgressSave(
            scope = cleanupScope,
            trigger = PlaybackProgressTrigger.Final,
            positionOverrideMs = positionMs,
            durationOverrideMs = durationMs
        )
    }
    generation += 1
    loadJob?.cancel()
    loadJob = null
    collectors.cancel()
    resources.endActiveHlsBestEffort()
    resources.releasePlayer()
    buffering = false
    val parksSource = phase == PlaybackPhase.Ready || phase == PlaybackPhase.Loading
    if (parksSource) {
        val parked = lifecycle.detachHls(
            itemId = currentItemId.orEmpty(),
            positionMs = positionMs,
            durationMs = durationMs
        )
        if (parked != null) {
            chosenStartPositionMs = parked.positionMs
            if (phase == PlaybackPhase.Loading) {
                machine.apply(PlaybackPhaseEvent.ItemReady)
            }
        } else {
            chosenStartPositionMs = positionMs
            lifecycle.clearSource()
        }
    } else {
        chosenStartPositionMs = positionMs
        lifecycle.clearSource()
    }
    publishState()
}

internal fun PlaybackSessionController.onForeground() {
    if (closed) return
    lifecycle.setBackgrounded(false)
    extras.onForeground()
    if (resumePrompt != null || pendingPrompt != null) {
        when (preferences.resumeBehaviour) {
            PlaybackResumeBehaviour.Resume ->
                chooseResumePrompt(useResume = true)
            PlaybackResumeBehaviour.Restart ->
                chooseResumePrompt(useResume = false)
            PlaybackResumeBehaviour.Ask -> Unit
        }
    }
    publishState()
}

internal fun PlaybackSessionController.close() {
    if (closed) return
    closed = true
    finishPlayback(resetState = true)
}

internal fun PlaybackSessionController.dispose() {
    if (!closed) {
        closed = true
        finishPlayback(resetState = false)
    }
    // Terminal disposal bounds any in-flight start request lifetime and drops
    // recovery bookkeeping, while cleanupScope stays alive so the final
    // progress save and active-reader DELETE scheduled above can finish.
    requestScope.cancel()
    resources.clearPendingRecovery()
}
