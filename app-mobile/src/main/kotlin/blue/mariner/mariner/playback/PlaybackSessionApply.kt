package blue.mariner.mariner.playback

import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackPhaseEvent

internal suspend fun PlaybackSessionController.applyResolved(
    itemId: String,
    resolved: ResolvedPlayback,
    operation: Long
) {
    if (operation != generation) return
    val owner = playbackSourceOwner(
        mode = resolved.plan.mode,
        local = resolved.localCopy != null
    )
    probe = resolved.probe
    plan = resolved.plan
    localPlayback = resolved.localCopy != null
    timeline.knownDurationMs = resolved.knownDurationMs
    timeline.mode = resolved.plan.mode
    buffering = false
    val promptMs = resolved.promptPositionMs
    if (promptMs != null && promptMs > 0L) {
        lifecycle.setPlayIntent(false)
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
    lifecycle.useSource(owner)
    lifecycle.setPlayIntent(resolved.playWhenReady && !lifecycle.backgrounded)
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
    val shouldPlay = { lifecycle.playIntent && !lifecycle.backgrounded }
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
    if (owner == PlaybackSourceOwner.SoloHls && lifecycle.backgrounded) {
        val durationMs = resolved.knownDurationMs.takeIf { it > 0L } ?: currentDurationMs()
        val parked = lifecycle.detachHls(itemId, resolved.resumeMs, durationMs)
        if (parked != null) {
            chosenStartPositionMs = parked.positionMs
            machine.apply(PlaybackPhaseEvent.ItemReady)
            publishState()
            return
        }
    }
    val burnInTrackId = appliedBurnInTrackId
    when (resolved.plan.mode) {
        PlaybackMode.Direct -> preparer.prepareDirect(
            itemId = itemId,
            startPositionMs = resolved.resumeMs,
            resolved = resolved,
            subtitleConfigurations = emptyList(),
            isCurrent = isCurrent,
            playWhenReady = { resolved.playWhenReady && !lifecycle.backgrounded },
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
