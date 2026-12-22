package blue.mariner.mariner.core.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SseFrameParserTest {
    @Test
    fun `parses event id retry data multiline comments and unknown fields`() {
        val outputs = parse(
            ": keep-alive\n\n" +
                "event: party.updated\n" +
                "id: 7\n" +
                "retry: 1500\n" +
                "data: {\"a\":1}\n" +
                "data: {\"b\":2}\n" +
                "unknown: ignored\n" +
                "\n" +
                "data: plain\n\n" +
                "event:\n" +
                "data:\n\n" +
                ":\n\n"
        )

        assertEquals(5, outputs.size)
        assertEquals(SseStreamEvent.Heartbeat("keep-alive"), outputs[0])
        val first = (outputs[1] as SseStreamEvent.Frame).frame
        assertEquals("party.updated", first.event)
        assertEquals("party.updated", first.type)
        assertEquals("{\"a\":1}\n{\"b\":2}", first.data)
        assertEquals("7", first.id)
        assertEquals(1500L, first.retryMillis)

        val second = (outputs[2] as SseStreamEvent.Frame).frame
        assertNull(second.event)
        assertEquals("message", second.type)
        assertEquals("plain", second.data)
        assertEquals("7", second.id)
        assertNull(second.retryMillis)

        val emptyData = (outputs[3] as SseStreamEvent.Frame).frame
        assertNull(emptyData.event)
        assertEquals("", emptyData.data)

        assertEquals(SseStreamEvent.Heartbeat(""), outputs[4])
    }

    @Test
    fun `handles crlf lf cr and arbitrary byte chunk splits`() {
        val body = "event: a\r\ndata: one\r\n\r\n" +
            "event: b\ndata: two\n\n" +
            "event: c\rdata: three\r\r" +
            ":\r\n\r\n"
        val outputs = parse(body, chunkSize = 1)

        assertEquals(4, outputs.size)
        assertEquals("one", (outputs[0] as SseStreamEvent.Frame).frame.data)
        assertEquals("a", (outputs[0] as SseStreamEvent.Frame).frame.event)
        assertEquals("two", (outputs[1] as SseStreamEvent.Frame).frame.data)
        assertEquals("three", (outputs[2] as SseStreamEvent.Frame).frame.data)
        assertEquals(SseStreamEvent.Heartbeat(""), outputs[3])
    }

    @Test
    fun `decodes utf8 split across chunk boundaries`() {
        val body = "event: chat\ndata: 🔥 café\n\n"
        val bytes = body.toByteArray(Charsets.UTF_8)
        val outputs = mutableListOf<SseStreamEvent>()
        val parser = SseFrameParser(maxLineBytes = 1024, maxFrameBytes = 1024)
        bytes.forEach { byte ->
            parser.feed(byteArrayOf(byte)) { event -> outputs.add(event) }
        }
        parser.finish()

        val frame = (outputs.single() as SseStreamEvent.Frame).frame
        assertEquals("🔥 café", frame.data)
    }

    @Test
    fun `ignores invalid retry and nul ids and discards incomplete eof frames`() {
        val body = "retry: 12x\nid: bad\u0000id\ndata: a\n\n" +
            "retry: 25\nid:\ndata: b\n\n" +
            "event: tail\ndata: incomplete"
        val outputs = parse(body)

        assertEquals(2, outputs.size)
        val first = (outputs[0] as SseStreamEvent.Frame).frame
        assertEquals("a", first.data)
        assertNull(first.id)
        assertNull(first.retryMillis)

        val second = (outputs[1] as SseStreamEvent.Frame).frame
        assertEquals("b", second.data)
        assertEquals("", second.id)
        assertEquals(25L, second.retryMillis)
    }

    @Test
    fun `standalone id and retry fields commit on dispatch and persist`() {
        val parser = SseFrameParser(maxLineBytes = 1024, maxFrameBytes = 1024)
        val outputs = mutableListOf<SseStreamEvent>()
        parser.feed("id: 9\nretry: 4000\n\n".toByteArray()) { outputs.add(it) }
        assertEquals(0, outputs.size)
        assertEquals("9", parser.lastEventId)
        assertEquals(4000L, parser.retryMillis)

        parser.feed("data: after\n\n".toByteArray()) { outputs.add(it) }
        val frame = (outputs.single() as SseStreamEvent.Frame).frame
        assertEquals("after", frame.data)
        assertEquals("9", frame.id)
        assertNull(frame.retryMillis)
    }

    @Test
    fun `bounded retry ignores oversized and malformed values`() {
        val parser = SseFrameParser(
            maxLineBytes = 1024,
            maxFrameBytes = 1024,
            maxRetryMillis = 1000
        )
        val outputs = mutableListOf<SseStreamEvent>()
        parser.feed("retry: 1001\ndata: a\n\n".toByteArray()) { outputs.add(it) }
        assertNull(parser.retryMillis)
        assertNull((outputs.single() as SseStreamEvent.Frame).frame.retryMillis)

        outputs.clear()
        parser.feed("retry: 1000\ndata: b\n\n".toByteArray()) { outputs.add(it) }
        assertEquals(1000L, parser.retryMillis)
        assertEquals(1000L, (outputs.single() as SseStreamEvent.Frame).frame.retryMillis)

        outputs.clear()
        parser.feed("retry: 999999999999999999999\ndata: c\n\n".toByteArray()) {
            outputs.add(it)
        }
        assertEquals(1000L, parser.retryMillis)
        assertNull((outputs.single() as SseStreamEvent.Frame).frame.retryMillis)
    }

    @Test
    fun `oversized line and frame are discarded atomically and next frame recovers`() {
        val lineOutputs = parse(
            "id: 1\nretry: 50\ndata: 123456789\n\ndata: ok\n\n",
            maxLineBytes = 10,
            maxFrameBytes = 100
        )
        assertEquals(1, lineOutputs.size)
        val afterLine = (lineOutputs.single() as SseStreamEvent.Frame).frame
        assertEquals("ok", afterLine.data)
        assertNull(afterLine.id)
        assertNull(afterLine.retryMillis)

        val frameOutputs = parse(
            "id: 2\nretry: 60\ndata: 123456\ndata: 789\n\nid: 3\ndata: ok\n\n",
            maxLineBytes = 100,
            maxFrameBytes = 8
        )
        assertEquals(1, frameOutputs.size)
        val afterFrame = (frameOutputs.single() as SseStreamEvent.Frame).frame
        assertEquals("ok", afterFrame.data)
        assertEquals("3", afterFrame.id)
    }

    @Test
    fun `oversized event name counts toward frame cap and is discarded`() {
        val outputs = parse(
            "event: very-long-event-name\ndata: ok\n\ndata: ok\n\n",
            maxLineBytes = 1024,
            maxFrameBytes = 8
        )
        assertEquals(1, outputs.size)
        assertNull((outputs.single() as SseStreamEvent.Frame).frame.event)
        assertEquals("ok", (outputs.single() as SseStreamEvent.Frame).frame.data)
    }

    @Test
    fun `invalid utf8 discards only that frame and keeps streaming`() {
        val parser = SseFrameParser(maxLineBytes = 1024, maxFrameBytes = 1024)
        val outputs = mutableListOf<SseStreamEvent>()
        val invalid = byteArrayOf(
            'i'.code.toByte(),
            'd'.code.toByte(),
            ':'.code.toByte(),
            ' '.code.toByte(),
            '9'.code.toByte(),
            '\n'.code.toByte(),
            'd'.code.toByte(),
            'a'.code.toByte(),
            't'.code.toByte(),
            'a'.code.toByte(),
            ':'.code.toByte(),
            ' '.code.toByte(),
            0xFF.toByte(),
            '\n'.code.toByte(),
            '\n'.code.toByte()
        )
        parser.feed(invalid) { outputs.add(it) }
        assertEquals(0, outputs.size)
        assertEquals("", parser.lastEventId)

        parser.feed("data: recovered\n\n".toByteArray()) { outputs.add(it) }
        val frame = (outputs.single() as SseStreamEvent.Frame).frame
        assertEquals("recovered", frame.data)
        assertNull(frame.id)
    }

    @Test
    fun `parses retry after delta seconds and bounded http date values`() {
        assertEquals(0L, parseRetryAfterMillis("0"))
        assertEquals(5_000L, parseRetryAfterMillis(" 5 "))
        assertEquals(
            MAX_RETRY_AFTER_SECONDS * 1_000L,
            parseRetryAfterMillis("999999999999999999999")
        )
        assertNull(parseRetryAfterMillis(""))
        assertNull(parseRetryAfterMillis("abc"))
        assertNull(parseRetryAfterMillis("-1"))
        assertNull(parseRetryAfterMillis(null))

        val now = 1_442_148_000_000L
        val date = "Sun, 13 Sep 2015 12:40:05 GMT"
        assertEquals(5_000L, parseRetryAfterMillis(date, now))
        assertEquals(0L, parseRetryAfterMillis(date, now + 60_000L))
        assertEquals(
            MAX_RETRY_AFTER_SECONDS * 1_000L,
            parseRetryAfterMillis(date, now - 86_400_000L)
        )
        assertNull(parseRetryAfterMillis("not a date", now))
    }

    private fun parse(
        body: String,
        chunkSize: Int = 4096,
        maxLineBytes: Int = 4096,
        maxFrameBytes: Int = 8192
    ): List<SseStreamEvent> {
        val parser = SseFrameParser(maxLineBytes, maxFrameBytes)
        val outputs = mutableListOf<SseStreamEvent>()
        val bytes = body.toByteArray(Charsets.UTF_8)
        var offset = 0
        while (offset < bytes.size) {
            val length = minOf(chunkSize, bytes.size - offset)
            parser.feed(bytes, offset, length) { event -> outputs.add(event) }
            offset += length
        }
        parser.finish()
        return outputs
    }
}
