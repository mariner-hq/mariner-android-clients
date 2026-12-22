package blue.mariner.mariner.tv.playback

/** Supplies the opaque per-player client session id sent to HLS start and end. */
fun interface TvPlaybackClientSessionIdProvider {
    fun newId(): String
}
