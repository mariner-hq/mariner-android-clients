package blue.mariner.mariner.playback

import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackEngineEvent
import blue.mariner.mariner.core.playback.PlaybackPhaseEvent
import blue.mariner.mariner.core.playback.PlaybackProgressTrigger
import blue.mariner.mariner.error.MarinerErrorMessages

/** Maps engine events to state transitions, progress saves and typed failure text. */
internal class PlaybackEngineEventHandler(
    private val host: PlaybackSessionController,
    private val errorMessages: MarinerErrorMessages
) {
    var buffering = false
        private set

    fun reset() {
        buffering = false
    }

    fun handleTick() {
        if (!host.machine.phase.isReady) return
        host.publishState()
        if (host.lifecycle.playIntent && host.playbackEngine.isPlaying()) {
            host.requestCurrentProgressSave(host.scope, PlaybackProgressTrigger.Periodic)
        }
    }

    fun handle(event: PlaybackEngineEvent) {
        when (event) {
            PlaybackEngineEvent.Ready -> {
                buffering = false
                host.machine.apply(PlaybackPhaseEvent.ItemReady)
                host.applyPendingSubtitleSelection()
                host.publishState()
            }
            PlaybackEngineEvent.Playing -> handlePlaying()
            PlaybackEngineEvent.Paused -> {
                host.lifecycle.setPlayIntent(false)
                if (host.machine.phase.isReady) {
                    host.requestCurrentProgressSave(host.scope, PlaybackProgressTrigger.Final)
                }
                host.publishState()
            }
            PlaybackEngineEvent.Buffering -> {
                if (host.isLoadingOrReadyPhase()) {
                    buffering = true
                    host.publishState()
                }
            }
            PlaybackEngineEvent.Ended -> {
                if (host.music) {
                    if (!host.machine.phase.isReady) return
                    host.advanceMusic = host.lifecycle.playIntent && !host.lifecycle.backgrounded
                }
                buffering = false
                host.lifecycle.setPlayIntent(false)
                host.machine.apply(PlaybackPhaseEvent.End)
                // Capture the finishing play before publishing an actionable Replay state.
                host.requestCurrentProgressSave(
                    host.cleanupScope,
                    PlaybackProgressTrigger.Final
                )
                if (!host.music) host.extras.onPlaybackEnded()
                host.publishState()
            }
            is PlaybackEngineEvent.Failed -> handleFailure(event)
        }
    }

    private fun handlePlaying() {
        if (host.lifecycle.backgrounded) {
            host.lifecycle.setPlayIntent(false)
            host.playbackEngine.pause()
            host.publishState()
            return
        }
        buffering = false
        host.lifecycle.setPlayIntent(true)
        host.machine.apply(PlaybackPhaseEvent.ItemReady)
        host.publishState()
    }

    private fun handleFailure(event: PlaybackEngineEvent.Failed) {
        if (event.unauthorized || event.statusCode == HTTP_UNAUTHORIZED) {
            host.handleUnauthorizedFailure()
            return
        }
        if (host.tryDirectFallback()) return
        val status = event.statusCode
        val message = if (status != null) {
            errorMessages.playbackMessage(MarinerError.Server(status, code = event.code))
        } else {
            host.context.getString(R.string.playback_errorMessage)
        }
        host.failPlayback(message)
    }

    private companion object {
        const val HTTP_UNAUTHORIZED = 401
    }
}
