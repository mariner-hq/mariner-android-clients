package blue.mariner.mariner.playback

import blue.mariner.mariner.core.playback.PlaybackPhase
import blue.mariner.mariner.core.playback.PlaybackProgressTrigger

/** User transport, lifecycle and teardown intents for the playback controller. */
internal fun PlaybackSessionController.togglePlayPause() {
    if (closed || machine.phase != PlaybackPhase.Ready) return
    val parked = lifecycle.parked
    if (parked != null) {
        if (lifecycle.backgrounded) return
        restartSource(parked.itemId, parked.positionMs, playWhenReady = true)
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
    if (resources.isPlayerActive()) playbackEngine.pause()
    if (phase == PlaybackPhase.Ready) {
        requestCurrentProgressSave(
            scope = cleanupScope,
            trigger = PlaybackProgressTrigger.Final,
            positionOverrideMs = capturedPosition,
            durationOverrideMs = capturedDuration
        )
    }
    if (wasSoloHls) {
        invalidateAttempt()
        resources.releaseAttempt()
        parkHls(capturedPosition, capturedDuration)
    } else {
        publishState()
    }
}

internal fun PlaybackSessionController.onForeground() {
    if (closed) return
    lifecycle.setBackgrounded(false)
    extras.onForeground()
    applyResumePreference()
    publishState()
}
