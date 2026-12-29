package blue.mariner.mariner.core.playback

/** Events reported by the playback engine for the current media source. */
sealed interface PlaybackEngineEvent {
    data object Ready : PlaybackEngineEvent

    data object Buffering : PlaybackEngineEvent

    data object Playing : PlaybackEngineEvent

    data object Paused : PlaybackEngineEvent

    data object Ended : PlaybackEngineEvent

    data class Failed(
        val unauthorized: Boolean = false,
        val statusCode: Int? = null,
        val code: String? = null,
        /** Additional failures with the same recovery action folded into this notification. */
        val coalescedFailures: Long = 0L
    ) : PlaybackEngineEvent
}
