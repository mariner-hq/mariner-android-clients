package blue.mariner.mariner.playback

import blue.mariner.mariner.core.playback.PlaybackPhase

internal fun PlaybackSessionController.extrasSnapshot(
    itemId: String,
    positionMs: Long,
    overlayVisible: Boolean
): PlaybackExtrasUi {
    if (localPlayback || itemId.isBlank()) return PlaybackExtrasUi()
    val (playerPositionSeconds, contentOffsetSeconds) = timeline.subtitleTimelineSeconds(positionMs)
    return extras.snapshot(
        itemId = itemId,
        mode = timeline.mode,
        positionMs = positionMs,
        playerPositionSeconds = playerPositionSeconds,
        contentOffsetSeconds = contentOffsetSeconds,
        overlayVisible = overlayVisible,
        pendingSubtitleSelection = subtitleRenderer.pendingChange
    )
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
