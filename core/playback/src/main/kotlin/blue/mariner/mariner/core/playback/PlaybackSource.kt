package blue.mariner.mariner.core.playback

/** Delivery mode selected for one playback request. */
enum class PlaybackMode {
    Direct,
    Hls
}

/** The media URL and delivery mode handed to Media3. */
data class PlaybackSource(val url: String, val mode: PlaybackMode)
