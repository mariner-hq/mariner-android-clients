package blue.mariner.mariner.core.api

/**
 * Bounds for the SSE stream transport.
 *
 * Reconnect attempts count retries after the initial request. Backoff is
 * exponential from [initialBackoffMillis], capped at [maxBackoffMillis], and
 * never shorter than a server `Retry-After` header or SSE `retry:` hint.
 * Line, frame and retry caps keep parser memory and reconnect delays bounded.
 * [readTimeoutMillis] must stay safely above the server's 15 second keepalive
 * so idle streams are not broken by the HTTP client; [lastEventId] seeds the
 * `Last-Event-ID` header for reconnect attempts.
 */
data class SseStreamConfig(
    val maxReconnectAttempts: Int = DEFAULT_MAX_RECONNECT_ATTEMPTS,
    val initialBackoffMillis: Long = DEFAULT_INITIAL_BACKOFF_MILLIS,
    val maxBackoffMillis: Long = DEFAULT_MAX_BACKOFF_MILLIS,
    val maxLineBytes: Int = DEFAULT_MAX_LINE_BYTES,
    val maxFrameBytes: Int = DEFAULT_MAX_FRAME_BYTES,
    val maxRetryMillis: Long = DEFAULT_MAX_RETRY_MILLIS,
    val readTimeoutMillis: Long = DEFAULT_READ_TIMEOUT_MILLIS,
    val lastEventId: String? = null
) {
    init {
        require(maxReconnectAttempts >= 0) { "Reconnect attempts must not be negative" }
        require(initialBackoffMillis >= 0L) { "Initial backoff must not be negative" }
        require(maxBackoffMillis >= initialBackoffMillis) {
            "Max backoff must be at least the initial backoff"
        }
        require(maxLineBytes > 0) { "SSE line cap must be positive" }
        require(maxFrameBytes > 0) { "SSE frame cap must be positive" }
        require(maxRetryMillis >= 0L) { "SSE retry cap must not be negative" }
        require(readTimeoutMillis > 0L) { "SSE read timeout must be positive" }
    }

    internal fun backoffMillis(attempt: Int): Long {
        var delay = initialBackoffMillis
        var remaining = maxOf(0, attempt - 1)
        while (remaining > 0 && delay < maxBackoffMillis) {
            delay = if (delay > maxBackoffMillis / 2L) maxBackoffMillis else delay * 2L
            remaining -= 1
        }
        return delay.coerceAtMost(maxBackoffMillis)
    }

    companion object {
        const val DEFAULT_MAX_RECONNECT_ATTEMPTS = 6
        const val DEFAULT_INITIAL_BACKOFF_MILLIS = 1_000L
        const val DEFAULT_MAX_BACKOFF_MILLIS = 30_000L
        const val DEFAULT_MAX_LINE_BYTES = 64 * 1024
        const val DEFAULT_MAX_FRAME_BYTES = 256 * 1024
        const val DEFAULT_MAX_RETRY_MILLIS = 3_600_000L

        /**
         * 45 seconds, three times the server's 15 second keepalive interval.
         * The SSE transport never uses OkHttp's 10 second default.
         */
        const val DEFAULT_READ_TIMEOUT_MILLIS = 45_000L
    }
}
