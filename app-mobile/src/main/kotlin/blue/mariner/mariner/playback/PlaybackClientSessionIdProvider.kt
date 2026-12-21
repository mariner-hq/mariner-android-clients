package blue.mariner.mariner.playback

/** Supplies the opaque per-player client session id sent to HLS start and end. */
fun interface PlaybackClientSessionIdProvider {
    fun newId(): String
}
