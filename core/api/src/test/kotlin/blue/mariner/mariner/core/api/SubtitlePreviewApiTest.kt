package blue.mariner.mariner.core.api

import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import okio.BufferedSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitlePreviewApiTest {
    private val request = SubtitleDownloadRequest(
        provider = "opensubtitles",
        providerFileId = "file-1"
    )

    @Test
    fun `preview accepts text plain and closes the body`() = runTest {
        MockWebServer().use { server ->
            val closed = AtomicBoolean(false)
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "text/plain; charset=utf-8")
                    .body("plain preview")
                    .build()
            )
            server.start()
            val client = client(server, closed)

            val preview = client.previewSubtitle("item-1", request)

            assertEquals("plain preview", preview)
            assertTrue(closed.get())
            val recorded = server.takeRequest()
            assertEquals("POST", recorded.method)
            assertEquals("/api/v1/items/item-1/subtitles/preview", recorded.target)
            assertEquals("text/vtt, text/plain", recorded.headers["Accept"])
        }
    }

    @Test
    fun `preview accepts absent content type and closes the body`() = runTest {
        MockWebServer().use { server ->
            val closed = AtomicBoolean(false)
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .body("WEBVTT\n\ncue")
                    .build()
            )
            server.start()
            val client = client(server, closed)

            val preview = client.previewSubtitle("item-1", request)

            assertEquals("WEBVTT\n\ncue", preview)
            assertTrue(closed.get())
        }
    }

    @Test
    fun `preview enforces the two mebibyte default cap and closes oversized bodies`() = runTest {
        assertEquals(2L * 1024L * 1024L, MarinerApiClient.MAX_SUBTITLE_PREVIEW_BYTES)
        MockWebServer().use { server ->
            val closed = AtomicBoolean(false)
            val oversized = "x".repeat((MarinerApiClient.MAX_SUBTITLE_PREVIEW_BYTES + 1L).toInt())
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "text/vtt; charset=utf-8")
                    .body(oversized)
                    .build()
            )
            server.start()
            val client = client(server, closed)

            val error = runCatching { client.previewSubtitle("item-1", request) }.exceptionOrNull()

            assertTrue("expected Decoding but was $error", error is MarinerError.Decoding)
            assertTrue(closed.get())
            assertEquals(1, server.requestCount)
        }
    }

    @Test
    fun `preview rejects oversized chunked streams without content length`() = runTest {
        MockWebServer().use { server ->
            val closed = AtomicBoolean(false)
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "text/vtt; charset=utf-8")
                    .chunkedBody("x".repeat(64), 8)
                    .build()
            )
            server.start()
            val client = client(server, closed, maxPreviewBytes = 16L)

            val error = runCatching { client.previewSubtitle("item-1", request) }.exceptionOrNull()

            assertTrue("expected Decoding but was $error", error is MarinerError.Decoding)
            assertTrue(closed.get())
            assertEquals(1, server.requestCount)
        }
    }

    @Test
    fun `preview rejects wrong or invalid content types and closes the body`() = runTest {
        MockWebServer().use { server ->
            val closed = AtomicBoolean(false)
            val wrongTypes = listOf(
                "application/json",
                "text/html; charset=utf-8",
                "not-a-media-type"
            )
            wrongTypes.forEach { contentType ->
                server.enqueue(
                    MockResponse.Builder()
                        .code(200)
                        .addHeader("Content-Type", contentType)
                        .body("WEBVTT")
                        .build()
                )
            }
            server.start()
            val client = client(server, closed)

            wrongTypes.forEach { contentType ->
                closed.set(false)
                val error = runCatching {
                    client.previewSubtitle("item-1", request)
                }.exceptionOrNull()
                assertTrue(
                    "expected Decoding for $contentType but was $error",
                    error is MarinerError.Decoding
                )
                assertTrue("body was not closed for $contentType", closed.get())
            }
            assertEquals(wrongTypes.size, server.requestCount)
        }
    }

    @Test
    fun `preview maps 404 and 401 responses to typed errors`() = runTest {
        MockWebServer().use { server ->
            val closed = AtomicBoolean(false)
            server.enqueue(
                MockResponse.Builder()
                    .code(404)
                    .addHeader("Content-Type", "application/json")
                    .body("""{"code":"not_found","message":"subtitle not found"}""")
                    .build()
            )
            server.enqueue(
                MockResponse.Builder()
                    .code(401)
                    .addHeader("Content-Type", "application/json")
                    .body("""{"code":"unauthorized","message":"authentication required"}""")
                    .build()
            )
            server.start()
            val client = client(server, closed)

            val missing = runCatching { client.previewSubtitle("item-1", request) }
                .exceptionOrNull()
            assertEquals(
                MarinerError.Server(404, "subtitle not found", "not_found"),
                missing
            )
            val unauthorized = runCatching { client.previewSubtitle("item-1", request) }
                .exceptionOrNull()
            assertEquals(MarinerError.Unauthorized(), unauthorized)

            val first = server.takeRequest()
            assertEquals("text/vtt, text/plain", first.headers["Accept"])
            val second = server.takeRequest()
            assertEquals("text/vtt, text/plain", second.headers["Accept"])
        }
    }

    @Test
    fun `preview cancellation during body streaming preserves cancellation and closes body`() =
        runTest {
            MockWebServer().use { server ->
                val closed = AtomicBoolean(false)
                server.enqueue(
                    MockResponse.Builder()
                        .code(200)
                        .addHeader("Content-Type", "text/vtt; charset=utf-8")
                        .body("x".repeat(200))
                        .throttleBody(1, 20, TimeUnit.MILLISECONDS)
                        .build()
                )
                server.start()
                val client = client(server, closed, maxPreviewBytes = 1024L)
                val deferred = async(Dispatchers.IO) {
                    client.previewSubtitle("item-1", request)
                }
                val received = withContext(Dispatchers.IO) {
                    server.takeRequest(2, TimeUnit.SECONDS)
                }
                assertNotNull(received)
                withContext(Dispatchers.IO) { Thread.sleep(80) }
                deferred.cancel()

                val error = try {
                    deferred.await()
                    null
                } catch (cancellation: CancellationException) {
                    cancellation
                }

                assertTrue(
                    "expected CancellationException but was $error",
                    error is CancellationException
                )
                assertTrue(closed.get())
            }
        }

    private fun client(
        server: MockWebServer,
        closed: AtomicBoolean,
        maxPreviewBytes: Long = MarinerApiClient.MAX_SUBTITLE_PREVIEW_BYTES
    ): MarinerApiClient {
        val trackingClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val response = chain.proceed(chain.request())
                val body = response.body
                response.newBuilder()
                    .body(TrackingResponseBody(body, closed))
                    .build()
            }
            .build()
        return MarinerApiClient(
            server.url("/").toString(),
            credentials = AuthCredentialsProvider {
                AuthCredentials(sessionToken = "session-token", deviceToken = "device-token")
            },
            okHttpClient = trackingClient,
            languageProvider = { "fr-CA" },
            maxSubtitlePreviewBytes = maxPreviewBytes
        )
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
