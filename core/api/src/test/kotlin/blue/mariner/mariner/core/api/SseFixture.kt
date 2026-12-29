package blue.mariner.mariner.core.api

internal fun fastStreamConfig(
    maxReconnectAttempts: Int = 2,
    initialBackoffMillis: Long = 1
): SseStreamConfig = SseStreamConfig(
    maxReconnectAttempts = maxReconnectAttempts,
    initialBackoffMillis = initialBackoffMillis,
    maxBackoffMillis = 10
)
