package blue.mariner.mariner.core.api

/**
 * One dispatched server-sent event frame.
 *
 * [event] is the SSE event type, or null for the default `message` type.
 * [data] joins multiline `data:` fields with newlines. [id] is the stream's
 * last event id (SSE keeps it across frames). [retryMillis] is set only when
 * the frame carried a valid `retry:` field. Comment lines are surfaced as
 * [SseStreamEvent.Heartbeat], not as frames.
 */
data class SseFrame(
    val data: String,
    val event: String? = null,
    val id: String? = null,
    val retryMillis: Long? = null
) {
    /** The event type used for dispatch: `event` or the SSE default `message`. */
    val type: String get() = event ?: DEFAULT_TYPE

    companion object {
        const val DEFAULT_TYPE = "message"
    }
}
