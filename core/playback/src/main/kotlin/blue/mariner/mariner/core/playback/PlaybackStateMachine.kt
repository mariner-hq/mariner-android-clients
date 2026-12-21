package blue.mariner.mariner.core.playback

/** Playback lifecycle phase shared by phone, tablet and TV players. */
sealed interface PlaybackPhase {
    data object Idle : PlaybackPhase
    data object Loading : PlaybackPhase
    data object Ready : PlaybackPhase
    data object Ended : PlaybackPhase
    data class Failed(val message: String) : PlaybackPhase

    val isReady: Boolean
        get() = this == Ready

    val failureMessage: String?
        get() = (this as? Failed)?.message
}

/** Events that drive [PlaybackStateMachine]. */
sealed interface PlaybackPhaseEvent {
    data object Reset : PlaybackPhaseEvent
    data object BeginLoading : PlaybackPhaseEvent
    data object Loading : PlaybackPhaseEvent
    data object ItemReady : PlaybackPhaseEvent
    data object End : PlaybackPhaseEvent
    data object AuthExpired : PlaybackPhaseEvent
    data class Fail(val message: String) : PlaybackPhaseEvent
    data class Unauthorized(val message: String) : PlaybackPhaseEvent
}

/**
 * Pure state machine for playback lifecycle transitions and auth expiry.
 * Invalid transitions, for example becoming ready after a failure, are ignored
 * until a new load begins. Mirrors the Apple client's PlaybackStateMachine.
 */
class PlaybackStateMachine {
    var phase: PlaybackPhase = PlaybackPhase.Idle
        private set

    var authExpired: Boolean = false
        private set

    fun apply(event: PlaybackPhaseEvent) {
        when (event) {
            PlaybackPhaseEvent.Reset -> {
                phase = PlaybackPhase.Idle
                authExpired = false
            }
            PlaybackPhaseEvent.BeginLoading -> {
                phase = PlaybackPhase.Loading
                authExpired = false
            }
            PlaybackPhaseEvent.Loading -> {
                phase = PlaybackPhase.Loading
            }
            PlaybackPhaseEvent.ItemReady -> {
                if (phase == PlaybackPhase.Loading || phase == PlaybackPhase.Ready) {
                    phase = PlaybackPhase.Ready
                }
            }
            PlaybackPhaseEvent.End -> {
                phase = PlaybackPhase.Ended
            }
            is PlaybackPhaseEvent.Fail -> {
                phase = PlaybackPhase.Failed(event.message)
            }
            is PlaybackPhaseEvent.Unauthorized -> {
                authExpired = true
                phase = PlaybackPhase.Failed(event.message)
            }
            PlaybackPhaseEvent.AuthExpired -> {
                authExpired = true
            }
        }
    }
}
