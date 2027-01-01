package blue.mariner.mariner.playback

import android.content.Context
import android.view.View
import blue.mariner.mariner.core.playback.NativeSettingsProvider
import blue.mariner.mariner.core.playback.PlaybackEngineEvent
import blue.mariner.mariner.core.playback.PlaybackMediaRequest
import kotlinx.coroutines.flow.Flow

/**
 * App-facing playback engine seam around ExoPlayer and the player surface.
 * The ViewModel owns this engine across configuration changes and drives all
 * session, progress and auth decisions through it.
 */
interface PlaybackEngine : NativeSettingsProvider {
    val events: Flow<PlaybackEngineEvent>

    fun prepare(request: PlaybackMediaRequest, startPositionMs: Long, playWhenReady: Boolean)

    fun play()

    fun pause()

    /** Sets the player volume in the 0..1 range; implementations clamp safely. */
    fun setVolume(volume: Float) {}

    fun seekTo(positionMs: Long)

    fun currentPositionMs(): Long

    fun durationMs(): Long

    /** Seekable window end relative to the current engine media timeline, when known. */
    fun seekableEndMs(): Long? = null

    fun isPlaying(): Boolean

    fun createSurface(context: Context): View

    fun detachSurface(surface: View)

    fun release()
}
