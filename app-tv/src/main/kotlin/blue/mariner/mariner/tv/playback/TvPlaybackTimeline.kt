package blue.mariner.mariner.tv.playback

import blue.mariner.mariner.core.api.HlsSessionResponse
import blue.mariner.mariner.core.playback.PlaybackMode

/** Content time survives reader replacement; player positions are relative to the HLS window. */
internal class TvPlaybackTimeline(private val engine: TvPlaybackEngine) {
    private var offsetMs = 0L
    var knownDurationMs = 0L

    fun anchor(session: HlsSessionResponse) {
        offsetMs = (session.startSeconds * 1000.0).toLong()
        val duration = (session.durationSeconds * 1000.0).toLong()
        if (duration > 0L) knownDurationMs = duration
    }

    fun position(mode: PlaybackMode?): Long {
        val raw = engine.currentPositionMs().coerceAtLeast(0L)
        return if (mode == PlaybackMode.Hls) offsetMs + raw else raw
    }

    fun duration(mode: PlaybackMode?, active: Boolean): Long {
        if (mode == PlaybackMode.Direct && active) {
            engine.durationMs().takeIf { it > 0L }?.let { return it }
        }
        return knownDurationMs
    }

    data class Seek(val absoluteMs: Long, val engineMs: Long?)

    fun seek(mode: PlaybackMode, positionMs: Long): Seek {
        val duration = duration(mode, active = true)
        val target = positionMs.coerceIn(0L, duration.takeIf { it > 0 } ?: Long.MAX_VALUE)
        if (mode == PlaybackMode.Direct) return Seek(target, target)
        val relative = target - offsetMs
        return Seek(target, relative.takeIf { it >= 0L && !engine.isBeyondSeekWindow(it) })
    }
}
