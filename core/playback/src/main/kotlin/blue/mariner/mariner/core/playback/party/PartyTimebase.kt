package blue.mariner.mariner.core.playback.party

import kotlin.math.abs

/**
 * Pure mapping between local player time and server content time for party
 * HLS windows. Mirrors Apple `PlaybackTimebase` with explicit non-finite and
 * overflow guards.
 *
 * [windowStart] is the shared session's `session_start_seconds`: player time 0
 * maps to that content position. [contentDuration] is the known item duration
 * or 0 when unknown.
 */
data class PartyTimebase(val windowStart: Double = 0.0, val contentDuration: Double = 0.0) {
    fun contentTime(playerSeconds: Double): Double {
        if (!playerSeconds.isFinite() || !windowStart.isFinite()) return 0.0
        val raw = windowStart + playerSeconds
        if (!raw.isFinite()) return 0.0
        if (!contentDuration.isFinite() || contentDuration <= 0.0) {
            return maxOf(0.0, raw)
        }
        return raw.coerceIn(0.0, contentDuration)
    }

    fun playerTime(contentSeconds: Double): Double {
        if (!contentSeconds.isFinite() || !windowStart.isFinite()) return 0.0
        val value = contentSeconds - windowStart
        return if (value.isFinite()) maxOf(0.0, value) else 0.0
    }

    fun needsResync(
        playerSeconds: Double,
        authoritativeSeconds: Double,
        tolerance: Double = PartyPlaybackSyncRules.DEFAULT_DRIFT_TOLERANCE_SECONDS
    ): Boolean {
        if (!playerSeconds.isFinite() ||
            playerSeconds < 0.0 ||
            !authoritativeSeconds.isFinite() ||
            !windowStart.isFinite()
        ) {
            return false
        }
        if (!tolerance.isFinite() || tolerance < 0.0) return false
        val local = windowStart + playerSeconds
        if (!local.isFinite()) return false
        return abs(local - authoritativeSeconds) > tolerance
    }
}

/**
 * Pure party playback sync guards and compensation rules.
 *
 * The server party timeline advances at 1x real time while playing; the
 * protocol has no playback-rate control. Party playback therefore pins the
 * player rate to 1.0 and compensates drift beyond the 2.5 second tolerance with
 * a seek, never with speed changes. Positions and clocks are guarded against
 * non-finite, negative, backwards and overflowing values.
 */
object PartyPlaybackSyncRules {
    const val DEFAULT_DRIFT_TOLERANCE_SECONDS: Double = 2.5
    const val PARTY_PLAYBACK_RATE: Double = 1.0
    private const val RATE_EPSILON: Double = 1e-9

    /** Signed drift (local content minus authoritative content), or null if invalid. */
    fun driftSeconds(localContentSeconds: Double, authoritativeSeconds: Double): Double? {
        if (!localContentSeconds.isFinite() || !authoritativeSeconds.isFinite()) return null
        val drift = localContentSeconds - authoritativeSeconds
        return if (drift.isFinite()) drift else null
    }

    fun exceedsTolerance(
        driftSeconds: Double?,
        toleranceSeconds: Double = DEFAULT_DRIFT_TOLERANCE_SECONDS
    ): Boolean {
        if (driftSeconds == null || !driftSeconds.isFinite()) return false
        if (!toleranceSeconds.isFinite() || toleranceSeconds < 0.0) return false
        return abs(driftSeconds) > toleranceSeconds
    }

    /** True only for the exact 1x rate within floating-point epsilon. */
    fun isAcceptablePlaybackRate(rate: Double): Boolean =
        rate.isFinite() && abs(rate - PARTY_PLAYBACK_RATE) <= RATE_EPSILON

    /** Party playback is always forced to normal 1x speed. */
    @Suppress("UNUSED_PARAMETER")
    fun enforcedPlaybackRate(requestedRate: Double): Double = PARTY_PLAYBACK_RATE

    /**
     * Projects an authoritative snapshot forward at 1x while playing. Paused,
     * non-finite, negative or backwards elapsed times leave the snapshot
     * unchanged. Non-finite positions collapse to 0; a known positive duration
     * clamps the result and overflow falls back to the unprojected position.
     */
    fun projectedPosition(
        positionSeconds: Double,
        playing: Boolean,
        elapsedSeconds: Double,
        durationSeconds: Double = 0.0
    ): Double {
        if (!positionSeconds.isFinite() || positionSeconds < 0.0) return 0.0
        val base = positionSeconds
        val projected = if (playing && elapsedSeconds.isFinite() && elapsedSeconds > 0.0) {
            val next = base + elapsedSeconds
            if (next.isFinite()) next else base
        } else {
            base
        }
        return if (durationSeconds.isFinite() && durationSeconds > 0.0) {
            projected.coerceIn(0.0, durationSeconds)
        } else {
            projected
        }
    }
}
