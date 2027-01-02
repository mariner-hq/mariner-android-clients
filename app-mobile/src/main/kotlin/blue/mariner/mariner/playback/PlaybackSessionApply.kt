package blue.mariner.mariner.playback

import blue.mariner.mariner.core.playback.PlaybackMode

internal suspend fun PlaybackSessionController.prepareResolved(
    itemId: String,
    resolved: ResolvedPlayback,
    operation: Long,
    refreshExtras: Boolean
) {
    val owner = playbackSourceOwner(resolved.plan.mode, localPlayback)
    lifecycle.useSource(owner)
    val extrasOperation = extrasEpoch
    val isExtrasCurrent = {
        extrasOperation == extrasEpoch && currentItemId == itemId && !closed
    }
    if (refreshExtras && !localPlayback && !music) {
        extras.startBackgroundExtras(itemId, isExtrasCurrent)
        launchSubtitleDiscovery(itemId, isExtrasCurrent)
    }
    publishState()
    val isCurrent = { operation == generation && !closed }
    if (!isCurrent()) return
    val shouldPlay = { lifecycle.playIntent && !lifecycle.backgrounded }
    val subtitlePlan = if (localPlayback || music) {
        PlaybackSubtitleRenderPlan.Off
    } else {
        extras.subtitles.renderPlan(itemId, resolved.plan.mode, isExtrasCurrent)
    }
    val burnInTrackId = subtitleRenderer.prepare(itemId, subtitlePlan, isExtrasCurrent)
    if (!isCurrent()) return
    // A stop clears autoplay even if the Activity returns before resolution completes.
    val interrupted = resolved.playWhenReady && !lifecycle.playIntent
    if (owner == PlaybackSourceOwner.SoloHls && (lifecycle.backgrounded || interrupted)) {
        parkHls(resolved.resumeMs, currentDurationMs())
        return
    }
    when (resolved.plan.mode) {
        PlaybackMode.Direct -> preparer.prepareDirect(
            itemId = itemId,
            startPositionMs = resolved.resumeMs,
            resolved = resolved,
            isCurrent = isCurrent,
            playWhenReady = shouldPlay,
            volume = preferences.volumeFraction,
            publish = { publishState() }
        )
        PlaybackMode.Hls -> preparer.prepareHls(
            itemId = itemId,
            startPositionMs = resolved.resumeMs,
            hlsPlan = resolved.plan,
            subtitleTrackId = burnInTrackId,
            isCurrent = isCurrent,
            playWhenReady = shouldPlay,
            volume = preferences.volumeFraction,
            publish = { publishState() }
        )
    }
}
