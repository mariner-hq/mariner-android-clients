package blue.mariner.mariner.core.api

import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.CookieJar
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackMediaHttpClientTest {
    @Test
    fun `media http client attaches scoped headers and disables cache cookies and retries`() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse.Builder().code(206).body("bytes").build())
            server.start()
            val resolver = mediaResolver(server.url("/mariner/").toString())
            val client = resolver.mediaHttpClient()

            assertNull(client.cache)
            assertTrue(client.cookieJar == CookieJar.NO_COOKIES)
            assertFalse(client.retryOnConnectionFailure)
            assertFalse(client.toString().contains("session-token"))
            assertFalse(client.toString().contains("device-token"))

            client.newCall(
                Request.Builder()
                    .url(server.url("/mariner/api/v1/items/item-1/stream"))
                    .header("Authorization", "Bearer stale-token")
                    .header("X-Mariner-Device", "stale-device")
                    .header("Accept-Language", "de-DE")
                    .build()
            ).execute().use { response -> assertEquals(206, response.code) }

            val recorded = server.takeRequest()
            assertEquals("/mariner/api/v1/items/item-1/stream", recorded.target)
            recorded.assertScopedHeaders()
        }
    }

    @Test
    fun `media http client strips headers from out of mount and cross origin requests`() {
        MockWebServer().use { allowed ->
            MockWebServer().use { other ->
                allowed.start()
                other.start()
                allowed.enqueue(MockResponse.Builder().code(200).body("segment").build())
                other.enqueue(MockResponse.Builder().code(200).body("segment").build())
                val client = mediaResolver(allowed.url("/mariner/").toString()).mediaHttpClient()

                client.newCall(
                    Request.Builder()
                        .url(allowed.url("/other/segment.ts"))
                        .header("Authorization", "Bearer leaked-token")
                        .header("X-Mariner-Device", "leaked-device")
                        .header("Accept-Language", "leaked-language")
                        .build()
                ).execute().use { response -> assertEquals(200, response.code) }
                val outOfMount = allowed.takeRequest()
                outOfMount.assertNoScopedHeaders()

                client.newCall(
                    Request.Builder()
                        .url(other.url("/segment.ts"))
                        .header("Authorization", "Bearer leaked-token")
                        .header("X-Mariner-Device", "leaked-device")
                        .header("Accept-Language", "leaked-language")
                        .build()
                ).execute().use { response -> assertEquals(200, response.code) }
                val crossOrigin = other.takeRequest()
                crossOrigin.assertNoScopedHeaders()
            }
        }
    }

    @Test
    fun `media http client strips headers on same protocol cross origin redirect`() {
        MockWebServer().use { allowed ->
            MockWebServer().use { other ->
                allowed.start()
                other.start()
                allowed.enqueue(
                    MockResponse.Builder()
                        .code(302)
                        .addHeader("Location", other.url("/master.m3u8").toString())
                        .build()
                )
                other.enqueue(MockResponse.Builder().code(200).body("#EXTM3U").build())
                val client = mediaResolver(allowed.url("/mariner/").toString()).mediaHttpClient()

                client.newCall(
                    Request.Builder()
                        .url(allowed.url("/mariner/api/v1/hls/session-1/master.m3u8"))
                        .build()
                ).execute().use { response -> assertEquals(200, response.code) }

                val first = allowed.takeRequest()
                assertEquals("/mariner/api/v1/hls/session-1/master.m3u8", first.target)
                first.assertScopedHeaders()
                val second = other.takeRequest()
                assertEquals("/master.m3u8", second.target)
                second.assertNoScopedHeaders()
            }
        }
    }

    @Test
    fun `media http client strips headers on same origin redirect outside the mount`() {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(
                MockResponse.Builder()
                    .code(302)
                    .addHeader("Location", server.url("/other/master.m3u8").toString())
                    .build()
            )
            server.enqueue(MockResponse.Builder().code(200).body("#EXTM3U").build())
            val client = mediaResolver(server.url("/mariner/").toString()).mediaHttpClient()

            client.newCall(
                Request.Builder()
                    .url(server.url("/mariner/api/v1/hls/session-1/master.m3u8"))
                    .build()
            ).execute().use { response -> assertEquals(200, response.code) }

            val first = server.takeRequest()
            first.assertScopedHeaders()
            val second = server.takeRequest()
            assertEquals("/other/master.m3u8", second.target)
            second.assertNoScopedHeaders()
        }
    }

    @Test
    fun `media http client keeps headers on redirect inside the mount`() {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(
                MockResponse.Builder()
                    .code(302)
                    .addHeader(
                        "Location",
                        server.url("/mariner/api/v1/hls/session-1/variant.m3u8").toString()
                    )
                    .build()
            )
            server.enqueue(MockResponse.Builder().code(200).body("#EXTM3U").build())
            val client = mediaResolver(server.url("/mariner/").toString()).mediaHttpClient()

            client.newCall(
                Request.Builder()
                    .url(server.url("/mariner/api/v1/hls/session-1/master.m3u8"))
                    .build()
            ).execute().use { response -> assertEquals(200, response.code) }

            server.takeRequest()
            val second = server.takeRequest()
            assertEquals("/mariner/api/v1/hls/session-1/variant.m3u8", second.target)
            second.assertScopedHeaders()
        }
    }
}
