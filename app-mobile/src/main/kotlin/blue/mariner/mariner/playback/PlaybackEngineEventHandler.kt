package blue.mariner.mariner.playback

import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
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
                buffering = false
                host.lifecycle.setPlayIntent(false)
                host.machine.apply(PlaybackPhaseEvent.End)
                host.extras.onPlaybackEnded()
                host.publishState()
                host.requestCurrentProgressSave(host.scope, PlaybackProgressTrigger.Final)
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
            val account = host.observedAccount
            if (account == null || host.isCurrentAccount(account)) {
                host.handleUnauthorizedFailure()
            } else {
                host.failPlayback(host.context.getString(R.string.playback_errorMessage))
            }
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
