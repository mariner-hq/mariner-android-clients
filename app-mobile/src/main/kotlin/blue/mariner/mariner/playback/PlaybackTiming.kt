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
        DEFAULT_PROGRESS_SERVER_RETRY_DELAYS_MS,
    val extrasLoadTimeoutMs: Long = DEFAULT_EXTRAS_LOAD_TIMEOUT_MS,
    val markersPollIntervalMs: Long = DEFAULT_MARKERS_POLL_INTERVAL_MS,
    val markersPollMaxAttempts: Int = DEFAULT_MARKERS_POLL_MAX_ATTEMPTS,
    val trickplayFetchTimeoutMs: Long = DEFAULT_TRICKPLAY_FETCH_TIMEOUT_MS,
    val trickplayMaxSpriteBytes: Int = DEFAULT_TRICKPLAY_MAX_SPRITE_BYTES
) {
    companion object {
        const val DEFAULT_HLS_PLAYLIST_POLL_INTERVAL_MS: Long = 250L
        const val DEFAULT_HLS_PLAYLIST_TIMEOUT_MS: Long = 60_000L
        val DEFAULT_HLS_START_RETRY_DELAYS_MS: List<Long> = listOf(1_000L, 1_500L)
        const val DEFAULT_HLS_DELETE_TIMEOUT_MS: Long = 5_000L
        val DEFAULT_PROGRESS_SERVER_RETRY_DELAYS_MS: List<Long> =
            listOf(30_000L, 60_000L, 300_000L)
        const val DEFAULT_EXTRAS_LOAD_TIMEOUT_MS: Long = 1_500L
        const val DEFAULT_MARKERS_POLL_INTERVAL_MS: Long = 5_000L
        const val DEFAULT_MARKERS_POLL_MAX_ATTEMPTS: Int = 3
        const val DEFAULT_TRICKPLAY_FETCH_TIMEOUT_MS: Long = 5_000L
        const val DEFAULT_TRICKPLAY_MAX_SPRITE_BYTES: Int = 4 * 1024 * 1024
    }
}
