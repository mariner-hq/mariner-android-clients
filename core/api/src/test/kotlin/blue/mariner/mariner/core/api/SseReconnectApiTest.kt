package blue.mariner.mariner.core.api

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import mockwebserver3.MockResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SseReconnectApiTest {
    @Test
    fun `events honors 503 retry after and reports the reconnect delay`() = apiTest {
        server.enqueue(
            MockResponse.Builder()
                .code(503)
                .addHeader("Content-Type", "application/json")
                .addHeader("Retry-After", "1")
                .body(
                    """{"code":"service_unavailable","message":"too many concurrent event streams; retry in 1s"}"""
                )
                .build()
        )
        val config = fastStreamConfig(maxReconnectAttempts = 2, initialBackoffMillis = 10)

        val retry = client.events(config).first { it is SseStreamEvent.Reconnecting }
            as SseStreamEvent.Reconnecting

        assertEquals(1, retry.attempt)
        assertEquals(1_000L, retry.retryAfterMillis)
        assertEquals(1_000L, retry.delayMillis)
        assertEquals(
            MarinerError.Server(
                503,
                "too many concurrent event streams; retry in 1s",
                "service_unavailable",
                retryAfterSeconds = 1
            ),
            retry.error
        )
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `events reconnects after transient 503 and emits connected and frames`() = apiTest {
        server.enqueue(
            MockResponse.Builder()
                .code(503)
                .addHeader("Content-Type", "application/json")
                .addHeader("Retry-After", "1")
                .body("""{"code":"service_unavailable","message":"busy"}""")
                .build()
        )
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "text/event-stream")
                .body(
                    ": heartbeat\n\nevent: scan.started\ndata: {\"event\":\"scan.started\"}\n\n"
                )
                .build()
        )
        val config = fastStreamConfig(maxReconnectAttempts = 2, initialBackoffMillis = 10)

        val events = client.events(config).take(4).toList()

        val retry = events[0] as SseStreamEvent.Reconnecting
        assertEquals(1, retry.attempt)
        assertEquals(1_000L, retry.retryAfterMillis)
        assertEquals(1_000L, retry.delayMillis)
        assertEquals(
            MarinerError.Server(
                503,
                "busy",
                "service_unavailable",
                retryAfterSeconds = 1
            ),
            retry.error
        )
        assertEquals(SseStreamEvent.Connected(reconnected = false), events[1])
        assertEquals(SseStreamEvent.Heartbeat("heartbeat"), events[2])
        val frame = (events[3] as SseStreamEvent.Frame).frame
        assertEquals("scan.started", frame.event)

        val requests = List(2) { server.takeRequest() }
        assertEquals("/api/v1/events", requests[0].target)
        assertEquals("/api/v1/events", requests[1].target)
        assertEquals("Bearer session-token", requests[1].headers["Authorization"])
        assertEquals("device-token", requests[1].headers["X-Mariner-Device"])
        assertEquals("fr-CA", requests[1].headers["Accept-Language"])
        assertEquals("text/event-stream", requests[1].headers["Accept"])
    }

    @Test
    fun `transient failures retry with bounded backoff then throw the last error`() = apiTest {
        repeat(3) {
            server.enqueue(
                MockResponse.Builder()
                    .code(503)
                    .addHeader("Content-Type", "application/json")
                    .body("""{"code":"service_unavailable","message":"busy"}""")
                    .build()
            )
        }
        val config = fastStreamConfig(maxReconnectAttempts = 2, initialBackoffMillis = 1)

        val events = mutableListOf<SseStreamEvent>()
        val error = runCatching {
            client.events(config).toList(events)
        }.exceptionOrNull()

        assertEquals(
            MarinerError.Server(503, "busy", "service_unavailable"),
            error
        )
        assertEquals(3, server.requestCount)
        val retries = events.filterIsInstance<SseStreamEvent.Reconnecting>()
        assertEquals(2, retries.size)
        assertEquals(listOf(1, 2), retries.map { it.attempt })
        assertEquals(listOf(1L, 2L), retries.map { it.delayMillis })
    }

    @Test
    fun `clean server close reconnects and honors the retry field`() = apiTest {
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "text/event-stream")
                .body(
                    "retry: 7\nevent: party.live\ndata: {\"event\":\"party.live\"}\n\n"
                )
                .build()
        )
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "text/event-stream")
                .body("")
                .build()
        )
        val config = fastStreamConfig(maxReconnectAttempts = 1, initialBackoffMillis = 1)

        val events = client.partyEvents("party-1", config).toList()

        assertEquals(2, server.requestCount)
        assertEquals(SseStreamEvent.Connected(reconnected = false), events[0])
        val frame = (events[1] as SseStreamEvent.Frame).frame
        assertEquals("party.live", frame.event)
        assertEquals(7L, frame.retryMillis)
        val retry = events[2] as SseStreamEvent.Reconnecting
        assertEquals(1, retry.attempt)
        assertEquals(7L, retry.delayMillis)
        assertNull(retry.error)
        assertEquals(SseStreamEvent.Connected(reconnected = true), events[3])
        assertEquals(SseStreamEvent.Closed, events[4])
    }

    @Test
    fun `reconnect attempts send Last-Event-ID and standalone retry controls delay`() = apiTest {
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "text/event-stream")
                .body("retry: 15\nid: 42\n\ndata: first\n\n")
                .build()
        )
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "text/event-stream")
                .body("event: second\ndata: two\n\n")
                .build()
        )
        val config = fastStreamConfig(maxReconnectAttempts = 1, initialBackoffMillis = 1)

        val events = client.events(config).take(5).toList()

        assertEquals(SseStreamEvent.Connected(reconnected = false), events[0])
        val first = (events[1] as SseStreamEvent.Frame).frame
        assertEquals("first", first.data)
        assertEquals("42", first.id)
        val retry = events[2] as SseStreamEvent.Reconnecting
        assertEquals(15L, retry.delayMillis)
        assertEquals(SseStreamEvent.Connected(reconnected = true), events[3])
        val second = (events[4] as SseStreamEvent.Frame).frame
        assertEquals("two", second.data)
        assertEquals("42", second.id)

        val firstRequest = server.takeRequest()
        assertNull(firstRequest.headers["Last-Event-ID"])
        val secondRequest = server.takeRequest()
        assertEquals("42", secondRequest.headers["Last-Event-ID"])
    }

    @Test
    fun `initial config last event id seeds reconnect header`() = apiTest {
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "text/event-stream")
                .body("data: resumed\n\n")
                .build()
        )
        val config = fastStreamConfig(maxReconnectAttempts = 0).copy(lastEventId = "99")
        val events = client.events(config).toList()
        val frame = events.filterIsInstance<SseStreamEvent.Frame>().single().frame
        assertEquals("resumed", frame.data)
        assertEquals("99", frame.id)
        assertEquals("99", server.takeRequest().headers["Last-Event-ID"])
    }

    @Test
    fun `stream config rejects invalid caps and computes capped exponential backoff`() {
        assertTrue(runCatching { SseStreamConfig(maxReconnectAttempts = -1) }.isFailure)
        assertTrue(
            runCatching { SseStreamConfig(initialBackoffMillis = 5, maxBackoffMillis = 4) }
                .isFailure
        )
        assertTrue(runCatching { SseStreamConfig(maxLineBytes = 0) }.isFailure)
        assertTrue(runCatching { SseStreamConfig(maxFrameBytes = 0) }.isFailure)
        val config = SseStreamConfig(
            maxReconnectAttempts = 3,
            initialBackoffMillis = 100,
            maxBackoffMillis = 250
        )
        assertEquals(100L, config.backoffMillis(1))
        assertEquals(200L, config.backoffMillis(2))
        assertEquals(250L, config.backoffMillis(3))
        assertEquals(250L, config.backoffMillis(10))
    }
}
