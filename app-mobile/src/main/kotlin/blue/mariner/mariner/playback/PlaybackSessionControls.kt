package blue.mariner.mariner.playback

import blue.mariner.mariner.core.playback.PlaybackPhase
import blue.mariner.mariner.core.playback.PlaybackProgressTrigger

/** User transport, lifecycle and teardown intents for the playback controller. */
internal fun PlaybackSessionController.togglePlayPause() {
    if (closed || machine.phase != PlaybackPhase.Ready) return
    if (playIntent) {
        playIntent = false
        playbackEngine.pause()
        publishState()
        requestCurrentProgressSave(scope, PlaybackProgressTrigger.Final)
    } else {
        playIntent = true
        playbackEngine.play()
        publishState()
    }
}

internal fun PlaybackSessionController.onBackground() {
    if (closed) return
    backgrounded = true
    val phase = machine.phase
    playIntent = false
    if (resources.isPlayerActive()) playbackEngine.pause()
    extras.onBackground()
    resources.takeActiveHlsSession()?.let(resources::endHlsSessionBestEffort)
    publishState()
    if (phase == PlaybackPhase.Ready) {
        requestCurrentProgressSave(cleanupScope, PlaybackProgressTrigger.Final)
    }
}

internal fun PlaybackSessionController.onForeground() {
    if (closed) return
    backgrounded = false
    extras.onForeground()
    if (resumePrompt != null || pendingPrompt != null) {
        when (preferences.resumeBehaviour) {
            blue.mariner.mariner.core.playback.PlaybackResumeBehaviour.Resume ->
                chooseResumePrompt(useResume = true)
            blue.mariner.mariner.core.playback.PlaybackResumeBehaviour.Restart ->
                chooseResumePrompt(useResume = false)
            blue.mariner.mariner.core.playback.PlaybackResumeBehaviour.Ask -> Unit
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
}
