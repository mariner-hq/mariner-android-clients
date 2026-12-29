package blue.mariner.mariner.playback

import android.content.Context
import androidx.media3.exoplayer.ExoPlayer
import blue.mariner.mariner.core.playback.Media3PlayerEngine
import blue.mariner.mariner.core.playback.PlaybackMediaRequest

/** Mobile adds local file playback, volume preferences and typed server error codes. */
class Media3PlaybackEngine(context: Context) :
    Media3PlayerEngine(context, initialVolume = 1f, failureFrom = ::playbackFailureFrom),
    PlaybackEngine {
    override fun createPlayer(
        request: PlaybackMediaRequest,
        startPositionMs: Long,
        playWhenReady: Boolean
    ): ExoPlayer = if (PlaybackLocalMedia.isLocalFileRequest(request)) {
        PlaybackLocalMedia.createPlayer(context, request, startPositionMs, playWhenReady)
    } else {
        super.createPlayer(request, startPositionMs, playWhenReady)
    }

    override fun setVolume(volume: Float) {
        applyVolume(if (volume.isFinite()) volume.coerceIn(0f, 1f) else 1f)
    }

    override fun seekableEndMs(): Long? = seekableWindowEndMs()
}
