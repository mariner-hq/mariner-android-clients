package blue.mariner.mariner.core.playback

import kotlin.math.abs

/** Why a playback progress update was attempted. */
enum class PlaybackProgressTrigger {
    /** Periodic player tick; throttled by [PlaybackProgressPolicy]. */
    Periodic,

    /** Explicit user seek; saves immediately above the server ignore floor. */
    Seek,

    /** Pause, stop, end or close; persists the final position. */
    Final
}

/** Why a progress update should not be sent. */
enum class PlaybackProgressSkipReason {
    InvalidDuration,
    InvalidPosition,
    BelowIgnoreFloor,
    BelowMinimumInterval,
    DuplicateFinal
}

/** Deterministic outcome of evaluating one progress update. */
sealed interface PlaybackProgressDecision {
    data class Save(
        val positionSeconds: Double,
        val durationSeconds: Double,
        val trigger: PlaybackProgressTrigger,
        val completesPlayback: Boolean
    ) : PlaybackProgressDecision

    data class Skip(val reason: PlaybackProgressSkipReason) : PlaybackProgressDecision
}

/**
 * Pure progress-save policy for `PUT /api/v1/items/{id}/playback-state`.
 *
 * Mirrors the Apple `PlaybackProgressRecorder` strategy and the server's
 * endpoint semantics:
 *
 * - Periodic ticks are throttled by [minimumPositionDeltaSeconds] (5 seconds,
 *   matching the Apple recorder) using an absolute position difference so
 *   backward seeks also trigger. The first eligible save always passes.
 * - Crossing the server's 95 percent completion threshold bypasses the throttle
 *   so completion is persisted promptly; the server flips the row to completed
 *   at or above [completionThresholdFraction].
 * - Explicit seeks save immediately; final updates always save even when the
 *   delta is small, while a duplicate final at the same position is skipped
 *   after a successful final write.
 * - Positions below the server's 5 percent ignore floor are skipped because the
 *   server creates or changes no row below [ignoreFloorFraction]. Positions are
 *   clamped to the duration, matching the server clamp.
 * - Non-finite or non-positive durations and non-finite or negative positions
 *   are rejected before any request is sent.
 * - Call [onSaveSucceeded] only after the request succeeds and [onSaveFailed]
 *   when it fails; a failed save does not advance the throttle or final state,
 *   so the same update can be retried.
 * - Call [reset] when playback moves to another item.
 */
class PlaybackProgressPolicy(
    private val minimumPositionDeltaSeconds: Double = DEFAULT_MINIMUM_POSITION_DELTA_SECONDS,
    private val completionThresholdFraction: Double = DEFAULT_COMPLETION_THRESHOLD_FRACTION,
    private val ignoreFloorFraction: Double = DEFAULT_IGNORE_FLOOR_FRACTION
) {
    init {
        require(minimumPositionDeltaSeconds.isFinite() && minimumPositionDeltaSeconds > 0.0) {
            "minimum position delta must be positive and finite"
        }
        require(ignoreFloorFraction.isFinite() && ignoreFloorFraction >= 0.0) {
            "ignore floor must be finite and non-negative"
        }
        require(completionThresholdFraction.isFinite() && completionThresholdFraction <= 1.0) {
            "completion threshold must be finite and at most 1"
        }
        require(completionThresholdFraction > ignoreFloorFraction) {
            "completion threshold must be above the ignore floor"
        }
    }

    private var savedPositionSeconds: Double? = null
    private var savedCompleted: Boolean = false
    private var savedFinal: Boolean = false

    /** Last successfully saved position for the current item, if any. */
    val lastSavedPositionSeconds: Double?
        get() = savedPositionSeconds

    /** Whether the last successful save was a final update. */
    val lastSaveWasFinal: Boolean
        get() = savedFinal

    /** Evaluates an attempted progress update without changing saved state. */
    fun decide(
        positionSeconds: Double,
        durationSeconds: Double,
        trigger: PlaybackProgressTrigger = PlaybackProgressTrigger.Periodic
    ): PlaybackProgressDecision {
        if (!durationSeconds.isFinite() || durationSeconds <= 0.0) {
            return PlaybackProgressDecision.Skip(PlaybackProgressSkipReason.InvalidDuration)
        }
        if (!positionSeconds.isFinite() || positionSeconds < 0.0) {
            return PlaybackProgressDecision.Skip(PlaybackProgressSkipReason.InvalidPosition)
        }

        val clampedPosition = positionSeconds.coerceAtMost(durationSeconds)
        if (clampedPosition < durationSeconds * ignoreFloorFraction) {
            return PlaybackProgressDecision.Skip(PlaybackProgressSkipReason.BelowIgnoreFloor)
        }
        val completesPlayback = clampedPosition >= durationSeconds * completionThresholdFraction

        when (trigger) {
            PlaybackProgressTrigger.Periodic -> {
                val lastSaved = savedPositionSeconds
                val crossingCompletion = completesPlayback && !savedCompleted
                val movedEnough = lastSaved == null ||
                    abs(clampedPosition - lastSaved) >= minimumPositionDeltaSeconds
                if (!crossingCompletion && !movedEnough) {
                    return PlaybackProgressDecision.Skip(
                        PlaybackProgressSkipReason.BelowMinimumInterval
                    )
                }
            }
            PlaybackProgressTrigger.Seek -> Unit
            PlaybackProgressTrigger.Final -> {
                if (savedFinal && savedPositionSeconds == clampedPosition) {
                    return PlaybackProgressDecision.Skip(PlaybackProgressSkipReason.DuplicateFinal)
                }
            }
        }

        return PlaybackProgressDecision.Save(
            positionSeconds = clampedPosition,
            durationSeconds = durationSeconds,
            trigger = trigger,
            completesPlayback = completesPlayback
        )
    }

    /** Advances throttle and completion state after a successful save. */
    fun onSaveSucceeded(decision: PlaybackProgressDecision.Save) {
        savedPositionSeconds = decision.positionSeconds
        savedCompleted = decision.completesPlayback
        savedFinal = decision.trigger == PlaybackProgressTrigger.Final
    }

    /** Leaves saved state unchanged after a failed save so the update can retry. */
    fun onSaveFailed() = Unit

    /** Starts fresh throttle state for the next item. */
    fun reset() {
        savedPositionSeconds = null
        savedCompleted = false
        savedFinal = false
    }

    companion object {
        const val DEFAULT_MINIMUM_POSITION_DELTA_SECONDS: Double = 5.0
        const val DEFAULT_COMPLETION_THRESHOLD_FRACTION: Double = 0.95
        const val DEFAULT_IGNORE_FLOOR_FRACTION: Double = 0.05
    }
}
