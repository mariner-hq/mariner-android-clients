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
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import okio.BufferedSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SseStreamApiTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `events attaches scoped headers and streams frames comments and chunk splits`() = runTest {
        MockWebServer().use { server ->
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
            server.start()
            val client = client(server)

            val events = client.events().take(4).toList()

            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/api/v1/events", request.target)
            assertEquals("Bearer session-token", request.headers["Authorization"])
            assertEquals("device-token", request.headers["X-Mariner-Device"])
            assertEquals("fr-CA", request.headers["Accept-Language"])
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
    }

    @Test
    fun `party events escapes the party id and decodes chat and ended frames`() = runTest {
        MockWebServer().use { server ->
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
            server.start()
            val client = client(server)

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
    }

    @Test
    fun `stream failures map to typed terminal errors without retrying`() = runTest {
        MockWebServer().use { server ->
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
            server.start()
            val client = client(server)
            val config = fastConfig()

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
    }

    @Test
    fun `events honors 503 retry after and reports the reconnect delay`() = runTest {
        MockWebServer().use { server ->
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
            server.start()
            val client = client(server)
            val config = fastConfig(maxReconnectAttempts = 2, initialBackoffMillis = 10)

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
    }

    @Test
    fun `events reconnects after transient 503 and emits connected and frames`() = runTest {
        MockWebServer().use { server ->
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
            server.start()
            val client = client(server)
            val config = fastConfig(maxReconnectAttempts = 2, initialBackoffMillis = 10)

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
    }

    @Test
    fun `transient failures retry with bounded backoff then throw the last error`() = runTest {
        MockWebServer().use { server ->
            repeat(3) {
                server.enqueue(
                    MockResponse.Builder()
                        .code(503)
                        .addHeader("Content-Type", "application/json")
                        .body("""{"code":"service_unavailable","message":"busy"}""")
                        .build()
                )
            }
            server.start()
            val client = client(server)
            val config = fastConfig(maxReconnectAttempts = 2, initialBackoffMillis = 1)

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
    }

    @Test
    fun `clean server close reconnects and honors the retry field`() = runTest {
        MockWebServer().use { server ->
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
            server.start()
            val client = client(server)
            val config = fastConfig(maxReconnectAttempts = 1, initialBackoffMillis = 1)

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
                    client.partyEvents("party-1", fastConfig()).collect { event ->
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
            val config = fastConfig(maxReconnectAttempts = 0)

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
                assertEquals("Bearer session-token", first.headers["Authorization"])
                assertEquals("device-token", first.headers["X-Mariner-Device"])
                assertEquals("fr-CA", first.headers["Accept-Language"])
                val second = other.takeRequest()
                assertEquals("/stream", second.target)
                assertNull(second.headers["Authorization"])
                assertNull(second.headers["X-Mariner-Device"])
                assertNull(second.headers["Accept-Language"])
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
            assertNull(second.headers["Authorization"])
            assertNull(second.headers["X-Mariner-Device"])
            assertNull(second.headers["Accept-Language"])
        }
    }

    @Test
    fun `wrong content type is a terminal decoding error while malformed frames are discarded`() =
        runTest {
            MockWebServer().use { server ->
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
                server.start()
                val client = client(server)
                val config = fastConfig(maxReconnectAttempts = 1).copy(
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
        }

    @Test
    fun `invalid utf8 frame is discarded without killing the stream`() = runTest {
        MockWebServer().use { server ->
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
            server.start()
            val client = client(server)
            val events = client.events(fastConfig(maxReconnectAttempts = 0)).toList()

            val frames = events.filterIsInstance<SseStreamEvent.Frame>().map { it.frame }
            assertEquals(1, frames.size)
            assertEquals("clean", frames.single().data)
            assertNull(frames.single().id)
            assertEquals(SseStreamEvent.Closed, events.last())
        }
    }

    @Test
    fun `reconnect attempts send Last-Event-ID and standalone retry controls delay`() = runTest {
        MockWebServer().use { server ->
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
            server.start()
            val client = client(server)
            val config = fastConfig(maxReconnectAttempts = 1, initialBackoffMillis = 1)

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
    }

    @Test
    fun `initial config last event id seeds reconnect header`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "text/event-stream")
                    .body("data: resumed\n\n")
                    .build()
            )
            server.start()
            val client = client(server)
            val config = fastConfig(maxReconnectAttempts = 0).copy(lastEventId = "99")
            val events = client.events(config).toList()
            val frame = events.filterIsInstance<SseStreamEvent.Frame>().single().frame
            assertEquals("resumed", frame.data)
            assertEquals("99", frame.id)
            assertEquals("99", server.takeRequest().headers["Last-Event-ID"])
        }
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
                val config = fastConfig(maxReconnectAttempts = 0).copy(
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

    private fun fastConfig(
        maxReconnectAttempts: Int = 2,
        initialBackoffMillis: Long = 1
    ): SseStreamConfig = SseStreamConfig(
        maxReconnectAttempts = maxReconnectAttempts,
        initialBackoffMillis = initialBackoffMillis,
        maxBackoffMillis = 10
    )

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
        return MarinerApiClient(
            server.url(basePath).toString(),
            credentials = AuthCredentialsProvider {
                AuthCredentials(sessionToken = "session-token", deviceToken = "device-token")
            },
            okHttpClient = httpClient,
            languageProvider = { "fr-CA" }
        )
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

    private class TrackingResponseBody(
        private val delegate: ResponseBody,
        private val closed: AtomicBoolean
    ) : ResponseBody() {
        override fun contentType(): MediaType? = delegate.contentType()

        override fun contentLength(): Long = delegate.contentLength()

        override fun source(): BufferedSource = delegate.source()

        override fun close() {
            closed.set(true)
            delegate.close()
        }
    }
}
