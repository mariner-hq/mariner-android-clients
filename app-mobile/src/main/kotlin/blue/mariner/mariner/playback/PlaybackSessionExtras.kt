package blue.mariner.mariner.playback

import blue.mariner.mariner.core.playback.PlaybackPhase
import blue.mariner.mariner.core.playback.PlaybackPhaseEvent
import kotlinx.coroutines.launch

internal fun PlaybackSessionController.selectSubtitle(trackId: String?) {
    if (closed || localPlayback) return
    val itemId = currentItemId ?: return
    val phase = machine.phase
    if (phase == PlaybackPhase.Ended ||
        phase is PlaybackPhase.Failed ||
        phase == PlaybackPhase.Idle
    ) {
        return
    }
    val mode = timeline.mode ?: plan?.mode
    val fence = subtitleSelectionFence(itemId)
    if (!extras.selectSubtitle(itemId, mode, trackId)) return
    val after = extras.subtitleRenderPlan(itemId, mode, fence)
    activateSubtitlePlan(itemId, after, fence)
    val parked = lifecycle.parked != null
    if (after is PlaybackSubtitleRenderPlan.BurnIn) {
        if (!parked && machine.phase == PlaybackPhase.Ready) {
            pendingBurnInTrackId = null
            if (after.trackId != appliedBurnInTrackId) {
                restartForSubtitleChange(itemId)
                return
            }
        } else {
            pendingBurnInTrackId = after.trackId
        }
    } else {
        pendingBurnInTrackId = null
    }
    publishState()
}

internal fun PlaybackSessionController.reloadSubtitles() {
    if (closed || localPlayback) return
    val itemId = currentItemId ?: return
    launchSubtitleDiscovery(
        itemId = itemId,
        isCurrent = { !closed && currentItemId == itemId },
        force = true
    )
    publishState()
}

internal fun PlaybackSessionController.restartForSubtitleChange(itemId: String) {
    val currentPlan = plan ?: return
    if (machine.phase != PlaybackPhase.Ready) return
    val targetMs = currentPositionMs()
    val shouldPlay = lifecycle.playIntent && !lifecycle.backgrounded
    val currentProbe = probe
    val operation = ++generation
    cancelAttemptCore()
    buffering = false
    lifecycle.beginAttempt(playWhenReady = shouldPlay)
    lifecycle.useSource(playbackSourceOwner(currentPlan.mode, local = false))
    preparer.clearSessionState()
    machine.apply(PlaybackPhaseEvent.BeginLoading)
    chosenStartPositionMs = targetMs
    extras.releasePreviewResources()
    publishState()
    loadJob = attemptLauncher.launch(operation) {
        val resolved = ResolvedPlayback(
            probe = currentProbe,
            plan = currentPlan,
            resumeMs = targetMs,
            knownDurationMs = timeline.knownDurationMs,
            playWhenReady = shouldPlay
        )
        applyResolved(itemId, resolved, operation)
    }
}

internal fun PlaybackSessionController.skipActiveMarker() {
    if (closed || localPlayback) return
    val itemId = currentItemId ?: return
    if (machine.phase != PlaybackPhase.Ready) return
    val endMs = extras.activeSkipEndMs(itemId, currentPositionMs()) ?: return
    seekTo(endMs)
}

internal fun PlaybackSessionController.previousChapter() {
    if (closed || localPlayback) return
    val itemId = currentItemId ?: return
    if (machine.phase != PlaybackPhase.Ready) return
    val start = extras.previousChapterStartMs(itemId, currentPositionMs()) ?: return
    seekTo(start)
}

internal fun PlaybackSessionController.nextChapter() {
    if (closed || localPlayback) return
    val itemId = currentItemId ?: return
    if (machine.phase != PlaybackPhase.Ready) return
    val start = extras.nextChapterStartMs(itemId, currentPositionMs()) ?: return
    seekTo(start)
}

internal fun PlaybackSessionController.seekToChapter(index: Int) {
    if (closed || localPlayback) return
    val itemId = currentItemId ?: return
    if (machine.phase != PlaybackPhase.Ready) return
    val start = extras.chapterStartMs(itemId, index) ?: return
    seekTo(start)
}

internal fun PlaybackSessionController.previewTrickplay(positionMs: Long) {
    if (closed || localPlayback) return
    if (machine.phase != PlaybackPhase.Ready) return
    val itemId = currentItemId ?: return
    val epoch = extrasEpoch
    val operation = generation
    extras.previewAt(itemId, positionMs) {
        !closed &&
            currentItemId == itemId &&
            epoch == extrasEpoch &&
            operation == generation
    }
}

internal fun PlaybackSessionController.clearTrickplayPreview() {
    if (closed) return
    extras.clearPreview()
    publishState()
}
