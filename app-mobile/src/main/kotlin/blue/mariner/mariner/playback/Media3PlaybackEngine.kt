package blue.mariner.mariner.playback

import android.content.Context
import android.view.View
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import blue.mariner.mariner.core.playback.PlaybackMedia3Boundary
import blue.mariner.mariner.core.playback.PlaybackMediaRequest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * Production playback engine backed by Media3 ExoPlayer and PlayerView.
 *
 * The Compose controls are the only controls; [PlayerView] runs with its built
 * in controller disabled. The engine owns the player and keeps a reference to
 * the active surface so a new player after retry or fallback binds to the same
 * view without recreating the screen.
 */
class Media3PlaybackEngine(private val context: Context) : PlaybackEngine {
    private val eventFlow = MutableSharedFlow<PlaybackEngineEvent>(extraBufferCapacity = 32)
    override val events: Flow<PlaybackEngineEvent> = eventFlow

    private var player: ExoPlayer? = null
    private var surface: PlayerView? = null
    private var volume: Float = 1f

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_BUFFERING -> eventFlow.tryEmit(PlaybackEngineEvent.Buffering)
                Player.STATE_READY -> eventFlow.tryEmit(PlaybackEngineEvent.Ready)
                Player.STATE_ENDED -> eventFlow.tryEmit(PlaybackEngineEvent.Ended)
                else -> Unit
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                eventFlow.tryEmit(PlaybackEngineEvent.Playing)
            } else if (player?.playbackState == Player.STATE_READY) {
                eventFlow.tryEmit(PlaybackEngineEvent.Paused)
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
        val created = if (PlaybackLocalMedia.isLocalFileRequest(request)) {
            PlaybackLocalMedia.createPlayer(
                context = context,
                request = request,
                startPositionMs = startPositionMs,
                playWhenReady = playWhenReady
            )
        } else {
            PlaybackMedia3Boundary.createPlayer(
                context = context,
                request = request,
                startPositionMs = startPositionMs,
                playWhenReady = playWhenReady
            )
        }
        created.volume = volume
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

    override fun setVolume(volume: Float) {
        val clamped = if (volume.isFinite()) volume.coerceIn(0f, 1f) else 1f
        this.volume = clamped
        player?.volume = clamped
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
            player = this@Media3PlaybackEngine.player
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
            Player.STATE_BUFFERING -> eventFlow.tryEmit(PlaybackEngineEvent.Buffering)
            Player.STATE_READY -> eventFlow.tryEmit(PlaybackEngineEvent.Ready)
            Player.STATE_ENDED -> eventFlow.tryEmit(PlaybackEngineEvent.Ended)
            else -> Unit
        }
        if (created.isPlaying) {
            eventFlow.tryEmit(PlaybackEngineEvent.Playing)
        }
    }
}
