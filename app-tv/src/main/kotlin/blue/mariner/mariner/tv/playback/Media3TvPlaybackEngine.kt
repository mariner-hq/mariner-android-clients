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
import blue.mariner.mariner.core.playback.PlaybackEngineEvent as TvPlaybackEngineEvent
import blue.mariner.mariner.core.playback.PlaybackEngineEvents
import blue.mariner.mariner.core.playback.PlaybackMedia3Boundary
import blue.mariner.mariner.core.playback.PlaybackMediaRequest
import kotlinx.coroutines.flow.Flow

/** Production TV playback engine around Media3 ExoPlayer and a controller-free PlayerView. */
class Media3TvPlaybackEngine(private val context: Context) : TvPlaybackEngine {
    private val notifications = PlaybackEngineEvents()
    override val events: Flow<TvPlaybackEngineEvent> = notifications.events

    private var player: ExoPlayer? = null
    private var surface: PlayerView? = null

    private var listener: Listener? = null

    private inner class Listener(private val source: ExoPlayer) : Player.Listener {
        private fun send(event: TvPlaybackEngineEvent) {
            if (source === player) notifications.send(event)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_BUFFERING -> send(TvPlaybackEngineEvent.Buffering)
                Player.STATE_READY -> send(TvPlaybackEngineEvent.Ready)
                Player.STATE_ENDED -> send(TvPlaybackEngineEvent.Ended)
                else -> Unit
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                send(TvPlaybackEngineEvent.Playing)
            } else if (source === player && source.playbackState == Player.STATE_READY) {
                send(TvPlaybackEngineEvent.Paused)
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            send(playbackFailureFrom(error))
        }
    }

    override fun prepare(
        request: PlaybackMediaRequest,
        startPositionMs: Long,
        playWhenReady: Boolean
    ) {
        release()
        val created = PlaybackMedia3Boundary.createPlayer(
            context = context,
            request = request,
            startPositionMs = startPositionMs,
            playWhenReady = playWhenReady
        )
        player = created
        val callbacks = Listener(created)
        listener = callbacks
        created.addListener(callbacks)
        surface?.player = created
        callbacks.onPlaybackStateChanged(created.playbackState)
        if (player === created && created.isPlaying) callbacks.onIsPlayingChanged(true)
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
        surface?.player = null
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
        val previous = player ?: return
        player = null
        notifications.clear()
        listener?.let(previous::removeListener)
        listener = null
        surface?.player = null
        previous.release()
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
