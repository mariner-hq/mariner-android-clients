package blue.mariner.mariner.playback

import blue.mariner.mariner.core.playback.PlaybackOnFinishBehaviour
import blue.mariner.mariner.core.playback.PlaybackPhase
import blue.mariner.mariner.core.playback.PlaybackPreferences
import blue.mariner.mariner.core.playback.PlaybackResumeBehaviour

internal data class PendingResumePrompt(
    val itemId: String,
    val resolved: ResolvedPlayback,
    val operation: Long
)

/** Applies effective preference changes to an active playback session. */
internal fun PlaybackSessionController.onPreferencesChanged(next: PlaybackPreferences) {
    val normalized = next.normalized()
    val previous = preferences
    if (normalized == previous) return
    preferences = normalized
    if (closed) return
    extras.updateNextUpPreferences(normalized)
    if (normalized.defaultVolume != previous.defaultVolume && timeline.mode != null) {
        playbackEngine.setVolume(normalized.volumeFraction)
    }
    val subtitlesChanged = previous.subtitleDefaultMode != normalized.subtitleDefaultMode ||
        previous.preferredSubtitleLanguage != normalized.preferredSubtitleLanguage ||
        previous.preferForced != normalized.preferForced
    if (subtitlesChanged) reapplySubtitlePreferences()
    if (!lifecycle.backgrounded &&
        (resumePrompt != null || pendingPrompt != null) &&
        normalized.resumeBehaviour != previous.resumeBehaviour
    ) {
        when (normalized.resumeBehaviour) {
            PlaybackResumeBehaviour.Resume -> chooseResumePrompt(useResume = true)
            PlaybackResumeBehaviour.Restart -> chooseResumePrompt(useResume = false)
            PlaybackResumeBehaviour.Ask -> Unit
        }
    }
    publishState()
}

/** Re-runs automatic subtitle selection without overriding manual Off or track choices. */
internal fun PlaybackSessionController.reapplySubtitlePreferences() {
    if (closed || localPlayback) return
    val itemId = currentItemId ?: return
    if (!extras.isSubtitleAutoChoice(itemId)) return
    val phase = machine.phase
    if (phase == PlaybackPhase.Idle ||
        phase == PlaybackPhase.Ended ||
        phase is PlaybackPhase.Failed
    ) {
        return
    }
    val mode = timeline.mode ?: plan?.mode
    val fence = subtitleSelectionFence(itemId)
    val renderPlan = extras.subtitleRenderPlan(itemId, mode, fence)
    activateSubtitlePlan(itemId, renderPlan, fence)
    val parked = lifecycle.parked != null
    if (renderPlan is PlaybackSubtitleRenderPlan.BurnIn) {
        if (!parked && phase == PlaybackPhase.Ready) {
            pendingBurnInTrackId = null
            if (renderPlan.trackId != appliedBurnInTrackId) {
                restartForSubtitleChange(itemId)
                return
            }
        } else {
            pendingBurnInTrackId = renderPlan.trackId
        }
    } else {
        pendingBurnInTrackId = null
    }
    publishState()
}

internal fun PlaybackSessionController.emitAutoPlayNext(next: PlaybackNextUpUi) {
    if (closed) return
    finishHandled = true
    eventsBuffer.tryEmit(PlaybackEvent.PlayNext(next.itemId, next.title.orEmpty()))
}

internal fun PlaybackSessionController.evaluateFinishAction(
    itemId: String,
    ended: Boolean,
    snapshot: PlaybackExtrasUi
) {
    if (!ended || finishHandled || closed || unauthorizedRouted || lifecycle.backgrounded) {
        return
    }
    if (machine.phase != PlaybackPhase.Ended) return
    if (resumePrompt != null || pendingPrompt != null) return
    if (snapshot.nextUp != null) {
        finishHandled = true
        return
    }
    if (!extras.isNextUpSettled()) return
    finishHandled = true
    when (preferences.onFinish) {
        PlaybackOnFinishBehaviour.Stay -> Unit
        PlaybackOnFinishBehaviour.Home ->
            eventsBuffer.tryEmit(PlaybackEvent.GoHome)
        PlaybackOnFinishBehaviour.Details -> if (itemId.isNotBlank()) {
            eventsBuffer.tryEmit(PlaybackEvent.OpenDetails(itemId))
        }
    }
}

internal fun PlaybackSessionController.clearResumePromptState() {
    resumePrompt = null
    pendingPrompt = null
}

internal fun PlaybackSessionController.chooseResumePrompt(useResume: Boolean) {
    val pending = pendingPrompt ?: return
    val prompt = resumePrompt
    if (closed || currentItemId != pending.itemId || pending.operation != generation) {
        clearResumePromptState()
        return
    }
    val chosen = if (useResume) {
        prompt?.positionMs ?: pending.resolved.resumeMs
    } else {
        0L
    }
    clearResumePromptState()
    chosenStartPositionMs = chosen
    val updated = pending.resolved.copy(resumeMs = chosen, promptPositionMs = null)
    loadJob = attemptLauncher.launch(pending.operation) {
        applyResolved(pending.itemId, updated, pending.operation)
    }
}

/** Clears the pending prompt and returns the session to a loadable idle state. */
internal fun PlaybackSessionController.resetPromptSession() {
    if (pendingPrompt == null && resumePrompt == null) return
    clearResumePromptState()
    generation += 1
    loadJob?.cancel()
    loadJob = null
    machine.apply(blue.mariner.mariner.core.playback.PlaybackPhaseEvent.Reset)
    started = false
    currentItemId = null
    currentTitle = ""
    chosenStartPositionMs = null
    extrasEpoch += 1
    extras.reset()
    lifecycle.clearSource()
    mutableState.value = PlaybackUiState()
}
