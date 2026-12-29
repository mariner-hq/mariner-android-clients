package blue.mariner.mariner.core.api

import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SseStreamApiTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `events attaches scoped headers and streams frames comments and chunk splits`() = apiTest {
        val body = ": keep-alive\r\n\r\n" +
            "event: party.created\r\n" +
            "id: 1\r\n" +
            "data: {\"event\":\"party.created\",\"party_id\":\"party-1\"," +
            "\"state\":\"lobby\"}\r\n" +
            "\r\n" +
            "event: download.updated\n" +
            "data: {\"event\":\"download.updated\",\n" +
            "data: \"download_id\":\"download-1\",\"status\":\"ready\"}\n" +
            "\n"
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "text/event-stream; charset=utf-8")
                .chunkedBody(body, 11)
                .build()
        )

        val events = client.events().take(4).toList()

        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/api/v1/events", request.target)
        request.assertScopedHeaders()
        assertEquals("text/event-stream", request.headers["Accept"])

        assertEquals(SseStreamEvent.Connected(reconnected = false), events[0])
        assertEquals(SseStreamEvent.Heartbeat("keep-alive"), events[1])
        val first = (events[2] as SseStreamEvent.Frame).frame
        assertEquals("party.created", first.event)
        assertEquals("1", first.id)
        val presence = MarinerJson.decodeFromString<PartyPresenceEvent>(first.data)
        assertEquals("party-1", presence.partyId)
        assertEquals("lobby", presence.state)

        val second = (events[3] as SseStreamEvent.Frame).frame
        assertEquals("download.updated", second.event)
        assertEquals("1", second.id)
        val payload = json.parseToJsonElement(second.data).jsonObject
        assertEquals("download-1", payload.getValue("download_id").jsonPrimitive.content)
        assertEquals("ready", payload.getValue("status").jsonPrimitive.content)
    }

    @Test
    fun `party events escapes the party id and decodes chat and ended frames`() = apiTest {
        val body = "event: party.chat\n" +
            "data: {\"event\":\"party.chat\",\"message\":{\"id\":7,\"kind\":\"text\"," +
            "\"user_id\":\"user-1\",\"display_name\":\"Alex\",\"avatar_key\":\"1\"," +
            "\"body\":\"Hello there\"}}\n\n" +
            "event: party.ended\n" +
            "data: {\"event\":\"party.ended\",\"reason\":\"stream_failed\"}\n\n"
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "text/event-stream")
                .body(body)
                .build()
        )

        val events = client.partyEvents("party/1").take(3).toList()

        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/api/v1/parties/party%2F1/events", request.target)
        assertEquals("Bearer session-token", request.headers["Authorization"])
        assertEquals("text/event-stream", request.headers["Accept"])
        assertEquals(SseStreamEvent.Connected(reconnected = false), events[0])
        val chatFrame = (events[1] as SseStreamEvent.Frame).frame
        assertEquals("party.chat", chatFrame.event)
        val chat = MarinerJson.decodeFromString<PartyChatEvent>(chatFrame.data)
        assertEquals(7L, chat.message.id)
        assertEquals("Hello there", chat.message.body)
        val endedFrame = (events[2] as SseStreamEvent.Frame).frame
        assertEquals("party.ended", endedFrame.event)
        val ended = MarinerJson.decodeFromString<PartyEndedEvent>(endedFrame.data)
        assertEquals("stream_failed", ended.reason)
    }

    @Test
    fun `stream failures map to typed terminal errors without retrying`() = apiTest {
        server.enqueue(
            MockResponse.Builder()
                .code(401)
                .addHeader("Content-Type", "application/json")
                .body("""{"code":"unauthorized","message":"authentication required"}""")
                .build()
        )
        server.enqueue(
            MockResponse.Builder()
                .code(404)
                .addHeader("Content-Type", "application/json")
                .body("""{"code":"not_found","message":"party not found"}""")
                .build()
        )
        val config = fastStreamConfig()

        assertEquals(
            MarinerError.Unauthorized(),
            runCatching { client.events(config).toList() }.exceptionOrNull()
        )
        assertEquals(
            MarinerError.Server(404, "party not found", "not_found"),
            runCatching { client.partyEvents("party-1", config).toList() }
                .exceptionOrNull()
        )
        val first = server.takeRequest()
        assertEquals("/api/v1/events", first.target)
        val second = server.takeRequest()
        assertEquals("/api/v1/parties/party-1/events", second.target)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `cancelling collection cancels the call closes the response and does not reconnect`() =
        runTest {
            MockWebServer().use { server ->
                val closed = AtomicBoolean(false)
                server.enqueue(
                    MockResponse.Builder()
                        .code(200)
                        .addHeader("Content-Type", "text/event-stream")
                        .body("event: party.chat\ndata: {}\n\n")
                        .bodyDelay(5, TimeUnit.SECONDS)
                        .build()
                )
                server.start()
                val client = client(server, trackingClosed = closed)
                val connected = CompletableDeferred<Unit>()
                val events = mutableListOf<SseStreamEvent>()
                val job = launch(Dispatchers.Default) {
                    client.partyEvents("party-1", fastStreamConfig()).collect { event ->
                        events.add(event)
                        if (event is SseStreamEvent.Connected) connected.complete(Unit)
                    }
                }
                withContext(Dispatchers.Default) { connected.await() }
                withContext(Dispatchers.IO) {
                    assertNotNull(server.takeRequest(2, TimeUnit.SECONDS))
                }
                job.cancelAndJoin()

                assertTrue(closed.get())
                assertEquals(1, server.requestCount)
                assertFalse(events.any { it is SseStreamEvent.Reconnecting })
                assertTrue(job.isCancelled)
            }
        }

    @Test
    fun `normal completion closes the response body`() = runTest {
        MockWebServer().use { server ->
            val closed = AtomicBoolean(false)
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "text/event-stream")
                    .body("event: x\ndata: y\n\n")
                    .build()
            )
            server.start()
            val client = client(server, trackingClosed = closed)
            val config = fastStreamConfig(maxReconnectAttempts = 0)

            val events = client.events(config).toList()

            assertTrue(closed.get())
            assertEquals(3, events.size)
            assertEquals(SseStreamEvent.Closed, events.last())
        }
    }

    @Test
    fun `redirects strip credentials and locale outside the server scope`() = runTest {
        MockWebServer().use { allowed ->
            MockWebServer().use { other ->
                allowed.start()
                other.start()
                allowed.enqueue(
                    MockResponse.Builder()
                        .code(302)
                        .addHeader("Location", other.url("/stream").toString())
                        .build()
                )
                other.enqueue(
                    MockResponse.Builder()
                        .code(200)
                        .addHeader("Content-Type", "text/event-stream")
                        .body("event: party.created\ndata: {}\n\n")
                        .build()
                )
                val client = client(allowed, basePath = "/mariner/")

                val events = client.events().take(2).toList()

                assertTrue(events[1] is SseStreamEvent.Frame)
                val first = allowed.takeRequest()
                assertEquals("/mariner/api/v1/events", first.target)
                first.assertScopedHeaders()
                val second = other.takeRequest()
                assertEquals("/stream", second.target)
                second.assertNoScopedHeaders()
                assertEquals("text/event-stream", second.headers["Accept"])
            }
        }

        MockWebServer().use { server ->
            server.start()
            server.enqueue(
                MockResponse.Builder()
                    .code(302)
                    .addHeader("Location", server.url("/other/events").toString())
                    .build()
            )
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "text/event-stream")
                    .body("event: x\ndata: y\n\n")
                    .build()
            )
            val client = client(server, basePath = "/mariner/")

            client.events().take(2).toList()

            val first = server.takeRequest()
            assertEquals("/mariner/api/v1/events", first.target)
            assertEquals("Bearer session-token", first.headers["Authorization"])
            val second = server.takeRequest()
            assertEquals("/other/events", second.target)
            second.assertNoScopedHeaders()
        }
    }

    @Test
    fun `wrong content type is a terminal decoding error while malformed frames are discarded`() =
        apiTest {
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "application/json")
                    .body("{}")
                    .build()
            )
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "text/event-stream")
                    .body(
                        "id: 7\ndata: 12345678901234567890\n\n" +
                            "data: 123456789\n\n" +
                            "id: 8\ndata: ok\n\n"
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
            val config = fastStreamConfig(maxReconnectAttempts = 1).copy(
                maxLineBytes = 64,
                maxFrameBytes = 8
            )

            val contentTypeError = runCatching { client.events(config).toList() }
                .exceptionOrNull()
            assertTrue(
                "expected Decoding but was $contentTypeError",
                contentTypeError is MarinerError.Decoding
            )
            val events = client.events(config).toList()
            val frames = events.filterIsInstance<SseStreamEvent.Frame>().map { it.frame }
            assertEquals(1, frames.size)
            assertEquals("ok", frames.single().data)
            assertEquals("8", frames.single().id)
            assertEquals(SseStreamEvent.Closed, events.last())
            assertEquals(3, server.requestCount)
        }

    @Test
    fun `invalid utf8 frame is discarded without killing the stream`() = apiTest {
        val body = okio.Buffer()
            .writeUtf8("id: 1\ndata: bad-")
            .writeByte(0xFF)
            .writeUtf8("\n\n")
            .writeUtf8("data: clean\n\n")
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "text/event-stream")
                .body(body)
                .build()
        )
        val events = client.events(fastStreamConfig(maxReconnectAttempts = 0)).toList()

        val frames = events.filterIsInstance<SseStreamEvent.Frame>().map { it.frame }
        assertEquals(1, frames.size)
        assertEquals("clean", frames.single().data)
        assertNull(frames.single().id)
        assertEquals(SseStreamEvent.Closed, events.last())
    }

    @Test
    fun `comment keepalives survive a read timeout above the production floor and cancel closes`() =
        runTest {
            assertTrue(
                SseStreamConfig.DEFAULT_READ_TIMEOUT_MILLIS > 15_000L
            )
            MockWebServer().use { server ->
                val closed = AtomicBoolean(false)
                val body = ": keepalive\n\n".repeat(60)
                server.enqueue(
                    MockResponse.Builder()
                        .code(200)
                        .addHeader("Content-Type", "text/event-stream")
                        .body(body)
                        .throttleBody(1, 20, TimeUnit.MILLISECONDS)
                        .build()
                )
                server.start()
                val client = client(server, trackingClosed = closed)
                val config = fastStreamConfig(maxReconnectAttempts = 0).copy(
                    readTimeoutMillis = 200L
                )
                val heartbeats = java.util.concurrent.atomic.AtomicInteger()
                val ready = CompletableDeferred<Unit>()
                val job = launch(Dispatchers.Default) {
                    client.events(config).collect { event ->
                        if (event is SseStreamEvent.Heartbeat) {
                            if (heartbeats.incrementAndGet() >= 4) ready.complete(Unit)
                        }
                    }
                }
                withContext(Dispatchers.Default) { ready.await() }
                assertTrue(heartbeats.get() >= 4)
                job.cancelAndJoin()
                assertTrue(closed.get())
                assertEquals(1, server.requestCount)
            }
        }

    private fun client(
        server: MockWebServer,
        basePath: String = "/",
        trackingClosed: AtomicBoolean? = null
    ): MarinerApiClient {
        val httpClient = if (trackingClosed == null) {
            OkHttpClient()
        } else {
            OkHttpClient.Builder().addInterceptor(
                ClosingResponseInterceptor(trackingClosed)
            ).build()
        }
        return authenticatedClient(server.url(basePath).toString(), httpClient)
    }

    private class ClosingResponseInterceptor(private val closed: AtomicBoolean) : Interceptor {
        override fun intercept(chain: Interceptor.Chain): okhttp3.Response {
            val response = chain.proceed(chain.request())
            if (response.code != 200) return response
            return response.newBuilder()
                .body(TrackingResponseBody(response.body, closed))
                .build()
        }
    }
}
