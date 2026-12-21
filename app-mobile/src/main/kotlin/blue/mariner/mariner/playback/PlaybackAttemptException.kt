package blue.mariner.mariner.playback

/** Internal attempt signals that are not user-facing API failures. */
internal sealed class PlaybackAttemptException : Exception() {
    /** The attempt generation moved on, so the stale attempt must stop quietly. */
    class Superseded : PlaybackAttemptException()

    /** The HLS master playlist never became ready before the deadline. */
    class PlaylistTimeout : PlaybackAttemptException()
}
