package blue.mariner.mariner.core.api

/**
 * Bounded retry policy for idempotent GET requests on transient transport or
 * server failures. Mutations are never retried automatically.
 */
class RetryPolicy(
    maxAttempts: Int = DEFAULT_ATTEMPTS,
    baseDelayMillis: Long = DEFAULT_BASE_DELAY_MILLIS
) {
    val maxAttempts: Int = maxAttempts.coerceIn(1, ATTEMPT_LIMIT)
    val baseDelayMillis: Long = baseDelayMillis.coerceIn(0, DELAY_LIMIT_MILLIS)

    fun allowsRetry(method: String, hasBody: Boolean, attempt: Int): Boolean =
        attempt < maxAttempts && method == "GET" && !hasBody

    fun delayMillis(attempt: Int): Long {
        val exponent = minOf(ATTEMPT_LIMIT, maxOf(1, attempt)) - 1
        var delay = baseDelayMillis
        repeat(exponent) {
            delay = minOf(DELAY_LIMIT_MILLIS, delay * 2)
        }
        return delay
    }

    companion object {
        const val DEFAULT_ATTEMPTS = 2
        const val DEFAULT_BASE_DELAY_MILLIS = 250L
        const val ATTEMPT_LIMIT = 8
        const val DELAY_LIMIT_MILLIS = 30_000L

        val none = RetryPolicy(maxAttempts = 1, baseDelayMillis = 0)

        fun isTransientStatus(status: Int): Boolean = status in TRANSIENT_STATUSES

        private val TRANSIENT_STATUSES = setOf(408, 500, 502, 503, 504)
    }
}
