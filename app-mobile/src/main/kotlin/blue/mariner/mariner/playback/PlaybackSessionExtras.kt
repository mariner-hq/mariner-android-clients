package blue.mariner.mariner.playback

import blue.mariner.mariner.core.playback.PlaybackPhase
import blue.mariner.mariner.core.playback.PlaybackPhaseEvent
import kotlinx.coroutines.launch

internal fun PlaybackSessionController.selectSubtitle(trackId: String?) {
    if (closed || localPlayback) return
    val itemId = currentItemId ?: return
    val mode = timeline.mode
    val before = extras.subtitleRenderPlan(itemId, mode)
    if (!extras.selectSubtitle(itemId, mode, trackId)) return
    val after = extras.subtitleRenderPlan(itemId, mode)
    publishState()
    if (after != before) restartForSubtitleChange(itemId)
}

internal fun PlaybackSessionController.reloadSubtitles() {
    if (closed || localPlayback) return
    val itemId = currentItemId ?: return
    val epoch = extrasEpoch
    val operation = generation
    val before = extras.subtitleRenderPlan(itemId, timeline.mode)
    scope.launch {
        val isCurrent = {
            !closed && currentItemId == itemId && epoch == extrasEpoch
        }
        extras.loadSubtitles(itemId, isCurrent, force = true)
        if (!isCurrent()) return@launch
        val after = extras.subtitleRenderPlan(itemId, timeline.mode)
        publishState()
        if (after != before && operation == generation && machine.phase == PlaybackPhase.Ready) {
            restartForSubtitleChange(itemId)
        }
    }
}

private fun PlaybackSessionController.restartForSubtitleChange(itemId: String) {
    val currentPlan = plan ?: return
    if (machine.phase != PlaybackPhase.Ready) return
    val targetMs = timeline.absolutePositionMs()
    val shouldPlay = playIntent && !backgrounded
    val currentProbe = probe
    val operation = ++generation
    cancelAttemptCore()
    buffering = false
    preparer.clearSessionState()
    machine.apply(PlaybackPhaseEvent.BeginLoading)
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
    val endMs = extras.activeSkipEndMs(itemId, timeline.absolutePositionMs()) ?: return
    seekTo(endMs)
}

internal fun PlaybackSessionController.previousChapter() {
    if (closed || localPlayback) return
    val itemId = currentItemId ?: return
    if (machine.phase != PlaybackPhase.Ready) return
    val start = extras.previousChapterStartMs(itemId, timeline.absolutePositionMs()) ?: return
    seekTo(start)
}

internal fun PlaybackSessionController.nextChapter() {
    if (closed || localPlayback) return
    val itemId = currentItemId ?: return
    if (machine.phase != PlaybackPhase.Ready) return
    val start = extras.nextChapterStartMs(itemId, timeline.absolutePositionMs()) ?: return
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
    extras.releasePreviewResources()
    publishState()
}
