package blue.mariner.mariner.core.playback

import android.content.Context
import android.view.View
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.flow.Flow

/**
 * Production playback engine backed by Media3 ExoPlayer and PlayerView.
 *
 * Compose owns the controls; [PlayerView] has its controller disabled.
 * The engine owns the player and keeps a reference to
 * the active surface so a new player after retry or fallback binds to the same
 * view without recreating the screen.
 */
abstract class Media3PlayerEngine protected constructor(
    protected val context: Context,
    initialVolume: Float? = null,
    private val failureFrom: (Throwable) -> PlaybackEngineEvent.Failed = {
        media3PlaybackFailure(it)
    }
) : NativeSettingsProvider {
    final override val nativeSettings = NativePlaybackSettings()
    private val notifications = PlaybackEngineEvents()
    val events: Flow<PlaybackEngineEvent> = notifications.events

    private var player: ExoPlayer? = null
    private var surface: PlayerView? = null
    private var volume = initialVolume
    private var listener: Listener? = null
    private var generation = 0L

    private inner class Listener(private val source: ExoPlayer) : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(
                    Player.EVENT_TRACKS_CHANGED,
                    Player.EVENT_PLAYBACK_PARAMETERS_CHANGED,
                    Player.EVENT_AVAILABLE_COMMANDS_CHANGED
                )
            ) {
                nativeSettings.refresh(source)
            }
        }

        private fun send(event: PlaybackEngineEvent) {
            if (source === player) notifications.send(event)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_BUFFERING -> send(PlaybackEngineEvent.Buffering)
                Player.STATE_READY -> send(PlaybackEngineEvent.Ready)
                Player.STATE_ENDED -> send(PlaybackEngineEvent.Ended)
                else -> Unit
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                send(PlaybackEngineEvent.Playing)
            } else if (source === player && source.playbackState == Player.STATE_READY) {
                send(PlaybackEngineEvent.Paused)
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            send(failureFrom(error))
        }
    }

    fun prepare(request: PlaybackMediaRequest, startPositionMs: Long, playWhenReady: Boolean) {
        val operation = ++generation
        releaseCurrentPlayer()
        if (operation != generation) return
        val created = createPlayer(request, startPositionMs, playWhenReady)
        // A synchronous callback may have released or replaced us during construction.
        if (operation != generation) {
            created.release()
            return
        }
        player = created
        val callbacks = Listener(created)
        listener = callbacks
        volume?.let { created.volume = it }
        created.addListener(callbacks)
        nativeSettings.attach(created)
        surface?.player = created
        callbacks.onPlaybackStateChanged(created.playbackState)
        if (player === created && created.isPlaying) callbacks.onIsPlayingChanged(true)
    }

    protected open fun createPlayer(
        request: PlaybackMediaRequest,
        startPositionMs: Long,
        playWhenReady: Boolean
    ): ExoPlayer =
        PlaybackMedia3Boundary.createPlayer(context, request, startPositionMs, playWhenReady)

    fun play() {
        player?.play()
    }

    fun pause() {
        player?.pause()
    }

    protected fun applyVolume(value: Float) {
        volume = value
        player?.volume = value
    }

    fun seekTo(positionMs: Long) {
        player?.seekTo(positionMs.coerceAtLeast(0L))
    }

    fun currentPositionMs(): Long = player?.currentPosition?.coerceAtLeast(0L) ?: 0L

    fun durationMs(): Long {
        val duration = player?.duration ?: return 0L
        return if (duration == C.TIME_UNSET || duration <= 0L) 0L else duration
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    protected fun seekableWindowEndMs(): Long? {
        val current = player ?: return null
        val timeline = current.currentTimeline
        if (timeline.isEmpty) return null
        val window = timeline.getWindow(current.currentMediaItemIndex, Timeline.Window())
        if (!window.isSeekable) return null
        val durationUs = window.durationUs
        if (durationUs == C.TIME_UNSET || durationUs <= 0L) return null
        return durationUs / 1000L
    }

    fun isPlaying(): Boolean = player?.isPlaying == true

    fun playbackSpeed(): Float = player?.playbackParameters?.speed ?: 1f

    fun createSurface(context: Context): View {
        val view = PlayerView(context).apply {
            useController = false
            player = this@Media3PlayerEngine.player
        }
        surface?.player = null
        surface = view
        return view
    }

    fun detachSurface(surface: View) {
        if (surface is PlayerView) {
            surface.player = null
        }
        if (this.surface === surface) {
            this.surface = null
        }
    }

    fun release() {
        generation++
        releaseCurrentPlayer()
    }

    private fun releaseCurrentPlayer() {
        val previous = player ?: return
        player = null
        nativeSettings.attach(null)
        notifications.clear()
        listener?.let(previous::removeListener)
        listener = null
        surface?.player = null
        previous.release()
    }
}
