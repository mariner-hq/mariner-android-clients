package blue.mariner.mariner.playback

/**
 * Bounded timing for HLS readiness, start retries and session cleanup.
 * Production defaults keep server pressure low while staying user-safe.
 */
data class PlaybackTiming(
    val hlsPlaylistPollIntervalMs: Long = DEFAULT_HLS_PLAYLIST_POLL_INTERVAL_MS,
    val hlsPlaylistTimeoutMs: Long = DEFAULT_HLS_PLAYLIST_TIMEOUT_MS,
    val hlsStartRetryDelaysMs: List<Long> = DEFAULT_HLS_START_RETRY_DELAYS_MS,
    val hlsDeleteTimeoutMs: Long = DEFAULT_HLS_DELETE_TIMEOUT_MS,
    val progressServerRetryDelaysMs: List<Long> =
        DEFAULT_PROGRESS_SERVER_RETRY_DELAYS_MS
) {
    companion object {
        const val DEFAULT_HLS_PLAYLIST_POLL_INTERVAL_MS: Long = 250L
        const val DEFAULT_HLS_PLAYLIST_TIMEOUT_MS: Long = 60_000L
        val DEFAULT_HLS_START_RETRY_DELAYS_MS: List<Long> = listOf(1_000L, 1_500L)
        const val DEFAULT_HLS_DELETE_TIMEOUT_MS: Long = 5_000L
        val DEFAULT_PROGRESS_SERVER_RETRY_DELAYS_MS: List<Long> =
            listOf(30_000L, 60_000L, 300_000L)
    }
}
