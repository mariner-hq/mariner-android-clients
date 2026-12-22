package blue.mariner.mariner.core.api

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/**
 * Incremental, bounded-memory SSE parser.
 *
 * Accepts arbitrary byte chunk boundaries and CRLF, LF or CR line endings.
 * Lines are decoded strictly as UTF-8 after a complete line arrives, so split
 * UTF-8 sequences stay intact. Field parsing follows the EventSource rules:
 * comments emit [SseStreamEvent.Heartbeat], `data` lines join with newlines,
 * `event` empty resets to the default message type, `id` persists across
 * frames unless it contains NUL, and only bounded all-digit `retry` values
 * apply. `id` and `retry` updates commit on dispatch even without `data`.
 * A blank line dispatches a frame only when at least one `data` line was
 * seen; incomplete frames at EOF are discarded while committed retrieval
 * state (`lastEventId`, `retryMillis`) is preserved.
 *
 * Oversized lines or frames and invalid UTF-8 discard the current frame
 * atomically (including its pending id and retry changes) and continue with
 * the next blank-line frame without failing the stream.
 */
internal class SseFrameParser(
    private val maxLineBytes: Int,
    private val maxFrameBytes: Int,
    private val maxRetryMillis: Long = SseStreamConfig.DEFAULT_MAX_RETRY_MILLIS,
    initialLastEventId: String = ""
) {
    private val line = ByteArrayOutputStream()
    private var lineOverflowed = false
    private var frameDiscarded = false
    private val data = StringBuilder()
    private var dataBytes = 0
    private var hasData = false
    private var eventType: String? = null
    private var eventNameBytes = 0
    private var committedLastEventId: String? =
        initialLastEventId.takeIf { it.isNotEmpty() }
    private var frameId: String? = committedLastEventId
    private var frameRetryMillis: Long? = null
    private var pendingCarriageReturn = false

    /** Last committed EventSource last-event-id string (empty when unset). */
    val lastEventId: String
        get() = committedLastEventId.orEmpty()

    /** Last committed reconnection time in milliseconds, if supplied. */
    var retryMillis: Long? = null
        private set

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
                    appendLineByte(byte)
                }
            }
        }
    }

    fun finish() {
        // An incomplete frame at EOF is not dispatched by the SSE rules.
        line.reset()
        lineOverflowed = false
        resetFrame()
        pendingCarriageReturn = false
    }

    private fun appendLineByte(byte: Int) {
        if (lineOverflowed) return
        if (line.size() >= maxLineBytes) {
            line.reset()
            lineOverflowed = true
            discardFrame()
            return
        }
        line.write(byte)
    }

    private fun finishLine(onEvent: (SseStreamEvent) -> Unit) {
        val overflowed = lineOverflowed
        lineOverflowed = false
        val bytes = line.toByteArray()
        line.reset()
        if (overflowed) return
        val text = decodeUtf8(bytes)
        if (text == null) {
            discardFrame()
            return
        }
        if (frameDiscarded) {
            if (text.isEmpty()) {
                resetFrame()
            }
            return
        }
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
            "event" -> appendEventName(value)
            "data" -> appendData(value)
            "id" -> if (!value.contains('\u0000')) frameId = value
            "retry" -> parseRetry(value)?.let { frameRetryMillis = it }
        }
    }

    private fun appendData(value: String) {
        if (frameDiscarded) return
        val valueBytes = value.toByteArray(Charsets.UTF_8).size
        val separatorBytes = if (hasData) 1 else 0
        val nextDataBytes = dataBytes + separatorBytes + valueBytes
        if (eventNameBytes > maxFrameBytes ||
            nextDataBytes > maxFrameBytes - eventNameBytes
        ) {
            discardFrame()
            return
        }
        if (hasData) data.append('\n')
        data.append(value)
        dataBytes = nextDataBytes
        hasData = true
    }

    private fun appendEventName(value: String) {
        if (frameDiscarded) return
        val nextBytes = value.toByteArray(Charsets.UTF_8).size
        if (dataBytes > maxFrameBytes ||
            nextBytes > maxFrameBytes - dataBytes
        ) {
            discardFrame()
            return
        }
        eventType = value.ifEmpty { null }
        eventNameBytes = nextBytes
    }

    private fun parseRetry(value: String): Long? {
        if (value.isEmpty() || value.any { it !in '0'..'9' }) return null
        val parsed = value.toLongOrNull() ?: return null
        if (parsed < 0L || parsed > maxRetryMillis) return null
        return parsed
    }

    private fun dispatch(onEvent: (SseStreamEvent) -> Unit) {
        if (frameDiscarded) {
            resetFrame()
            return
        }
        val pendingRetry = frameRetryMillis
        committedLastEventId = frameId
        if (pendingRetry != null) retryMillis = pendingRetry
        if (hasData) {
            onEvent(
                SseStreamEvent.Frame(
                    SseFrame(
                        data = data.toString(),
                        event = eventType,
                        id = committedLastEventId,
                        retryMillis = pendingRetry
                    )
                )
            )
        }
        resetFrame()
    }

    private fun discardFrame() {
        frameDiscarded = true
        data.setLength(0)
        dataBytes = 0
        hasData = false
        eventType = null
        eventNameBytes = 0
        frameId = committedLastEventId
        frameRetryMillis = null
    }

    private fun resetFrame() {
        frameDiscarded = false
        data.setLength(0)
        dataBytes = 0
        hasData = false
        eventType = null
        eventNameBytes = 0
        frameId = committedLastEventId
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
        const val LINE_FEED = 0x0A
        const val CARRIAGE_RETURN = 0x0D
    }
}
