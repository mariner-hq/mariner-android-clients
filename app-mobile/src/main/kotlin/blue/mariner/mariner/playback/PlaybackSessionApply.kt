package blue.mariner.mariner.playback

import blue.mariner.mariner.core.playback.PlaybackMode

internal suspend fun PlaybackSessionController.applyResolved(
    itemId: String,
    resolved: ResolvedPlayback,
    operation: Long
) {
    if (operation != generation) return
    probe = resolved.probe
    plan = resolved.plan
    localPlayback = resolved.localCopy != null
    timeline.knownDurationMs = resolved.knownDurationMs
    timeline.mode = resolved.plan.mode
    buffering = false
    val promptMs = resolved.promptPositionMs
    if (promptMs != null && promptMs > 0L) {
        playIntent = false
        resumePrompt = PlaybackResumePromptUi(promptMs, resolved.knownDurationMs)
        pendingPrompt = PendingResumePrompt(
            itemId = itemId,
            resolved = resolved.copy(promptPositionMs = null),
            operation = operation
        )
        chosenStartPositionMs = promptMs
        publishState()
        return
    }
    resumePrompt = null
    pendingPrompt = null
    chosenStartPositionMs = resolved.resumeMs
    playIntent = resolved.playWhenReady && !backgrounded
    val extrasOperation = extrasEpoch
    val isExtrasCurrent = {
        extrasOperation == extrasEpoch && currentItemId == itemId && !closed
    }
    if (localPlayback) {
        extras.markLocal(itemId)
    } else {
        extras.startBackgroundExtras(itemId, isExtrasCurrent)
        launchSubtitleDiscovery(itemId, isExtrasCurrent)
    }
    publishState()
    val isCurrent = { operation == generation && !closed }
    val shouldPlay = { playIntent && !backgrounded }
    val subtitlePlan = if (localPlayback) {
        PlaybackSubtitleRenderPlan.Off
    } else {
        extras.subtitleRenderPlan(itemId, resolved.plan.mode, isExtrasCurrent)
    }
    appliedBurnInTrackId = (subtitlePlan as? PlaybackSubtitleRenderPlan.BurnIn)?.trackId
    if (!localPlayback) {
        activateSubtitlePlan(itemId, subtitlePlan, isExtrasCurrent)
    } else {
        clearSubtitleOverlayAndFetch(itemId)
    }
    val burnInTrackId = appliedBurnInTrackId
    when (resolved.plan.mode) {
        PlaybackMode.Direct -> preparer.prepareDirect(
            itemId = itemId,
            startPositionMs = resolved.resumeMs,
            resolved = resolved,
            subtitleConfigurations = emptyList(),
            isCurrent = isCurrent,
            playWhenReady = { resolved.playWhenReady && !backgrounded },
            volume = preferences.volumeFraction,
            publish = { publishState() }
        )
        PlaybackMode.Hls -> preparer.prepareHls(
            itemId = itemId,
            startPositionMs = resolved.resumeMs,
            hlsPlan = resolved.plan,
            subtitleTrackId = burnInTrackId,
            subtitleConfigurations = emptyList(),
            isCurrent = isCurrent,
            playWhenReady = shouldPlay,
            volume = preferences.volumeFraction,
            publish = { publishState() }
        )
    }
}
