package blue.mariner.mariner.core.playback.events

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/**
 * Bounded Server-Sent Events parser limits.
 *
 * The defaults match the Apple shared frame parser: a 64 KiB line cap and a
 * 256 KiB event cap (including the event name and data bytes). [maxRetryMillis]
 * bounds the accepted `retry:` value so a malformed or hostile server cannot
 * force an unbounded reconnect delay.
 */
data class SseLimits(
    val maxLineBytes: Int = DEFAULT_MAX_LINE_BYTES,
    val maxEventBytes: Int = DEFAULT_MAX_EVENT_BYTES,
    val maxRetryMillis: Int = DEFAULT_MAX_RETRY_MILLIS
) {
    init {
        require(maxLineBytes > 0) { "maxLineBytes must be positive" }
        require(maxEventBytes > 0) { "maxEventBytes must be positive" }
        require(maxRetryMillis >= 0) { "maxRetryMillis must not be negative" }
    }

    companion object {
        const val DEFAULT_MAX_LINE_BYTES: Int = 64 * 1024
        const val DEFAULT_MAX_EVENT_BYTES: Int = 256 * 1024
        const val DEFAULT_MAX_RETRY_MILLIS: Int = 3_600_000

        val STANDARD: SseLimits = SseLimits()
    }
}

/**
 * One dispatched Server-Sent Event with its raw data payload.
 *
 * The payload stays as the raw string so `core:api` DTO decoders can map it
 * without this module depending on API DTOs. [event] defaults to `message`
 * when the stream did not set an event type, [lastEventId] is the persisted
 * EventSource last-event-id string at dispatch time, and [retryMillis] is the
 * current reconnection interval when the server has supplied one.
 */
data class ServerSentEvent(
    val event: String = DEFAULT_EVENT_TYPE,
    val data: String,
    val lastEventId: String = "",
    val retryMillis: Int? = null
) {
    companion object {
        const val DEFAULT_EVENT_TYPE: String = "message"
    }
}

/**
 * Incremental WHATWG Server-Sent Events parser for the viewer and party
 * streams.
 *
 * Supported rules:
 * - incremental byte or text chunks at any boundary, including split UTF-8
 *   code points and split CRLF sequences;
 * - LF, CRLF and lone CR line endings;
 * - multiline `data:` fields joined with `\n` and a trailing newline removed;
 * - comments (`:`) and keepalive heartbeats ignored;
 * - `event:` type (empty or absent means `message`, reset after dispatch);
 * - persisted `id:` last-event-id (NUL values ignored, empty value clears) and
 *   numeric `retry:` milliseconds;
 * - fields without a colon process as field name with an empty value;
 * - unknown fields ignored;
 * - bounded line, event-name and data buffers. An oversized, malformed UTF-8
 *   or otherwise discarded frame is dropped atomically, including its pending
 *   id and retry changes, and the next blank line starts a clean frame;
 * - `finish()` drops an incomplete frame at EOF while keeping the committed
 *   reconnect state (`lastEventId`, `retryMillis`); `reset()` clears all
 *   parser state for a new stream lifecycle.
 */
class SseStreamParser(private val limits: SseLimits = SseLimits.STANDARD) {
    private val lineBytes = ByteArrayOutputStream()
    private var lineOverflowed = false
    private var skipLineFeed = false
    private var frameDiscarded = false
    private val dataBuffer = StringBuilder()
    private var hasData = false
    private var dataBytes = 0
    private var eventName: String? = null
    private var eventNameBytes = 0
    private var frameLastEventId = ""
    private var frameRetryMillis: Int? = null

    /** Last committed EventSource last-event-id string. */
    var lastEventId: String = ""
        private set

    /** Last committed reconnection time in milliseconds, if supplied. */
    var retryMillis: Int? = null
        private set

    /** Consumes one byte and returns an event when the byte completes one. */
    fun consume(byte: Byte): ServerSentEvent? {
        val unsigned = byte.toInt() and 0xFF
        if (skipLineFeed) {
            skipLineFeed = false
            if (unsigned == LF) return null
        }
        return when (unsigned) {
            LF -> endLine()
            CR -> {
                skipLineFeed = true
                endLine()
            }
            else -> {
                appendLineByte(byte)
                null
            }
        }
    }

    /** Consumes a byte array chunk and returns every event completed by it. */
    fun consume(chunk: ByteArray): List<ServerSentEvent> {
        if (chunk.isEmpty()) return emptyList()
        val events = ArrayList<ServerSentEvent>()
        for (byte in chunk) {
            consume(byte)?.let(events::add)
        }
        return events
    }

    /** Consumes a text chunk by encoding it as UTF-8 bytes. */
    fun consume(text: CharSequence): List<ServerSentEvent> =
        consume(text.toString().toByteArray(StandardCharsets.UTF_8))

