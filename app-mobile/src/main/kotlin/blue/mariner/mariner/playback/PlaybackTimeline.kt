package blue.mariner.mariner.playback

import blue.mariner.mariner.core.playback.PlaybackMode

/** Tracks absolute media position using the active mode and HLS session anchor. */
internal class PlaybackTimeline(
    private val engine: PlaybackEngine,
    private val resources: PlaybackSessionResources
) {
    var mode: PlaybackMode? = null
    var hlsBaseOffsetMs: Long = 0L
    var hlsSessionDurationMs: Long = 0L
    var knownDurationMs: Long = 0L

    fun playerPositionMs(): Long = if (resources.isPlayerActive()) {
        engine.currentPositionMs().coerceAtLeast(0L)
    } else {
        0L
    }

    fun contentOffsetSeconds(): Double =
        if (mode == PlaybackMode.Hls) hlsBaseOffsetMs / 1000.0 else 0.0

    fun absolutePositionMs(): Long {
        val raw = playerPositionMs()
        return if (mode == PlaybackMode.Hls) hlsBaseOffsetMs + raw else raw
    }

    /** Player position plus content offset for subtitle cue timing at [absolutePositionMs]. */
    fun subtitleTimelineSeconds(absolutePositionMs: Long): Pair<Double, Double> =
        if (resources.isPlayerActive()) {
            playerPositionMs() / 1000.0 to contentOffsetSeconds()
        } else {
            // Parked and pre-prepare states have no live player and no active HLS
            // window base; [absolutePositionMs] is already absolute content time.
            absolutePositionMs / 1000.0 to 0.0
        }

    fun isBeyondSeekWindow(engineTargetMs: Long): Boolean {
        val seekableEnd = engine.seekableEndMs() ?: engine.durationMs().takeIf { it > 0L }
        return seekableEnd != null && engineTargetMs > seekableEnd
    }

    fun durationMs(): Long {
        if (mode == PlaybackMode.Hls) {
            // HLS engine duration can be a growing live/playlist window, never content duration.
            return when {
                hlsSessionDurationMs > 0L -> hlsSessionDurationMs
                knownDurationMs > 0L -> knownDurationMs
                else -> 0L
            }
        }
        val engineDuration = if (resources.isPlayerActive()) engine.durationMs() else 0L
        return if (engineDuration > 0L) engineDuration else knownDurationMs
    }
}
