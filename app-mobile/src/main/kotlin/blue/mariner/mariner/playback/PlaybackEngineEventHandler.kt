package blue.mariner.mariner.playback

import android.content.Context
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackPhaseEvent
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.session.AccountIdentity

/** Host operations used by [PlaybackEngineEventHandler] without owning UI state. */
internal interface PlaybackEngineEventHost {
    fun isBackgrounded(): Boolean
    fun isDirectPlayback(): Boolean
    fun hasFallenBack(): Boolean
    fun currentAbsolutePositionMs(): Long
    fun currentPlayIntent(): Boolean
    fun isReadyPhase(): Boolean
    fun isLoadingOrReadyPhase(): Boolean
    fun observedAccount(): AccountIdentity?
    fun setBuffering(value: Boolean)
    fun setPlayIntent(value: Boolean)
    fun applyPhase(event: PlaybackPhaseEvent)
    fun publishState()
    fun onReadyForPendingSubtitleSelection()
    fun onPlaybackEnded()
    fun requestFinalSave()
    fun requestPeriodicSave()
    fun isEnginePlaying(): Boolean
    fun pauseEngine()
    fun startFallback(positionMs: Long, playWhenReady: Boolean)
    fun failPlayback(message: String)
    fun routeEngineUnauthorized(account: AccountIdentity?)
}

/** Maps engine events to state transitions, progress saves and typed failure text. */
internal class PlaybackEngineEventHandler(
    private val host: PlaybackEngineEventHost,
    private val errorMessages: MarinerErrorMessages,
    private val context: Context
) {
    fun handleTick() {
        if (!host.isReadyPhase()) return
        host.publishState()
        if (host.currentPlayIntent() && host.isEnginePlaying()) {
            host.requestPeriodicSave()
        }
    }

    fun handle(event: PlaybackEngineEvent) {
        when (event) {
            PlaybackEngineEvent.Ready -> {
                host.setBuffering(false)
                host.applyPhase(PlaybackPhaseEvent.ItemReady)
                host.onReadyForPendingSubtitleSelection()
                host.publishState()
            }
            PlaybackEngineEvent.Playing -> handlePlaying()
            PlaybackEngineEvent.Paused -> {
                host.setPlayIntent(false)
                if (host.isReadyPhase()) host.requestFinalSave()
                host.publishState()
            }
            PlaybackEngineEvent.Buffering -> {
                if (host.isLoadingOrReadyPhase()) {
                    host.setBuffering(true)
                    host.publishState()
                }
            }
            PlaybackEngineEvent.Ended -> {
                host.setBuffering(false)
                host.setPlayIntent(false)
                host.applyPhase(PlaybackPhaseEvent.End)
                host.onPlaybackEnded()
                host.publishState()
                host.requestFinalSave()
            }
            is PlaybackEngineEvent.Failed -> handleFailure(event)
        }
    }

    private fun handlePlaying() {
        if (host.isBackgrounded()) {
            host.setPlayIntent(false)
            host.pauseEngine()
            host.publishState()
            return
        }
        host.setBuffering(false)
        host.setPlayIntent(true)
        host.applyPhase(PlaybackPhaseEvent.ItemReady)
        host.publishState()
    }

    private fun handleFailure(event: PlaybackEngineEvent.Failed) {
        if (event.unauthorized || event.statusCode == HTTP_UNAUTHORIZED) {
            host.routeEngineUnauthorized(host.observedAccount())
            return
        }
        if (host.isDirectPlayback() && !host.hasFallenBack()) {
            val position = host.currentAbsolutePositionMs()
            val shouldPlay = host.currentPlayIntent() && !host.isBackgrounded()
            host.startFallback(position, shouldPlay)
            return
        }
        val status = event.statusCode
        val message = if (status != null) {
            errorMessages.playbackMessage(MarinerError.Server(status, code = event.code))
        } else {
            context.getString(R.string.playback_errorMessage)
        }
        host.failPlayback(message)
    }

    private companion object {
        const val HTTP_UNAUTHORIZED = 401
    }
}