    /**
     * Ends the response. An unterminated line or event is incomplete and is
     * dropped; committed reconnection state is preserved.
     */
    fun finish() {
        lineBytes.reset()
        lineOverflowed = false
        skipLineFeed = false
        clearFrame()
    }

    /** Cancels and resets all parser state, including reconnection state. */
    fun reset() {
        finish()
        lastEventId = ""
        retryMillis = null
        frameLastEventId = ""
    }

    private fun appendLineByte(byte: Byte) {
        if (lineOverflowed) return
        if (lineBytes.size() >= limits.maxLineBytes) {
            lineBytes.reset()
            lineOverflowed = true
            discardFrame()
            return
        }
        lineBytes.write(byte.toInt())
    }

    private fun endLine(): ServerSentEvent? {
        val overflowed = lineOverflowed
        lineOverflowed = false
        if (overflowed) {
            lineBytes.reset()
            return null
        }
        val bytes = lineBytes.toByteArray()
        lineBytes.reset()
        if (!frameDiscarded) {
            val line = decodeUtf8(bytes)
            if (line == null) {
                discardFrame()
            } else if (line.isEmpty()) {
                return dispatch()
            } else {
                processLine(line)
            }
            return null
        }
        if (bytes.isEmpty()) {
            clearFrame()
        }
        return null
    }

    private fun processLine(line: String) {
        if (line.firstOrNull() == ':') return
        val colon = line.indexOf(':')
        val field: String
        var value: String
        if (colon >= 0) {
            field = line.substring(0, colon)
            var valueStart = colon + 1
            if (valueStart < line.length && line[valueStart] == ' ') {
                valueStart += 1
            }
            value = line.substring(valueStart)
        } else {
            field = line
            value = ""
        }
        when (field) {
            "data" -> appendData(value)
            "event" -> appendEventName(value)
            "id" -> if (!value.contains('\u0000')) {
                frameLastEventId = value
            }
            "retry" -> parseRetry(value)?.let { retry ->
                if (retry <= limits.maxRetryMillis) {
                    frameRetryMillis = retry
                }
            }
            else -> Unit
        }
    }

    private fun appendData(value: String) {
        val valueBytes = value.toByteArray(StandardCharsets.UTF_8).size
        val separatorBytes = if (hasData) 1 else 0
        val nextDataBytes = dataBytes + separatorBytes + valueBytes
        if (eventNameBytes > limits.maxEventBytes ||
            nextDataBytes > limits.maxEventBytes - eventNameBytes
        ) {
            discardFrame()
            return
        }
        if (hasData) dataBuffer.append('\n')
        dataBuffer.append(value)
        hasData = true
        dataBytes = nextDataBytes
    }

    private fun appendEventName(value: String) {
        val nextBytes = value.toByteArray(StandardCharsets.UTF_8).size
        if (dataBytes > limits.maxEventBytes ||
            nextBytes > limits.maxEventBytes - dataBytes
        ) {
            discardFrame()
            return
        }
        eventName = value
        eventNameBytes = nextBytes
    }

    private fun parseRetry(value: String): Int? {
        if (value.isEmpty() || value.any { it !in '0'..'9' }) return null
        val parsed = value.toLongOrNull() ?: return null
        if (parsed < 0L || parsed > Int.MAX_VALUE.toLong()) return null
        return parsed.toInt()
    }

    private fun dispatch(): ServerSentEvent? {
        if (frameDiscarded) {
            clearFrame()
            return null
        }
        val event = if (hasData) {
            val payload = dataBuffer.toString()
            ServerSentEvent(
                event = eventName?.takeIf { it.isNotEmpty() }
                    ?: ServerSentEvent.DEFAULT_EVENT_TYPE,
                data = payload,
                lastEventId = frameLastEventId,
                retryMillis = frameRetryMillis ?: retryMillis
            )
        } else {
            null
        }
        lastEventId = frameLastEventId
        frameRetryMillis?.let { retryMillis = it }
        clearFrame()
        return event
    }

    private fun discardFrame() {
        frameDiscarded = true
        eventName = null
        eventNameBytes = 0
        dataBuffer.setLength(0)
        dataBytes = 0
        hasData = false
        frameLastEventId = lastEventId
        frameRetryMillis = null
    }

    private fun clearFrame() {
        frameDiscarded = false
        eventName = null
        eventNameBytes = 0
        dataBuffer.setLength(0)
        dataBytes = 0
        hasData = false
        frameLastEventId = lastEventId
        frameRetryMillis = null
    }

    private fun decodeUtf8(bytes: ByteArray): String? {
        if (bytes.isEmpty()) return ""
        return try {
            StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (_: CharacterCodingException) {
            null
        }
    }

    private companion object {
        const val LF = 0x0A
        const val CR = 0x0D
    }
}
