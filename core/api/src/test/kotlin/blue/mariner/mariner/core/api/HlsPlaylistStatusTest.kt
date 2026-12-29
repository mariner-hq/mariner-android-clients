package blue.mariner.mariner.core.api

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HlsPlaylistStatusTest {
    @Test
    fun `hls playlist status returns server statuses with scoped headers`() = runTest {
        MockWebServer().use { server ->
            listOf(200, 404, 503, 401).forEach { code ->
                server.enqueue(
                    MockResponse.Builder()
                        .code(code)
                        .body("#EXTM3U\n#EXT-X-VERSION:3\n")
                        .build()
                )
            }
            server.start()
            val client = authenticatedClient(server.url("/mariner/").toString())

            val statuses = listOf(
                client.hlsPlaylistStatus("/api/v1/hls/session-1/master.m3u8"),
                client.hlsPlaylistStatus("api/v1/hls/session-1/master.m3u8"),
                client.hlsPlaylistStatus(
                    server.url("/mariner/api/v1/hls/session-1/master.m3u8").toString()
                ),
                client.hlsPlaylistStatus(
                    "/api/v1/hls/session-1/variant.m3u8?quality=1080p"
                )
            )

            assertEquals(listOf(200, 404, 503, 401), statuses)
            val targets = List(4) { server.takeRequest() }
            assertEquals(
                listOf(
                    "/mariner/api/v1/hls/session-1/master.m3u8",
                    "/mariner/api/v1/hls/session-1/master.m3u8",
                    "/mariner/api/v1/hls/session-1/master.m3u8",
                    "/mariner/api/v1/hls/session-1/variant.m3u8?quality=1080p"
                ),
                targets.map { it.target }
            )
            targets.forEach { request ->
                assertEquals("GET", request.method)
                request.assertScopedHeaders()
            }
        }
    }

    @Test
    fun `resolver hls playlist status also enforces scope and scoped headers`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse.Builder().code(200).body("#EXTM3U").build())
            server.start()
            val resolver = MediaRequestResolver(
                baseUrl = server.url("/mariner/").toString(),
                credentials = sessionCredentials,
                languageProvider = { "ar-SA" }
            )

            assertEquals(
                200,
                resolver.hlsPlaylistStatus("/api/v1/hls/session-1/master.m3u8")
            )

            val request = server.takeRequest()
            assertEquals("/mariner/api/v1/hls/session-1/master.m3u8", request.target)
            request.assertAuthenticated()
            assertEquals("ar-SA", request.headers["Accept-Language"])
        }
    }

    @Test
    fun `hls playlist status rejects malformed and out of scope urls before sending`() = runTest {
        MockWebServer().use { allowed ->
            MockWebServer().use { other ->
                allowed.start()
                other.start()
                val client = authenticatedClient(allowed.url("/mariner/").toString())
                val resolver = MediaRequestResolver(
                    baseUrl = allowed.url("/mariner/").toString(),
                    credentials = sessionCredentials,
                    languageProvider = { "fr-CA" }
                )
                val invalid = listOf(
                    "",
                    "   ",
                    "ftp://media.example.com/api/v1/hls/session/master.m3u8",
                    "https://user:pass@media.example.com/mariner/api/v1/hls/session/master.m3u8",
                    "http://",
                    other.url("/api/v1/hls/session/master.m3u8").toString(),
                    allowed.url("/other/master.m3u8").toString()
                )

                invalid.forEach { url ->
                    assertRejected { client.hlsPlaylistStatus(url) }
                    assertRejected { resolver.hlsPlaylistStatus(url) }
                }
                assertEquals(0, allowed.requestCount)
                assertEquals(0, other.requestCount)
            }
        }
    }

    @Test
    fun `hls playlist status does not retry transient statuses`() = apiTest {
        server.enqueue(MockResponse.Builder().code(503).body("busy").build())

        assertEquals(503, client.hlsPlaylistStatus("/api/v1/hls/session-1/master.m3u8"))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `hls playlist status preserves cancellation`() = apiTest {
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .body("#EXTM3U")
                .headersDelay(5, TimeUnit.SECONDS)
                .build()
        )
        assertCancelledInFlight {
            client.hlsPlaylistStatus("/api/v1/hls/session-1/master.m3u8")
        }
    }

    @Test
    fun `hls playlist status maps transport failures to Network`() = runTest {
        val server = MockWebServer()
        server.start()
        val baseUrl = server.url("/").toString()
        server.close()
        val client = authenticatedClient(baseUrl)

        val error = runCatching {
            client.hlsPlaylistStatus("/api/v1/hls/session-1/master.m3u8")
        }.exceptionOrNull()

        assertTrue(error is MarinerError.Network)
    }
}
