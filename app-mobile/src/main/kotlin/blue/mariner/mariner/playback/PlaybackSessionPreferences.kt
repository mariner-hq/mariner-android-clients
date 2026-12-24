package blue.mariner.mariner.playback

import blue.mariner.mariner.core.playback.PlaybackOnFinishBehaviour
import blue.mariner.mariner.core.playback.PlaybackPhase
import blue.mariner.mariner.core.playback.PlaybackPreferences
import blue.mariner.mariner.core.playback.PlaybackResumeBehaviour

internal data class PendingResumePrompt(
    val itemId: String,
    private val resolved: ResolvedPlayback,
    val operation: Long
) {
    val ui =
        PlaybackResumePromptUi(requireNotNull(resolved.promptPositionMs), resolved.knownDurationMs)

    fun resolve(useResume: Boolean): ResolvedPlayback = resolved.copy(
        resumeMs = if (useResume) ui.positionMs else 0L,
        promptPositionMs = null
    )
}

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
    if (normalized.resumeBehaviour != previous.resumeBehaviour) applyResumePreference()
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
    if (pendingPrompt != null) return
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

internal fun PlaybackSessionController.applyResumePreference() {
    if (pendingPrompt == null || lifecycle.backgrounded) return
    when (preferences.resumeBehaviour) {
        PlaybackResumeBehaviour.Resume -> chooseResumePrompt(useResume = true)
        PlaybackResumeBehaviour.Restart -> chooseResumePrompt(useResume = false)
        PlaybackResumeBehaviour.Ask -> Unit
    }
}

internal fun PlaybackSessionController.chooseResumePrompt(useResume: Boolean) {
    val pending = pendingPrompt ?: return
    pendingPrompt = null
    if (closed || currentItemId != pending.itemId || pending.operation != generation) return
    val updated = pending.resolve(useResume)
    chosenStartPositionMs = updated.resumeMs
    loadJob = attemptLauncher.launch(pending.operation) {
        applyResolved(pending.itemId, updated, pending.operation)
    }
}

/** Clears the pending prompt and returns the session to a loadable idle state. */
internal fun PlaybackSessionController.resetPromptSession() {
    if (pendingPrompt == null) return
    pendingPrompt = null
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
