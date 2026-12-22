package blue.mariner.mariner.tv.playback

/** Internal TV attempt signals that are not user-facing API failures. */
internal sealed class TvPlaybackAttemptException : Exception() {
    /** The attempt generation moved on, so the stale attempt must stop quietly. */
    class Superseded : TvPlaybackAttemptException()

    /** The HLS master playlist never became ready before the timeout. */
    class PlaylistTimeout : TvPlaybackAttemptException()
}
