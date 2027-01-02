package blue.mariner.mariner.tv.playback

import android.content.Context
import android.media.AudioManager

/** Owns foreground play intent and system controls for exactly one prepared attempt. */
internal class TvPlaybackTransport(
    private val context: Context,
    private val engine: TvPlaybackEngine,
    private val seek: (Long) -> Unit,
    private val position: () -> Long,
    private val stop: () -> Unit,
    private val save: () -> Unit,
    private val publish: () -> Unit,
    private val current: () -> Boolean
) {
    private val focus = TvAudioFocus(context, ::onFocusChange)
    private var session: TvMediaSession? = null
    private var interrupted = false
    var stopped = false
    var playIntent = false

    fun attach() {
        session = TvMediaSession(context, ::setPlaying, seek, position, stop)
        if (playIntent) playIntent = focus.acquire()
        publish()
    }

    fun toggle() = setPlaying(!playIntent)

    private fun setPlaying(playing: Boolean) {
        if (session == null || interrupted || playIntent == playing) return
        if (!playing) {
            playIntent = false
            engine.pause()
            focus.release()
            save()
        } else if (current() && focus.acquire()) {
            playIntent = true
            engine.play()
        }
        publish()
    }

    fun paused() {
        playIntent = false
        if (!interrupted) focus.release()
    }

    private fun onFocusChange(change: Int) {
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> stop()
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                if (!playIntent) return
                interrupted = true
                playIntent = false
                engine.pause()
                save()
                publish()
            }
            AudioManager.AUDIOFOCUS_GAIN -> if (interrupted) {
                interrupted = false
                // On-demand video stays paused until the viewer explicitly resumes.
                focus.release()
                publish()
            }
        }
    }

    fun update(state: TvPlaybackUiState): TvPlaybackUiState {
        session?.publish(state, playIntent, engine.playbackSpeed(), interrupted)
        // A stopped attempt retains only a resumable content position, without a player.
        return if (stopped) state.copy(phase = TvPlaybackUiPhase.Ready) else state
    }

    fun release() {
        stopped = false
        interrupted = false
        playIntent = false
        session?.release()
        session = null
        focus.release()
    }
}
