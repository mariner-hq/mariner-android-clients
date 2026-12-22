package blue.mariner.mariner.core.api

import java.io.ByteArrayOutputStream
import java.io.IOException

/** Raised when an SSE line or frame exceeds the configured memory bound. */
internal class SseProtocolException(message: String) : IOException(message)

/**
 * Incremental, bounded-memory SSE parser.
 *
 * Accepts arbitrary byte chunk boundaries and CRLF, LF or CR line endings.
 * Lines are decoded only after a complete line arrives, so split UTF-8
 * sequences stay intact. Field parsing follows the EventSource rules:
 * comments emit [SseStreamEvent.Heartbeat], `data` lines join with newlines,
 * `event` empty resets to the default message type, `id` persists across
 * frames unless it contains NUL, and only all-digit `retry` values apply.
 * A blank line dispatches a frame only when at least one `data` line was
 * seen; an incomplete frame at EOF is discarded.
 */
internal class SseFrameParser(private val maxLineBytes: Int, private val maxFrameBytes: Int) {
    private val line = ByteArrayOutputStream()
    private val data = StringBuilder()
    private var dataBytes = 0
    private var hasData = false
    private var eventType: String? = null
    private var frameRetryMillis: Long? = null
    private var lastEventId: String? = null
    private var pendingCarriageReturn = false

    fun feed(
        chunk: ByteArray,
        offset: Int = 0,
        length: Int = chunk.size,
        onEvent: (SseStreamEvent) -> Unit
    ) {
        require(offset >= 0 && length >= 0 && offset + length <= chunk.size) {
            "Invalid chunk slice"
        }
        var index = offset
        val end = offset + length
        while (index < end) {
            val byte = chunk[index].toInt() and 0xFF
            index += 1
            when (byte) {
                LINE_FEED -> {
                    if (pendingCarriageReturn) {
                        pendingCarriageReturn = false
                    } else {
                        finishLine(onEvent)
                    }
                }
                CARRIAGE_RETURN -> {
                    finishLine(onEvent)
                    pendingCarriageReturn = true
                }
                else -> {
                    pendingCarriageReturn = false
                    if (line.size() >= maxLineBytes) {
                        throw SseProtocolException("SSE line exceeds $maxLineBytes bytes")
                    }
                    line.write(byte)
                }
            }
        }
    }

    fun finish() {
        // An incomplete frame at EOF is not dispatched by the SSE rules.
        line.reset()
        resetFrame()
        pendingCarriageReturn = false
    }

    private fun finishLine(onEvent: (SseStreamEvent) -> Unit) {
        val text = line.toByteArray().decodeToString()
        line.reset()
        processLine(text, onEvent)
    }

    private fun processLine(text: String, onEvent: (SseStreamEvent) -> Unit) {
        if (text.isEmpty()) {
            dispatch(onEvent)
            return
        }
        if (text.startsWith(":")) {
            val comment = text.removePrefix(":").removePrefix(" ")
            onEvent(SseStreamEvent.Heartbeat(comment))
            return
        }
        val colonIndex = text.indexOf(':')
        val field = if (colonIndex < 0) text else text.substring(0, colonIndex)
        val rawValue = if (colonIndex < 0) "" else text.substring(colonIndex + 1)
        val value = if (rawValue.startsWith(" ")) rawValue.substring(1) else rawValue
        when (field) {
            "event" -> eventType = value.ifEmpty { null }
            "data" -> appendData(value)
            "id" -> if (!value.contains('\u0000')) lastEventId = value
            "retry" -> parseRetry(value)?.let { frameRetryMillis = it }
        }
    }

    private fun appendData(value: String) {
        val valueBytes = value.toByteArray(Charsets.UTF_8).size
        val separatorBytes = if (hasData) 1 else 0
        if (dataBytes + separatorBytes + valueBytes > maxFrameBytes) {
            throw SseProtocolException("SSE frame exceeds $maxFrameBytes bytes")
        }
        if (hasData) data.append('\n')
        data.append(value)
        dataBytes += separatorBytes + valueBytes
        hasData = true
    }

    private fun parseRetry(value: String): Long? {
        if (value.isEmpty() || value.any { it !in '0'..'9' }) return null
        return value.toLongOrNull()
    }

    private fun dispatch(onEvent: (SseStreamEvent) -> Unit) {
        if (hasData) {
            onEvent(
                SseStreamEvent.Frame(
                    SseFrame(
                        data = data.toString(),
                        event = eventType,
                        id = lastEventId,
                        retryMillis = frameRetryMillis
                    )
                )
            )
        }
        resetFrame()
    }

    private fun resetFrame() {
        data.setLength(0)
        dataBytes = 0
        hasData = false
        eventType = null
        frameRetryMillis = null
    }

    private companion object {
        const val LINE_FEED = 0x0A
        const val CARRIAGE_RETURN = 0x0D
    }
}
