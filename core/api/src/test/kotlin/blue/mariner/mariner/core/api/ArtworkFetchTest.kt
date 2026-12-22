package blue.mariner.mariner.core.api

import java.io.IOException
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
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtworkFetchTest {
    @Test
    fun `relative artwork resolves under mount with scoped headers`() = runTest {
        MockWebServer().use { server ->
            val png = byteArrayOf(1, 2, 3, 4)
            server.enqueue(imageResponse(png, "image/png"))
            server.start()
            val client = client(server.url("/mariner/").toString())

            val result = client.fetchArtwork("/api/v1/items/item-1/images/poster")

            assertTrue(result is ArtworkFetchResult.Success)
            val success = result as ArtworkFetchResult.Success
            assertArrayEquals(png, success.bytes)
            assertEquals("image/png", success.mimeType)
            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/mariner/api/v1/items/item-1/images/poster", request.target)
            assertEquals("Bearer session-token", request.headers["Authorization"])
            assertEquals("device-token", request.headers["X-Mariner-Device"])
            assertEquals("fr-CA", request.headers["Accept-Language"])
            assertEquals("image/*", request.headers["Accept"])
        }
    }

    @Test
    fun `typed image serving endpoints resolve item show season and person paths`() = runTest {
        MockWebServer().use { server ->
            val paths = listOf(
                "/api/v1/items/item-1/images/poster",
                "/api/v1/shows/show-1/images/backdrop",
                "/api/v1/seasons/season-1/images/poster",
                "/api/v1/people/person-1/images/headshot"
            )
            paths.forEachIndexed { index, _ ->
                server.enqueue(imageResponse(byteArrayOf(index.toByte()), "image/webp"))
            }
            server.start()
            val client = client(server.url("/").toString())

            val item = client.fetchArtwork(
                "/" + ArtworkEndpoint.ItemImage.concretePath("item-1", "poster")
            )
            val show = client.fetchArtwork(
                "/" + ArtworkEndpoint.ShowImage.concretePath("show-1", "backdrop")
            )
            val season = client.fetchArtwork(
                "/" + ArtworkEndpoint.SeasonImage.concretePath("season-1", "poster")
            )
            val person = client.fetchArtwork(
                "/" + ArtworkEndpoint.PersonImage.concretePath("person-1", "headshot")
            )

            assertTrue(item is ArtworkFetchResult.Success)
            assertTrue(show is ArtworkFetchResult.Success)
            assertTrue(season is ArtworkFetchResult.Success)
            assertTrue(person is ArtworkFetchResult.Success)
            paths.forEach { expected ->
                val request = server.takeRequest(5, TimeUnit.SECONDS)
                assertEquals(expected, request?.target)
                assertEquals("image/*", request?.headers?.get("Accept"))
            }
        }
    }

    @Test
    fun `absolute same origin urls keep scoped headers and avatar paths work`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(imageResponse(byteArrayOf(9), "image/webp"))
            server.start()
            val client = client(server.url("/mariner/").toString())

            val absolute = server.url("/mariner/api/v1/people/person-1/images/headshot")
            val result = client.fetchArtwork(absolute.toString())

            assertTrue(result is ArtworkFetchResult.Success)
            assertEquals("image/webp", (result as ArtworkFetchResult.Success).mimeType)
            val request = server.takeRequest()
            assertEquals("/mariner/api/v1/people/person-1/images/headshot", request.target)
            assertEquals("Bearer session-token", request.headers["Authorization"])
            assertEquals("fr-CA", request.headers["Accept-Language"])
        }
    }

    @Test
    fun `out of scope malformed and non web urls are rejected before sending`() = runTest {
        MockWebServer().use { server ->
            MockWebServer().use { other ->
                server.start()
                other.start()
                val client = client(server.url("/mariner/").toString())

                val outOfScope = listOf(
                    other.url("/poster.png").toString(),
                    "//${other.hostName}:${other.port}/poster.png",
                    server.url("/other/poster.png").toString()
                )
                outOfScope.forEach { url ->
                    val result = client.fetchArtwork(url)
                    assertEquals(
                        "expected OutOfScope for $url",
                        ArtworkFetchResult.Rejected(ArtworkUrlRejection.OutOfScope),
                        result
                    )
                }
                listOf(
                    "",
                    "   ",
                    "../secret",
                    "api/../../secret",
                    "a%2F..%2Fb",
                    "file:///tmp/x.png"
                ).forEach { url ->
                    val result = client.fetchArtwork(url)
                    assertTrue(
                        "expected malformed for $url but was $result",
                        result is ArtworkFetchResult.Rejected
                    )
                }
                listOf(
                    "ftp://${server.hostName}/poster.png",
                    "data:image/png;base64,AAAA",
                    "https://user:pass@${server.hostName}/mariner/poster.png"
                ).forEach { url ->
                    val result = client.fetchArtwork(url)
                    assertTrue(
                        "expected NonWeb for $url but was $result",
                        result is ArtworkFetchResult.Rejected
                    )
                }
                assertEquals(0, server.requestCount)
                assertEquals(0, other.requestCount)
            }
        }
    }

    @Test
    fun `cross origin redirect strips credentials and locale headers`() = runTest {
        MockWebServer().use { allowed ->
            MockWebServer().use { other ->
                allowed.start()
                other.start()
                other.enqueue(imageResponse(byteArrayOf(7, 8), "image/png"))
                allowed.enqueue(
                    MockResponse.Builder()
                        .code(302)
                        .addHeader("Location", other.url("/origin/poster.png").toString())
                        .build()
                )
                val client = client(allowed.url("/mariner/").toString())

                val result = client.fetchArtwork("/api/v1/items/item-1/images/poster")

                assertTrue(result is ArtworkFetchResult.Success)
                assertArrayEquals(byteArrayOf(7, 8), (result as ArtworkFetchResult.Success).bytes)
                val first = allowed.takeRequest()
                assertEquals("/mariner/api/v1/items/item-1/images/poster", first.target)
                assertEquals("Bearer session-token", first.headers["Authorization"])
                assertEquals("device-token", first.headers["X-Mariner-Device"])
                assertEquals("fr-CA", first.headers["Accept-Language"])
                val second = other.takeRequest()
                assertEquals("/origin/poster.png", second.target)
                assertNull(second.headers["Authorization"])
                assertNull(second.headers["X-Mariner-Device"])
                assertNull(second.headers["Accept-Language"])
            }
        }
    }

    @Test
    fun `same origin redirect outside mount strips headers while inside mount keeps them`() =
        runTest {
            MockWebServer().use { server ->
                server.enqueue(
                    MockResponse.Builder()
                        .code(302)
                        .addHeader("Location", "/other/poster.png")
                        .build()
                )
                server.enqueue(imageResponse(byteArrayOf(1), "image/png"))
                server.enqueue(
                    MockResponse.Builder()
                        .code(302)
                        .addHeader("Location", "/mariner/api/v1/items/item-1/images/backdrop")
                        .build()
                )
                server.enqueue(imageResponse(byteArrayOf(2), "image/png"))
                server.start()
                val client = client(server.url("/mariner/").toString())

                val outOfMount = client.fetchArtwork("/api/v1/items/item-1/images/poster")
                assertTrue(outOfMount is ArtworkFetchResult.Success)
                val first = server.takeRequest()
                assertEquals("Bearer session-token", first.headers["Authorization"])
                val redirectedOut = server.takeRequest()
                assertEquals("/other/poster.png", redirectedOut.target)
                assertNull(redirectedOut.headers["Authorization"])
                assertNull(redirectedOut.headers["X-Mariner-Device"])
                assertNull(redirectedOut.headers["Accept-Language"])

                val inMount = client.fetchArtwork("/api/v1/items/item-1/images/poster")
                assertTrue(inMount is ArtworkFetchResult.Success)
                server.takeRequest()
                val redirectedIn = server.takeRequest()
                assertEquals("/mariner/api/v1/items/item-1/images/backdrop", redirectedIn.target)
                assertEquals("Bearer session-token", redirectedIn.headers["Authorization"])
                assertEquals("device-token", redirectedIn.headers["X-Mariner-Device"])
                assertEquals("fr-CA", redirectedIn.headers["Accept-Language"])
            }
        }

    @Test
    fun `rejects non image content types and missing content type`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "text/html")
                    .body("<html></html>")
                    .build()
            )
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .body("bytes")
                    .build()
            )
            server.start()
            val client = client(server.url("/").toString())

            assertEquals(
                ArtworkFetchResult.UnsupportedContentType,
                client.fetchArtwork("/api/v1/items/item-1/images/poster")
            )
            assertEquals(
                ArtworkFetchResult.UnsupportedContentType,
                client.fetchArtwork("/api/v1/items/item-1/images/poster")
            )
        }
    }

    @Test
    fun `rejects declared and chunked bodies over the byte cap`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(imageResponse("1234567890".toByteArray(), "image/png"))
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "image/png")
                    .chunkedBody("1234567890", 4)
                    .build()
            )
            server.start()
            val client = client(server.url("/").toString())

            assertEquals(
                ArtworkFetchResult.TooLarge,
                client.fetchArtwork("/api/v1/items/item-1/images/poster", maxBytes = 5)
            )
            assertEquals(
                ArtworkFetchResult.TooLarge,
                client.fetchArtwork("/api/v1/items/item-1/images/poster", maxBytes = 5)
            )
        }
    }

    @Test
    fun `maps 404 401 and server failures to typed outcomes`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(404)
                    .addHeader("Content-Type", "application/json")
                    .body("""{"code":"not_found","message":"no poster"}""")
                    .build()
            )
            server.enqueue(
                MockResponse.Builder()
                    .code(401)
                    .addHeader("Content-Type", "application/json")
                    .body("""{"code":"unauthorized","message":"authentication required"}""")
                    .build()
            )
            server.enqueue(
                MockResponse.Builder()
                    .code(500)
                    .addHeader("Content-Type", "application/json")
                    .body("""{"code":"internal_error","message":"server busy"}""")
                    .build()
            )
            server.enqueue(
                MockResponse.Builder()
                    .code(502)
                    .addHeader("Content-Type", "text/plain")
                    .body("bad gateway")
                    .build()
            )
            server.start()
            val client = client(server.url("/").toString())

            assertEquals(
                ArtworkFetchResult.Missing,
                client.fetchArtwork("/api/v1/items/item-1/images/poster")
            )
            assertEquals(
                ArtworkFetchResult.Unauthorized,
                client.fetchArtwork("/api/v1/items/item-1/images/poster")
            )
            assertEquals(
                ArtworkFetchResult.Failed(
                    MarinerError.Server(500, "server busy", "internal_error")
                ),
                client.fetchArtwork("/api/v1/items/item-1/images/poster")
            )
            assertEquals(
                ArtworkFetchResult.Failed(MarinerError.Server(502)),
                client.fetchArtwork("/api/v1/items/item-1/images/poster")
            )
        }
    }

    @Test
    fun `cancellation during streaming cancels the call and closes the response`() = runTest {
        MockWebServer().use { server ->
            val closed = AtomicBoolean(false)
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "image/png")
                    .body("x".repeat(4096))
                    .throttleBody(64, 30, TimeUnit.MILLISECONDS)
                    .build()
            )
            server.start()
            val trackingClient = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    val response = chain.proceed(chain.request())
                    response.newBuilder()
                        .body(TrackingResponseBody(response.body, closed))
                        .build()
                }
                .build()
            val client = MarinerApiClient(
                baseUrl = server.url("/").toString(),
                credentials = AuthCredentialsProvider {
                    AuthCredentials(sessionToken = "session-token", deviceToken = "device-token")
                },
                okHttpClient = trackingClient,
                languageProvider = { "fr-CA" }
            )
            val deferred = async(Dispatchers.IO) {
                client.fetchArtwork("/api/v1/items/item-1/images/poster")
            }
            val received = withContext(Dispatchers.IO) {
                server.takeRequest(2, TimeUnit.SECONDS)
            }
            assertTrue(received != null)
            withContext(Dispatchers.IO) { Thread.sleep(60) }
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

    @Test
    fun `network failure maps to Failed with MarinerError Network`() = runTest {
        MockWebServer().use { server ->
            server.start()
            val baseUrl = server.url("/").toString()
            server.close()
            val client = client(baseUrl)

            val result = client.fetchArtwork("/api/v1/items/item-1/images/poster")

            assertTrue(result is ArtworkFetchResult.Failed)
            val error = (result as ArtworkFetchResult.Failed).error
            assertTrue("expected Network but was $error", error is MarinerError.Network)
            assertTrue((error as MarinerError.Network).cause is IOException)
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

    private fun imageResponse(bytes: ByteArray, contentType: String): MockResponse =
        MockResponse.Builder()
            .code(200)
            .addHeader("Content-Type", contentType)
            .body(okio.Buffer().write(bytes))
            .build()

    private fun client(baseUrl: String): MarinerApiClient = MarinerApiClient(
        baseUrl = baseUrl,
        credentials = AuthCredentialsProvider {
            AuthCredentials(sessionToken = "session-token", deviceToken = "device-token")
        },
        languageProvider = { "fr-CA" }
    )
}
