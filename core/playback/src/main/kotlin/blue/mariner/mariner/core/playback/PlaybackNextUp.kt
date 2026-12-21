package blue.mariner.mariner.core.playback

/**
 * Next item metadata needed for an end-of-playback prompt.
 *
 * Map `GET /api/v1/items/{id}/next-up` `ItemResponse` fields:
 * - `id` -> [id]
 * - `title` -> [title]
 * - `album_id` -> [albumId]
 * - `missing_since` -> [missingSince] (server epoch seconds, nullable)
 *
 * The Apple client rejects next-up items with a missing id, a self id, a
 * non-null `missing_since`, or a non-null `album_id` (music tracks are not
 * episode next-up candidates).
 */
data class PlaybackNextUpItem(
    val id: String,
    val title: String? = null,
    val albumId: String? = null,
    val missingSince: Long? = null
) {
    val hasUsableId: Boolean
        get() = id.isNotBlank()

    val isPlayableCandidate: Boolean
        get() = hasUsableId && albumId == null && missingSince == null
}

/**
 * Result union for `GET /api/v1/items/{id}/next-up`.
 *
 * - 200 with an ItemResponse -> [Available]
 * - 204 No Content (end of show or item is not an episode) -> [None]
 * - request timeout or cancellation timeout -> [TimedOut]
 *
 * Other HTTP or decoding failures stay typed `MarinerError` values in
 * `core:api` and are treated by the app as no next-up, never as a fabricated
 * item.
 */
sealed interface PlaybackNextUpResult {
    data class Available(val item: PlaybackNextUpItem) : PlaybackNextUpResult
    data object None : PlaybackNextUpResult
    data object TimedOut : PlaybackNextUpResult
}

/** Why no next-up offer should be shown. */
enum class PlaybackNextUpSkipReason {
    NotNearEnd,
    NoNextUp,
    TimedOut,
    MissingItem,
    SelfReference,
    NotPlayable,
    Duplicate
}

/** Deterministic decision for one end-of-playback evaluation. */
sealed interface PlaybackNextUpDecision {
    data class Offer(val item: PlaybackNextUpItem) : PlaybackNextUpDecision
    data class Skip(val reason: PlaybackNextUpSkipReason) : PlaybackNextUpDecision
}

/**
 * Pure next-up offer rules. A suggestion is produced only when playback has
 * ended or is within [nearEndThresholdSeconds] of a known duration, the
 * next-up fetch returned a valid item, and that item is neither the current
 * item, missing, not playable, nor already offered for this item.
 */
object PlaybackNextUpRules {
    /** Default threshold keeps parity with Apple, which offers only at playback end. */
    const val DEFAULT_NEAR_END_THRESHOLD_SECONDS: Double = 0.0

    fun isNearEnd(
        positionSeconds: Double,
        durationSeconds: Double?,
        ended: Boolean,
        nearEndThresholdSeconds: Double = DEFAULT_NEAR_END_THRESHOLD_SECONDS
    ): Boolean {
        if (ended) return true
        if (!nearEndThresholdSeconds.isFinite() || nearEndThresholdSeconds < 0.0) {
            return false
        }
        if (!positionSeconds.isFinite() || positionSeconds < 0.0) return false
        if (durationSeconds == null ||
            !durationSeconds.isFinite() ||
            durationSeconds <= 0.0
        ) {
            return false
        }
        return positionSeconds >= durationSeconds - nearEndThresholdSeconds
    }

    fun decide(
        currentItemId: String,
        positionSeconds: Double,
        durationSeconds: Double?,
        ended: Boolean,
        nextUp: PlaybackNextUpResult?,
        nearEndThresholdSeconds: Double = DEFAULT_NEAR_END_THRESHOLD_SECONDS,
        previouslyOfferedItemId: String? = null
    ): PlaybackNextUpDecision {
        if (!isNearEnd(positionSeconds, durationSeconds, ended, nearEndThresholdSeconds)) {
            return PlaybackNextUpDecision.Skip(PlaybackNextUpSkipReason.NotNearEnd)
        }
        if (currentItemId.isBlank()) {
            return PlaybackNextUpDecision.Skip(PlaybackNextUpSkipReason.MissingItem)
        }
        val item = when (nextUp) {
            null -> return PlaybackNextUpDecision.Skip(PlaybackNextUpSkipReason.NoNextUp)
            PlaybackNextUpResult.None ->
                return PlaybackNextUpDecision.Skip(PlaybackNextUpSkipReason.NoNextUp)
            PlaybackNextUpResult.TimedOut ->
                return PlaybackNextUpDecision.Skip(PlaybackNextUpSkipReason.TimedOut)
            is PlaybackNextUpResult.Available -> nextUp.item
        }
        if (!item.hasUsableId) {
            return PlaybackNextUpDecision.Skip(PlaybackNextUpSkipReason.MissingItem)
        }
        if (item.id == currentItemId) {
            return PlaybackNextUpDecision.Skip(PlaybackNextUpSkipReason.SelfReference)
        }
        if (!item.isPlayableCandidate) {
            return PlaybackNextUpDecision.Skip(PlaybackNextUpSkipReason.NotPlayable)
        }
        if (previouslyOfferedItemId != null && previouslyOfferedItemId == item.id) {
            return PlaybackNextUpDecision.Skip(PlaybackNextUpSkipReason.Duplicate)
        }
        return PlaybackNextUpDecision.Offer(item)
    }
}

/**
 * Stateful convenience wrapper that remembers the current item and the last
 * offered next item so repeated end-of-playback ticks cannot offer the same
 * episode twice. Call [reset] when playback moves to another item.
 */
class PlaybackNextUpGate(
    private val nearEndThresholdSeconds: Double =
        PlaybackNextUpRules.DEFAULT_NEAR_END_THRESHOLD_SECONDS
) {
    var currentItemId: String? = null
        private set

    var offeredItemId: String? = null
        private set

    fun reset(itemId: String?) {
        currentItemId = itemId
        offeredItemId = null
    }

    fun evaluate(
        positionSeconds: Double,
        durationSeconds: Double?,
        ended: Boolean,
        nextUp: PlaybackNextUpResult?
    ): PlaybackNextUpDecision {
        val current = currentItemId
            ?: return PlaybackNextUpDecision.Skip(PlaybackNextUpSkipReason.MissingItem)
        val decision = PlaybackNextUpRules.decide(
            currentItemId = current,
            positionSeconds = positionSeconds,
            durationSeconds = durationSeconds,
            ended = ended,
            nextUp = nextUp,
            nearEndThresholdSeconds = nearEndThresholdSeconds,
            previouslyOfferedItemId = offeredItemId
        )
        if (decision is PlaybackNextUpDecision.Offer) {
            offeredItemId = decision.item.id
        }
        return decision
    }
}
