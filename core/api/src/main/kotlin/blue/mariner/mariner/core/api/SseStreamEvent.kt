package blue.mariner.mariner.core.api

/**
 * Typed events emitted by [MarinerApiClient.events] and
 * [MarinerApiClient.partyEvents].
 *
 * Terminal failures (HTTP errors that are not retried, retry exhaustion or
 * unresolved decoding errors) are thrown as typed [MarinerError] values.
 * Cancellation is never wrapped. Clean server EOF reconnects while attempts
 * remain and ends with [Closed].
 */
sealed interface SseStreamEvent {
    /** A successful HTTP 200 text/event-stream connection is open. */
    data class Connected(val reconnected: Boolean) : SseStreamEvent

    /** One dispatched SSE frame. */
    data class Frame(val frame: SseFrame) : SseStreamEvent

    /**
     * One SSE comment line, including the server's empty `:` keep-alive every
     * 15 seconds.
     */
    data class Heartbeat(val comment: String) : SseStreamEvent

    /**
     * The transport will reconnect after [delayMillis] milliseconds. [attempt]
     * is the 1-based retry number; [retryAfterMillis] is the parsed 503
     * `Retry-After` header when present; [error] is null for a clean EOF close.
     */
    data class Reconnecting(
        val attempt: Int,
        val delayMillis: Long,
        val retryAfterMillis: Long? = null,
        val error: MarinerError? = null
    ) : SseStreamEvent

    /** The server ended the stream cleanly and no reconnect attempts remain. */
    data object Closed : SseStreamEvent
}
