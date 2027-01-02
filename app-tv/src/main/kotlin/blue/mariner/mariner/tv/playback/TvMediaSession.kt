package blue.mariner.mariner.tv.playback

import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/** Publish content time, never an HLS window position or a private media URI. */
internal class TvMediaSession(
    context: Context,
    private val setPlaying: (Boolean) -> Unit,
    private val seek: (Long) -> Unit,
    private val position: () -> Long,
    private val stop: () -> Unit
) {
    private val session = MediaSession(context, "Mariner")
    private var metadata: Pair<String, Long>? = null
    private var released = false
    val callback = object : MediaSession.Callback() {
        override fun onPlay() {
            if (active) setPlaying(true)
        }

        override fun onPause() {
            if (active) setPlaying(false)
        }

        override fun onStop() {
            if (active) stop()
        }

        override fun onSeekTo(pos: Long) {
            if (active) seek(pos)
        }

        override fun onFastForward() = onSeekTo(position() + TV_PLAYBACK_SEEK_STEP_MS)

        override fun onRewind() = onSeekTo(position() - TV_PLAYBACK_SEEK_STEP_MS)
    }

    private val active: Boolean get() = !released && session.isActive

    init {
        @Suppress("DEPRECATION") // Required before API 26.
        session.setFlags(
            MediaSession.FLAG_HANDLES_MEDIA_BUTTONS or MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS
        )
        session.setCallback(callback, Handler(Looper.getMainLooper()))
    }

    fun publish(state: TvPlaybackUiState, playing: Boolean, speed: Float, interrupted: Boolean) {
        if (released) return
        val identity = state.title to state.durationMs
        if (identity != metadata) {
            metadata = identity
            val info = MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, state.title)
            if (state.durationMs > 0) {
                info.putLong(MediaMetadata.METADATA_KEY_DURATION, state.durationMs)
            }
            session.setMetadata(info.build())
        }
        session.setPlaybackState(playbackState(state, playing, speed, interrupted))
        val available = !interrupted
        if (active != available) session.isActive = available
    }

    fun playbackState(
        state: TvPlaybackUiState,
        playing: Boolean,
        speed: Float,
        interrupted: Boolean
    ): PlaybackState {
        val loading = state.phase == TvPlaybackUiPhase.Loading
        val status = when {
            !playing -> PlaybackState.STATE_PAUSED
            loading || state.phase == TvPlaybackUiPhase.Buffering -> PlaybackState.STATE_BUFFERING
            else -> PlaybackState.STATE_PLAYING
        }
        var actions = PlaybackState.ACTION_STOP or PlaybackState.ACTION_PLAY_PAUSE
        val toggle = if (playing) PlaybackState.ACTION_PAUSE else PlaybackState.ACTION_PLAY
        actions = actions or toggle
        if (!loading) {
            actions = actions or PlaybackState.ACTION_SEEK_TO or
                PlaybackState.ACTION_FAST_FORWARD or PlaybackState.ACTION_REWIND
        }
        val rate = if (status == PlaybackState.STATE_PLAYING) speed else 0f
        return PlaybackState.Builder()
            .setActions(if (interrupted) 0L else actions)
            .setState(status, state.positionMs, rate, SystemClock.elapsedRealtime())
            .build()
    }

    fun release() {
        released = true
        session.isActive = false
        session.setCallback(null)
        session.release()
    }
}
