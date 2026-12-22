package blue.mariner.mariner.tv.playback

import android.content.Context
import android.view.View
import blue.mariner.mariner.core.playback.PlaybackMediaRequest
import kotlinx.coroutines.flow.Flow

/** Events reported by the TV playback engine for the current media source. */
sealed interface TvPlaybackEngineEvent {
    data object Ready : TvPlaybackEngineEvent

    data object Buffering : TvPlaybackEngineEvent

    data object Playing : TvPlaybackEngineEvent

    data object Paused : TvPlaybackEngineEvent

    data object Ended : TvPlaybackEngineEvent

    data class Failed(
        val unauthorized: Boolean = false,
        val statusCode: Int? = null,
        val code: String? = null
    ) : TvPlaybackEngineEvent
}

/** App-facing Media3 playback engine seam testable with fakes. */
interface TvPlaybackEngine {
    val events: Flow<TvPlaybackEngineEvent>

    fun prepare(request: PlaybackMediaRequest, startPositionMs: Long, playWhenReady: Boolean)

    fun play()

    fun pause()

    fun seekTo(positionMs: Long)

    fun currentPositionMs(): Long

    fun durationMs(): Long

    fun seekableEndMs(): Long? = null

    fun isPlaying(): Boolean

    fun createSurface(context: Context): View

    fun detachSurface(surface: View)

    fun release()
}
