package blue.mariner.mariner.playback

import blue.mariner.mariner.core.playback.PlaybackPhase
import blue.mariner.mariner.core.playback.PlaybackPhaseEvent
import blue.mariner.mariner.core.playback.PlaybackPreferences
import blue.mariner.mariner.core.playback.PlaybackProgressTrigger

internal enum class PlaybackPresentation { Fullscreen, Minimized, RestoredAfterEnd }

internal val PlaybackSessionController.minimized: Boolean
    get() = presentation == PlaybackPresentation.Minimized

internal val PlaybackSessionController.presentationPreferences: PlaybackPreferences
    get() = when (presentation) {
        PlaybackPresentation.Fullscreen -> preferences
        else -> preferences.copy(autoplayNext = false)
    }

internal fun PlaybackSessionController.minimize() {
    presentation = PlaybackPresentation.Minimized
    extras.updateNextUpPreferences(presentationPreferences)
}

internal fun PlaybackSessionController.showFullscreen(itemId: String, title: String) {
    if (!minimized || currentItemId != itemId) {
        if (currentItemId != itemId) presentation = PlaybackPresentation.Fullscreen
        load(itemId, title)
        return
    }
    // A pending lookup can finish after expansion, including a zero-wait offer.
    presentation = if (machine.phase == PlaybackPhase.Ended) {
        finishHandled = true
        PlaybackPresentation.RestoredAfterEnd
    } else {
        PlaybackPresentation.Fullscreen
    }
}

/** User transport, lifecycle and teardown intents for the playback controller. */
internal fun PlaybackSessionController.togglePlayPause() {
    if (closed || lifecycle.backgrounded || machine.phase != PlaybackPhase.Ready) return
    val parked = lifecycle.parked
    if (parked != null) {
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

internal fun PlaybackSessionController.seekTo(positionMs: Long) {
    if (closed || machine.phase != PlaybackPhase.Ready) return
    val itemId = currentItemId ?: return
    val parked = lifecycle.parked
    val target = if (parked != null) {
        if (parked.itemId != itemId) return
        lifecycle.seekParked(positionMs, parked.durationMs)?.positionMs ?: return
    } else {
        val seek = timeline.seekTarget(positionMs) ?: return
        if (seek.engineMs == null) {
            requestCurrentProgressSave(scope, PlaybackProgressTrigger.Seek, seek.absoluteMs)
            restartSource(itemId, seek.absoluteMs, lifecycle.playIntent, reanchor = true)
            return
        }
        playbackEngine.seekTo(seek.engineMs)
        seek.absoluteMs
    }
    chosenStartPositionMs = target
    publishState()
    requestCurrentProgressSave(scope, PlaybackProgressTrigger.Seek, target)
}

internal fun PlaybackSessionController.parkHls(positionMs: Long, durationMs: Long) {
    val phase = machine.phase
    val parked = if (phase == PlaybackPhase.Ready || phase == PlaybackPhase.Loading) {
        lifecycle.detachHls(currentItemId.orEmpty(), positionMs, durationMs)
    } else {
        null
    }
    chosenStartPositionMs = parked?.positionMs ?: positionMs
    if (parked == null) {
        lifecycle.clearSource()
    } else if (phase == PlaybackPhase.Loading) {
        machine.apply(PlaybackPhaseEvent.ItemReady)
    }
    publishState()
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
