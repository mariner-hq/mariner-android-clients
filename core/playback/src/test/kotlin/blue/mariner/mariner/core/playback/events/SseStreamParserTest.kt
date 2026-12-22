package blue.mariner.mariner.core.playback.events

import java.nio.charset.StandardCharsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SseStreamParserTest {
    @Test
    fun `parses default message frame and named event with raw data`() {
        val parser = SseStreamParser()
        val message = parser.consume("data: hello\n\n")
        assertEquals(1, message.size)
        assertEquals("message", message[0].event)
        assertEquals("hello", message[0].data)
        assertEquals("", message[0].lastEventId)
        assertNull(message[0].retryMillis)

        val named = parser.consume("event: party.chat\ndata: {\"a\":1}\n\n")
        assertEquals(1, named.size)
        assertEquals("party.chat", named[0].event)
        assertEquals("{\"a\":1}", named[0].data)
    }

    @Test
    fun `joins multiline data with newline and removes the trailing one`() {
        val parser = SseStreamParser()
        val events = parser.consume(
            "data: line1\ndata: line2\ndata:\n\n"
        )
        assertEquals(1, events.size)
        assertEquals("line1\nline2\n", events[0].data)

        val empty = parser.consume("data:\n\n")
        assertEquals(1, empty.size)
        assertEquals("", empty[0].data)
    }

    @Test
    fun `ignores comments and heartbeat comment frames`() {
        val parser = SseStreamParser()
        assertTrue(parser.consume(": keepalive\n\n").isEmpty())
        assertTrue(parser.consume(": another comment\n").isEmpty())
        val events = parser.consume("data: after\ndata: comment\n\n")
        assertEquals(1, events.size)
        assertEquals("after\ncomment", events[0].data)
    }

    @Test
    fun `handles fields without colon unknown fields and one space stripping`() {
        val parser = SseStreamParser()
        val emptyData = parser.consume("data\n\n")
        assertEquals(1, emptyData.size)
        assertEquals("", emptyData[0].data)

        assertTrue(parser.consume("event\n\n").isEmpty())
        val eventReset = parser.consume("event: custom\nevent\ndata: x\n\n")
        assertEquals("message", eventReset[0].event)

        val spaced = parser.consume("data:  two\ndata:no-space\nunknown: ignored\n\n")
        assertEquals(1, spaced.size)
        assertEquals(" two\nno-space", spaced[0].data)
    }

    @Test
    fun `supports LF CRLF and lone CR line endings`() {
        val lf = SseStreamParser().consume("event: a\ndata: 1\n\n")
        val crlf = SseStreamParser().consume("event: a\r\ndata: 1\r\n\r\n")
        val cr = SseStreamParser().consume("event: a\rdata: 1\r\r")
        assertEquals(1, lf.size)
        assertEquals(lf[0], crlf[0])
        assertEquals(lf[0], cr[0])
    }

    @Test
    fun `handles every byte split including CRLF and multibyte UTF-8`() {
        val wire = "event: party.chat\r\ndata: h\u00E9llo \uD83D\uDE00\r\n" +
            "data: second\r\n\r\n"
        val bytes = wire.toByteArray(StandardCharsets.UTF_8)
        for (split in 0..bytes.size) {
            val parser = SseStreamParser()
            val events = ArrayList<ServerSentEvent>()
            events += parser.consume(bytes.copyOfRange(0, split))
            events += parser.consume(bytes.copyOfRange(split, bytes.size))
            assertEquals("split $split", 1, events.size)
            assertEquals("party.chat", events[0].event)
            assertEquals("h\u00E9llo \uD83D\uDE00\nsecond", events[0].data)
        }

        val byteParser = SseStreamParser()
        val events = ArrayList<ServerSentEvent>()
        for (byte in bytes) {
            byteParser.consume(byte)?.let(events::add)
        }
        assertEquals(1, events.size)
        assertEquals("h\u00E9llo \uD83D\uDE00\nsecond", events[0].data)
    }

    @Test
    fun `persists last event id across frames and clears on empty id`() {
        val parser = SseStreamParser()
        val first = parser.consume("id: 7\ndata: a\n\n")
        assertEquals("7", first[0].lastEventId)
        assertEquals("7", parser.lastEventId)

        val second = parser.consume("id: 8\ndata: b\n\n")
        assertEquals("8", second[0].lastEventId)

        val continuation = parser.consume("data: c\n\n")
        assertEquals("8", continuation[0].lastEventId)

        val cleared = parser.consume("id:\ndata: d\n\n")
        assertEquals("", cleared[0].lastEventId)
        assertEquals("", parser.lastEventId)

        val withNul = SseStreamParser().consume("id: 2\n\nid: bad\u0000id\ndata: e\n\n")
        assertEquals(1, withNul.size)
        assertEquals("2", withNul[0].lastEventId)

        val headerOnly = SseStreamParser()
        assertTrue(headerOnly.consume("id: 9\n\n").isEmpty())
        assertEquals("9", headerOnly.lastEventId)
    }

    @Test
    fun `parses retry milliseconds and ignores malformed or oversized values`() {
        val parser = SseStreamParser()
        val event = parser.consume("retry: 2500\ndata: a\n\n")
        assertEquals(1, event.size)
        assertEquals(2500, event[0].retryMillis)
        assertEquals(2500, parser.retryMillis)

        val continued = parser.consume("data: b\n\n")
        assertEquals(2500, continued[0].retryMillis)

        assertTrue(parser.consume("retry: 3s\ndata: c\n\n").isNotEmpty())
        assertEquals(2500, parser.retryMillis)
        parser.consume("retry: -10\ndata: d\n\n")
        assertEquals(2500, parser.retryMillis)
        parser.consume("retry:\ndata: e\n\n")
        assertEquals(2500, parser.retryMillis)
        parser.consume("retry: 999999999999\ndata: f\n\n")
        assertEquals(2500, parser.retryMillis)

        val zero = SseStreamParser().consume("retry: 0\ndata: z\n\n")
        assertEquals(0, zero[0].retryMillis)

        val capped = SseStreamParser(SseLimits(maxRetryMillis = 1000))
        capped.consume("retry: 1001\ndata: a\n\n")
        assertNull(capped.retryMillis)
    }

    @Test
    fun `drops incomplete frame on finish but preserves reconnect state and recovers`() {
        val parser = SseStreamParser()
        parser.consume("id: 12\nretry: 4000\n\n")
        parser.consume("data: partial")
        parser.finish()
        assertEquals("12", parser.lastEventId)
        assertEquals(4000, parser.retryMillis)

        val events = parser.consume("data: next\n\n")
        assertEquals(1, events.size)
        assertEquals("next", events[0].data)
        assertEquals("12", events[0].lastEventId)

        parser.consume("data: incomplete\n")
        parser.finish()
        val after = parser.consume("data: fresh\n\n")
        assertEquals("fresh", after[0].data)
    }

    @Test
    fun `reset clears parser buffers and reconnect state for cancellation`() {
        val parser = SseStreamParser()
        parser.consume("id: 5\nretry: 1000\ndata: partial")
        parser.reset()
        assertEquals("", parser.lastEventId)
        assertNull(parser.retryMillis)
        val events = parser.consume("data: clean\n\n")
        assertEquals(1, events.size)
        assertEquals("clean", events[0].data)
        assertEquals("", events[0].lastEventId)
    }

    @Test
    fun `oversized line discards frame atomically and recovers on next frame`() {
        val parser = SseStreamParser(SseLimits(maxLineBytes = 12, maxEventBytes = 64))
        assertTrue(parser.consume("id: bad\nretry: 999\ndata: 1234567890").isEmpty())
        assertTrue(parser.consume("data: still-discarded\n\n").isEmpty())
        assertEquals("", parser.lastEventId)
        assertNull(parser.retryMillis)

        val events = parser.consume("data: ok\n\n")
        assertEquals(1, events.size)
        assertEquals("ok", events[0].data)
    }

    @Test
    fun `oversized event data and event name are discarded and next frame starts clean`() {
        val parser = SseStreamParser(SseLimits(maxLineBytes = 1024, maxEventBytes = 16))
        val discarded = parser.consume(
            "id: 3\nretry: 200\ndata: 1234567890\ndata: 1234567890\n\n"
        )
        assertTrue(discarded.isEmpty())
        assertEquals("", parser.lastEventId)
        assertNull(parser.retryMillis)

        val next = parser.consume("data: ok\n\n")
        assertEquals(1, next.size)
        assertEquals("ok", next[0].data)
    }

    @Test
    fun `invalid UTF-8 discards frame and malformed frames do not break the stream`() {
        val parser = SseStreamParser()
        val invalid = byteArrayOf(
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
        assertTrue(parser.consume(invalid).isEmpty())
        val events = parser.consume("data: recovered\n\n")
        assertEquals(1, events.size)
        assertEquals("recovered", events[0].data)
    }

    @Test
    fun `maps raw SSE frames to typed party and viewer envelopes`() {
        val partyRaw = SseStreamParser().consume(
            "event: party.chat\nid: 4\nretry: 2500\ndata: {\"event\":\"party.chat\"}\n\n"
        ).single()
        val partyEnvelope = PartyEventEnvelope.from(partyRaw)
        assertEquals(PartyEventName.Chat, partyEnvelope.name)
        assertEquals("party.chat", partyEnvelope.wireName)
        assertEquals("{\"event\":\"party.chat\"}", partyEnvelope.rawData)
        assertEquals("4", partyEnvelope.lastEventId)
        assertEquals(2500, partyEnvelope.retryMillis)

        val viewerRaw = SseStreamParser().consume(
            "event: party.created\ndata: {\"party_id\":\"p1\"}\n\n"
        ).single()
        val viewerEnvelope = ViewerEventEnvelope.from(viewerRaw)
        assertEquals(ViewerEventName.PartyCreated, viewerEnvelope.name)
        assertEquals("{\"party_id\":\"p1\"}", viewerEnvelope.rawData)

        val errorEnvelope = ViewerEventEnvelope.from(
            SseStreamParser().consume("event: error\ndata: lagged\n\n").single()
        )
        assertNull(errorEnvelope.name)
        assertTrue(errorEnvelope.isStreamError)

        val unknown = PartyEventEnvelope.from(
            SseStreamParser().consume("event: future.event\ndata: raw\n\n").single()
        )
        assertNull(unknown.name)
        assertEquals("future.event", unknown.wireName)
        assertEquals("raw", unknown.rawData)
        assertEquals(22, ViewerEventName.entries.size)
        assertEquals(5, PartyEventName.entries.size)
    }
}
