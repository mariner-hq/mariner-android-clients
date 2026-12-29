package blue.mariner.mariner.playback

import blue.mariner.mariner.core.playback.PlaybackOnFinishBehaviour
import blue.mariner.mariner.core.playback.PlaybackPhase
import blue.mariner.mariner.core.playback.PlaybackPreferences
import blue.mariner.mariner.core.playback.PlaybackResumeBehaviour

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
    if (!ended || finishHandled || closed || machine.authExpired || lifecycle.backgrounded) {
        return
    }
    if (machine.phase != PlaybackPhase.Ended) return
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
    if (lifecycle.backgrounded) return
    when (preferences.resumeBehaviour) {
        PlaybackResumeBehaviour.Resume -> chooseResumePrompt(useResume = true)
        PlaybackResumeBehaviour.Restart -> chooseResumePrompt(useResume = false)
        PlaybackResumeBehaviour.Ask -> Unit
    }
}
