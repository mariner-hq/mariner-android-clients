package blue.mariner.mariner.tv.playback

import android.content.Context
import android.view.View
import blue.mariner.mariner.core.playback.NativeSettingsProvider
import blue.mariner.mariner.core.playback.PlaybackEngineEvent as TvPlaybackEngineEvent
import blue.mariner.mariner.core.playback.PlaybackMediaRequest
import kotlinx.coroutines.flow.Flow

/** App-facing Media3 playback engine seam testable with fakes. */
interface TvPlaybackEngine : NativeSettingsProvider {
    val events: Flow<TvPlaybackEngineEvent>

    fun prepare(request: PlaybackMediaRequest, startPositionMs: Long, playWhenReady: Boolean)

    fun play()

    fun pause()

    fun seekTo(positionMs: Long)

    fun currentPositionMs(): Long

    fun durationMs(): Long

    fun seekableEndMs(): Long? = null

    fun isPlaying(): Boolean

    fun playbackSpeed(): Float

    fun createSurface(context: Context): View

    fun detachSurface(surface: View)

    fun release()
}

internal fun TvPlaybackEngine.isBeyondSeekWindow(engineTargetMs: Long): Boolean {
    val seekableEnd = seekableEndMs() ?: durationMs().takeIf { it > 0L }
    return seekableEnd != null && engineTargetMs > seekableEnd
}
