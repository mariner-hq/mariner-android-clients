package blue.mariner.mariner.playback

import blue.mariner.mariner.R
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackPhaseEvent
import blue.mariner.mariner.core.playback.PlaybackProgressTrigger
import blue.mariner.mariner.core.session.SessionStorageException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal fun PlaybackSessionController.releaseLocalPlaybackForPurge() {
    clearResumePromptState()
    localPlayback = false
    generation += 1
    loadJob?.cancel()
    loadJob = null
    collectors.cancel()
    buffering = false
    lifecycle.reset()
    timeline.mode = null
    plan = null
    resources.releasePlayer()
    resources.clearPendingRecovery()
    extrasEpoch += 1
    cancelSubtitleJobs()
    extras.reset()
    machine.apply(
        PlaybackPhaseEvent.Fail(context.getString(R.string.playback_localUnavailable))
    )
    publishState()
}

internal fun PlaybackSessionController.currentPositionMs(): Long = lifecycle.positionMs(
    enginePositionMs = if (resources.isPlayerActive()) {
        timeline.absolutePositionMs()
    } else {
        null
    },
    fallbackPositionMs = chosenStartPositionMs ?: 0L
)

internal fun PlaybackSessionController.currentDurationMs(): Long =
    lifecycle.durationMs(timeline.durationMs())

internal fun PlaybackSessionController.releaseAttemptResources(saveFinal: Boolean) {
    collectors.cancel()
    if (saveFinal) requestCurrentProgressSave(cleanupScope, PlaybackProgressTrigger.Final)
    resources.endActiveHlsBestEffort()
    resources.releasePlayer()
}

internal fun PlaybackSessionController.reanchorHls(itemId: String, targetMs: Long) {
    val currentPlan = plan ?: return
    val shouldPlay = lifecycle.playIntent && !lifecycle.backgrounded
    val fence = subtitleSelectionFence(itemId)
    val subtitlePlan = extras.subtitleRenderPlan(itemId, PlaybackMode.Hls, fence)
    appliedBurnInTrackId = (subtitlePlan as? PlaybackSubtitleRenderPlan.BurnIn)?.trackId
    activateSubtitlePlan(itemId, subtitlePlan, fence)
    val burnInTrackId = appliedBurnInTrackId
    chosenStartPositionMs = targetMs
    val operation = ++generation
    cancelAttemptCore()
    buffering = false
    lifecycle.beginAttempt(playWhenReady = shouldPlay)
    lifecycle.useSource(PlaybackSourceOwner.SoloHls)
    preparer.clearSessionState()
    machine.apply(PlaybackPhaseEvent.BeginLoading)
    timeline.mode = null
    timeline.hlsBaseOffsetMs = 0L
    extras.releasePreviewResources()
    publishState()
    loadJob = attemptLauncher.launch(operation) {
        val isCurrent = { operation == generation && !closed }
        preparer.prepareHls(
            itemId = itemId,
            startPositionMs = targetMs,
            hlsPlan = currentPlan,
            subtitleTrackId = burnInTrackId,
            subtitleConfigurations = emptyList(),
            isCurrent = isCurrent,
            playWhenReady = {
                lifecycle.playIntent && !lifecycle.backgrounded && shouldPlay
            },
            volume = preferences.volumeFraction,
            publish = { publishState() }
        )
    }
}

internal fun PlaybackSessionController.handleUnauthorizedFailure(operation: Long? = null) {
    if (operation != null && operation != generation) return
    clearResumePromptState()
    if (unauthorizedRouted) return
    val account = observedAccount
    if (account != null && !isCurrentAccount(account)) return
    unauthorizedRouted = true
    generation += 1
    loadJob?.cancel()
    loadJob = null
    collectors.cancel()
    buffering = false
    lifecycle.setPlayIntent(false)
    lifecycle.clearSource()
    extrasEpoch += 1
    cancelSubtitleJobs()
    extras.reset()
    val message = context.getString(R.string.login_sessionExpired)
    machine.apply(PlaybackPhaseEvent.Unauthorized(message))
    publishState()
    resources.releasePlayer()
    resources.endActiveHlsBestEffort()
    resources.clearPendingRecovery()
    cleanupScope.launch {
        try {
            sessionGateway.handleUnauthorized()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: SessionStorageException) {
            // The session gateway has already exposed the expiry notice.
        }
    }
}

internal fun PlaybackSessionController.finishPlayback(resetState: Boolean) {
    clearResumePromptState()
    finishHandled = false
    chosenStartPositionMs = null
    generation += 1
    loadJob?.cancel()
    loadJob = null
    collectors.cancel()
    buffering = false
    lifecycle.setPlayIntent(false)
    if (!unauthorizedRouted) {
        requestCurrentProgressSave(cleanupScope, PlaybackProgressTrigger.Final)
    }
    localPlayback = false
    extrasEpoch += 1
    cancelSubtitleJobs()
    extras.reset()
    resources.endActiveHlsBestEffort()
    resources.releasePlayer()
    lifecycle.reset()
    if (resetState) {
        preparer.clearSessionState()
        machine.apply(PlaybackPhaseEvent.Reset)
        mutableState.value = PlaybackUiState()
    }
}

internal fun PlaybackSessionController.resetForSessionChange() {
    clearResumePromptState()
    finishHandled = false
    chosenStartPositionMs = null
    generation += 1
    cancelAttemptCore()
    resources.clearPendingRecovery()
    buffering = false
    lifecycle.reset()
    preparer.clearSessionState()
    timeline.mode = null
    timeline.hlsBaseOffsetMs = 0L
    timeline.hlsSessionDurationMs = 0L
    timeline.knownDurationMs = 0L
    plan = null
    probe = null
    hasFallenBack = false
    localPlayback = false
    currentItemId = null
    currentTitle = ""
    started = false
    closed = false
    unauthorizedRouted = false
    extrasEpoch += 1
    cancelSubtitleJobs()
    extras.reset()
    progressSync.reset()
    machine.apply(PlaybackPhaseEvent.Reset)
    mutableState.value = PlaybackUiState()
}

internal fun PlaybackSessionController.requestCurrentProgressSave(
    scope: CoroutineScope,
    trigger: PlaybackProgressTrigger,
    positionOverrideMs: Long? = null,
    durationOverrideMs: Long? = null
) {
    val itemId = currentItemId ?: return
    val durationMs = durationOverrideMs ?: currentDurationMs()
    if (durationMs <= 0L) return
    val positionMs = positionOverrideMs ?: lifecycle.parked?.positionMs
        ?: timeline.absolutePositionMs()
    val operation = generation
    progressSync.save(
        scope = scope,
        itemId = itemId,
        positionMs = positionMs,
        durationMs = durationMs,
        trigger = trigger,
        isOperationCurrent = { operation == generation },
        account = observedAccount,
        local = localPlayback
    )
}
