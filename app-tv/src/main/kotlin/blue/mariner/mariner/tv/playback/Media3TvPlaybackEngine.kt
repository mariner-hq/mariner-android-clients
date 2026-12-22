package blue.mariner.mariner.tv.playback

import android.content.Context
import android.view.View
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import blue.mariner.mariner.core.playback.PlaybackMedia3Boundary
import blue.mariner.mariner.core.playback.PlaybackMediaRequest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow

/** Production TV playback engine around Media3 ExoPlayer and a controller-free PlayerView. */
class Media3TvPlaybackEngine(private val context: Context) : TvPlaybackEngine {
    private val eventFlow = MutableSharedFlow<TvPlaybackEngineEvent>(extraBufferCapacity = 32)
    override val events: Flow<TvPlaybackEngineEvent> = eventFlow

    private var player: ExoPlayer? = null
    private var surface: PlayerView? = null

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_BUFFERING -> eventFlow.tryEmit(TvPlaybackEngineEvent.Buffering)
                Player.STATE_READY -> eventFlow.tryEmit(TvPlaybackEngineEvent.Ready)
                Player.STATE_ENDED -> eventFlow.tryEmit(TvPlaybackEngineEvent.Ended)
                else -> Unit
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                eventFlow.tryEmit(TvPlaybackEngineEvent.Playing)
            } else if (player?.playbackState == Player.STATE_READY) {
                eventFlow.tryEmit(TvPlaybackEngineEvent.Paused)
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            eventFlow.tryEmit(playbackFailureFrom(error))
        }
    }

    override fun prepare(
        request: PlaybackMediaRequest,
        startPositionMs: Long,
        playWhenReady: Boolean
    ) {
        player?.removeListener(listener)
        player?.release()
        val created = PlaybackMedia3Boundary.createPlayer(
            context = context,
            request = request,
            startPositionMs = startPositionMs,
            playWhenReady = playWhenReady
        )
        created.addListener(listener)
        player = created
        surface?.player = created
        emitCurrentState(created)
    }

    override fun play() {
        player?.play()
    }

    override fun pause() {
        player?.pause()
    }

    override fun seekTo(positionMs: Long) {
        player?.seekTo(positionMs.coerceAtLeast(0L))
    }

    override fun currentPositionMs(): Long = player?.currentPosition?.coerceAtLeast(0L) ?: 0L

    override fun durationMs(): Long {
        val duration = player?.duration ?: return 0L
        return if (duration == C.TIME_UNSET || duration <= 0L) 0L else duration
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    override fun seekableEndMs(): Long? {
        val current = player ?: return null
        val timeline = current.currentTimeline
        if (timeline.isEmpty) return null
        val window = timeline.getWindow(current.currentMediaItemIndex, Timeline.Window())
        if (!window.isSeekable) return null
        val durationUs = window.durationUs
        if (durationUs == C.TIME_UNSET || durationUs <= 0L) return null
        return durationUs / 1000L
    }

    override fun isPlaying(): Boolean = player?.isPlaying == true

    override fun createSurface(context: Context): View {
        val view = PlayerView(context).apply {
            useController = false
            player = this@Media3TvPlaybackEngine.player
        }
        surface = view
        return view
    }

    override fun detachSurface(surface: View) {
        if (surface is PlayerView) {
            surface.player = null
        }
        if (this.surface === surface) {
            this.surface = null
        }
    }

    override fun release() {
        player?.removeListener(listener)
        player?.release()
        player = null
        surface?.player = null
    }

    private fun emitCurrentState(created: ExoPlayer) {
        when (created.playbackState) {
            Player.STATE_BUFFERING -> eventFlow.tryEmit(TvPlaybackEngineEvent.Buffering)
            Player.STATE_READY -> eventFlow.tryEmit(TvPlaybackEngineEvent.Ready)
            Player.STATE_ENDED -> eventFlow.tryEmit(TvPlaybackEngineEvent.Ended)
            else -> Unit
        }
        if (created.isPlaying) {
            eventFlow.tryEmit(TvPlaybackEngineEvent.Playing)
        }
    }
}

private fun playbackFailureFrom(error: Throwable): TvPlaybackEngineEvent.Failed {
    var current: Throwable? = error
    var depth = 0
    while (current != null && depth < MAX_CAUSE_DEPTH) {
        if (current is HttpDataSource.InvalidResponseCodeException) {
            return TvPlaybackEngineEvent.Failed(
                unauthorized = current.responseCode == HTTP_UNAUTHORIZED,
                statusCode = current.responseCode,
                code = null
            )
        }
        current = current.cause
        depth += 1
    }
    val code = (error as? PlaybackException)?.errorCodeName
    return TvPlaybackEngineEvent.Failed(unauthorized = false, statusCode = null, code = code)
}

private const val HTTP_UNAUTHORIZED = 401
private const val MAX_CAUSE_DEPTH = 12
