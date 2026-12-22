package blue.mariner.mariner.core.playback.party

import kotlin.math.abs

/**
 * Optimistic seek hold for party scrubbing, matching Apple `PartySeekHold`.
 *
 * A far seek re-mints the shared session server-side, so the scrubber stays
 * pinned at the target until the stream lands (within the land band) or the
 * bounded hold expires, then live tracking resumes.
 */
data class PartySeekHold(val targetSeconds: Double, val deadline: Double) {
    init {
        require(targetSeconds.isFinite()) { "targetSeconds must be finite" }
        require(deadline.isFinite()) { "deadline must be finite" }
    }

    fun isExpired(nowSeconds: Double): Boolean = !nowSeconds.isFinite() || nowSeconds >= deadline

    fun hasLanded(authoritativeSeconds: Double, band: Double = LAND_BAND_SECONDS): Boolean {
        if (!authoritativeSeconds.isFinite() || !band.isFinite() || band < 0.0) {
            return false
        }
        return abs(authoritativeSeconds - targetSeconds) <= band
    }

    /**
     * Returns the held target while the local player has not landed within the
     * band and the hold has not expired; null means resume live tracking.
     */
    fun displayPosition(
        playerPosition: Double,
        nowSeconds: Double,
        band: Double = LAND_BAND_SECONDS
    ): Double? {
        if (isExpired(nowSeconds)) return null
        if (playerPosition.isFinite() &&
            band.isFinite() &&
            band >= 0.0 &&
            abs(playerPosition - targetSeconds) <= band
        ) {
            return null
        }
        return targetSeconds
    }

    companion object {
        const val DEFAULT_HOLD_SECONDS: Double = 10.0
        const val LAND_BAND_SECONDS: Double = 1.0
        const val END_RUNWAY_SECONDS: Double = 1.0

        fun started(
            targetSeconds: Double,
            nowSeconds: Double,
            holdSeconds: Double = DEFAULT_HOLD_SECONDS
        ): PartySeekHold {
            val safeNow = if (nowSeconds.isFinite()) nowSeconds else 0.0
            val safeHold = if (holdSeconds.isFinite() && holdSeconds >= 0.0) {
                holdSeconds
            } else {
                DEFAULT_HOLD_SECONDS
            }
            return PartySeekHold(
                targetSeconds = if (targetSeconds.isFinite()) targetSeconds else 0.0,
                deadline = safeNow + safeHold
            )
        }

        /**
         * Clamps a party seek to the content range and leaves the server's
         * one-second end runway so a re-mint still has segments to encode.
         */
        fun clampedTarget(seconds: Double, durationSeconds: Double): Double {
            val nonnegative = if (seconds.isFinite()) maxOf(0.0, seconds) else 0.0
            if (!durationSeconds.isFinite() || durationSeconds <= 0.0) return nonnegative
            return minOf(nonnegative, maxOf(0.0, durationSeconds - END_RUNWAY_SECONDS))
        }
    }
}
