package blue.mariner.mariner.core.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
    fun `rejects lines and frames beyond the configured caps`() {
        val lineParser = SseFrameParser(maxLineBytes = 5, maxFrameBytes = 100)
        val lineError = runCatching {
            lineParser.feed("data: 123456\n".toByteArray()) { }
        }.exceptionOrNull()
        assertTrue("expected protocol error but was $lineError", lineError is SseProtocolException)

        val frameParser = SseFrameParser(maxLineBytes = 100, maxFrameBytes = 5)
        val frameError = runCatching {
            frameParser.feed("data: 123456\n\n".toByteArray()) { }
        }.exceptionOrNull()
        assertTrue(
            "expected protocol error but was $frameError",
            frameError is SseProtocolException
        )

        val okParser = SseFrameParser(maxLineBytes = 100, maxFrameBytes = 5)
        val okEvents = mutableListOf<SseStreamEvent>()
        okParser.feed("data: 12345\n\n".toByteArray()) { event -> okEvents.add(event) }
        assertEquals(1, okEvents.size)
    }

    @Test
    fun `parses retry after seconds and ignores invalid values`() {
        assertEquals(0L, parseRetryAfterMillis("0"))
        assertEquals(5_000L, parseRetryAfterMillis(" 5 "))
        assertNull(parseRetryAfterMillis(""))
        assertNull(parseRetryAfterMillis("abc"))
        assertNull(parseRetryAfterMillis("-1"))
        assertNull(parseRetryAfterMillis(null))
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
