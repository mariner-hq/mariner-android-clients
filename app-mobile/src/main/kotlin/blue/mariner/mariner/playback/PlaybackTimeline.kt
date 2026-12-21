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

    fun absolutePositionMs(): Long {
        val raw = if (resources.isPlayerActive()) {
            engine.currentPositionMs().coerceAtLeast(0L)
        } else {
            0L
        }
        return if (mode == PlaybackMode.Hls) hlsBaseOffsetMs + raw else raw
    }

    fun durationMs(): Long {
        val engineDuration = if (resources.isPlayerActive()) engine.durationMs() else 0L
        if (mode == PlaybackMode.Hls) {
            return when {
                hlsSessionDurationMs > 0L -> hlsSessionDurationMs
                engineDuration > 0L -> hlsBaseOffsetMs + engineDuration
                else -> knownDurationMs
            }
        }
        return if (engineDuration > 0L) engineDuration else knownDurationMs
    }
}
