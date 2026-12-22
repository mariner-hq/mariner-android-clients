package blue.mariner.mariner.playback

/** One-shot navigation requests emitted by the playback session. */
sealed interface PlaybackEvent {
    /** Play the offered next item or Continue through the existing Play next path. */
    data class PlayNext(val itemId: String, val title: String) : PlaybackEvent

    /** The finish preference asks to return to the Home root. */
    data object GoHome : PlaybackEvent

    /** The finish preference asks to open the current item detail. */
    data class OpenDetails(val itemId: String) : PlaybackEvent
}
