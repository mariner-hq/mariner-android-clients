package blue.mariner.mariner.playback

import blue.mariner.mariner.core.playback.PlaybackPhase

internal fun PlaybackSessionController.onSubtitleTracksChanged(change: SubtitleTrackChange) {
    val account = observedAccount ?: return
    if (closed || localPlayback || currentItemId != change.itemId) return
    if (account.serverUrl != change.serverUrl || account.userId != change.userId) return
    launchSubtitleDiscovery(change.itemId, isCurrent = { isCurrentAccount(account) }, force = true)
}

internal fun PlaybackSessionController.launchSubtitleDiscovery(
    itemId: String,
    isCurrent: () -> Boolean,
    force: Boolean = false
) {
    val epoch = extrasEpoch
    subtitleRenderer.discover(
        itemId = itemId,
        force = force,
        isCurrent = {
            !closed &&
                !localPlayback &&
                currentItemId == itemId &&
                extrasEpoch == epoch &&
                isCurrent()
        },
        onLoaded = { updateSubtitleRendering(itemId) }
    )
}

internal fun PlaybackSessionController.subtitleSelectionFence(itemId: String): () -> Boolean =
    { !closed && currentItemId == itemId }

internal fun PlaybackSessionController.selectSubtitle(trackId: String?) {
    val itemId = currentItemId ?: return
    if (!canChangeSubtitles()) return
    if (extras.subtitles.select(itemId, timeline.mode ?: plan?.mode, trackId)) {
        updateSubtitleRendering(itemId)
    }
}

internal fun PlaybackSessionController.reapplySubtitlePreferences() {
    val itemId = currentItemId ?: return
    if (canChangeSubtitles() && extras.subtitles.isAutoChoice(itemId)) {
        updateSubtitleRendering(itemId)
    }
}

private fun PlaybackSessionController.canChangeSubtitles(): Boolean =
    !closed && !localPlayback && isLoadingOrReadyPhase()

internal fun PlaybackSessionController.applyPendingSubtitleSelection() {
    val itemId = currentItemId ?: return
    if (machine.phase == PlaybackPhase.Ready && subtitleRenderer.pendingChange) {
        updateSubtitleRendering(itemId)
    }
}

private fun PlaybackSessionController.updateSubtitleRendering(itemId: String) {
    val fence = subtitleSelectionFence(itemId)
    val renderPlan = extras.subtitles.renderPlan(itemId, timeline.mode ?: plan?.mode, fence)
    if (!fence()) return
    subtitleRenderer.update(itemId, renderPlan, fence)
    if (subtitleRenderer.pendingChange &&
        lifecycle.parked == null &&
        machine.phase == PlaybackPhase.Ready
    ) {
        restartSource(itemId, currentPositionMs(), lifecycle.playIntent && !lifecycle.backgrounded)
    } else {
        publishState()
    }
}
