package blue.mariner.mariner.core.playback

/** Result of applying resume preferences to a saved playback position. */
data class PlaybackResumeDecision(
    val startPositionSeconds: Double,
    val promptPositionSeconds: Double?
)

/**
 * Pure resume-decision rules shared by online and local playback. A saved
 * position is offered or prompted only above the 30 second floor and outside
 * the final 30 seconds of a known duration. Restart always starts at zero,
 * resume starts from the saved position, and ask pauses for a prompt without
 * changing the saved progress.
 */
object PlaybackResumePlanner {
    const val MIN_RESUME_SECONDS: Double = 30.0
    const val END_GUARD_SECONDS: Double = 30.0

    fun savedPositionSeconds(
        positionSeconds: Double,
        completed: Boolean,
        knownDurationSeconds: Double?
    ): Double {
        val duration = knownDurationSeconds
            ?.takeIf { it.isFinite() && it > 0.0 }
            ?: return 0.0
        return PlaybackPlanner.resumePosition(positionSeconds, completed, duration)
    }

    fun decide(
        savedPositionSeconds: Double,
        completed: Boolean,
        knownDurationSeconds: Double,
        preferences: PlaybackPreferences
    ): PlaybackResumeDecision {
        val duration = knownDurationSeconds.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
        val saved = if (duration > 0.0) {
            PlaybackPlanner.resumePosition(savedPositionSeconds, completed, duration)
        } else if (completed || !savedPositionSeconds.isFinite() || savedPositionSeconds <= 0.0) {
            0.0
        } else {
            savedPositionSeconds
        }
        val start = when (preferences.resumeBehaviour) {
            PlaybackResumeBehaviour.Restart -> 0.0
            else -> saved
        }
        val shouldAsk = preferences.resumeBehaviour == PlaybackResumeBehaviour.Ask &&
            saved > MIN_RESUME_SECONDS &&
            (duration <= 0.0 || saved < duration - END_GUARD_SECONDS)
        return PlaybackResumeDecision(
            startPositionSeconds = start,
            promptPositionSeconds = if (shouldAsk) saved else null
        )
    }
}
