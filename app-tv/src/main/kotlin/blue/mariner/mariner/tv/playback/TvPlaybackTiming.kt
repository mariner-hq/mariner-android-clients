package blue.mariner.mariner.tv.playback

/** Bounded timing for TV HLS readiness, start retries, ticker and session cleanup. */
data class TvPlaybackTiming(
    val hlsPlaylistPollIntervalMs: Long = DEFAULT_HLS_PLAYLIST_POLL_INTERVAL_MS,
    val hlsPlaylistTimeoutMs: Long = DEFAULT_HLS_PLAYLIST_TIMEOUT_MS,
    val hlsStartRetryDelaysMs: List<Long> = DEFAULT_HLS_START_RETRY_DELAYS_MS,
    val hlsDeleteTimeoutMs: Long = DEFAULT_HLS_DELETE_TIMEOUT_MS,
    val tickerIntervalMs: Long = DEFAULT_TICKER_INTERVAL_MS
) {
    companion object {
        const val DEFAULT_HLS_PLAYLIST_POLL_INTERVAL_MS: Long = 250L
        const val DEFAULT_HLS_PLAYLIST_TIMEOUT_MS: Long = 60_000L
        val DEFAULT_HLS_START_RETRY_DELAYS_MS: List<Long> = listOf(1_000L, 1_500L)
        const val DEFAULT_HLS_DELETE_TIMEOUT_MS: Long = 5_000L
        const val DEFAULT_TICKER_INTERVAL_MS: Long = 1_000L
    }
}
