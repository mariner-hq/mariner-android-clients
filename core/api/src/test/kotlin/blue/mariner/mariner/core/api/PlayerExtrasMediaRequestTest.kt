package blue.mariner.mariner.core.api

import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerExtrasMediaRequestTest {
    private val credentials = AuthCredentialsProvider {
        AuthCredentials(sessionToken = "session-token", deviceToken = "device-token")
    }

    @Test
    fun `subtitle request resolves scoped absolute url and serves webvtt`() {
        MockWebServer().use { server ->
            val vtt = "WEBVTT\n\n00:00:01.000 --> 00:00:03.000\nHello\n"
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "text/vtt; charset=utf-8")
                    .addHeader("Cache-Control", "private, max-age=86400")
                    .addHeader("Vary", "Cookie, Authorization")
                    .body(vtt)
                    .build()
            )
            server.start()
            val resolver = resolver(server.url("/mariner/").toString())
            val request = resolver.subtitleRequest("item/1", "track/1")

            assertEquals(
                server.url("/mariner/api/v1/items/item%2F1/subtitles/track%2F1").toString(),
                request.urlString
            )
            assertEquals("Bearer session-token", request.header("Authorization"))
            assertEquals("device-token", request.header("X-Mariner-Device"))
            assertEquals("fr-CA", request.header("Accept-Language"))

            resolver.mediaHttpClient().newCall(requestBuilder(request).build())
                .execute()
                .use { response ->
                    assertEquals(200, response.code)
                    assertEquals("text/vtt; charset=utf-8", response.header("Content-Type"))
                    assertEquals("private, max-age=86400", response.header("Cache-Control"))
                    assertEquals("Cookie, Authorization", response.header("Vary"))
                    assertEquals(vtt, response.body.string())
                }

            val recorded = server.takeRequest()
            assertEquals("/mariner/api/v1/items/item%2F1/subtitles/track%2F1", recorded.target)
            assertEquals("Bearer session-token", recorded.headers["Authorization"])
            assertEquals("device-token", recorded.headers["X-Mariner-Device"])
            assertEquals("fr-CA", recorded.headers["Accept-Language"])
        }
    }

    @Test
    fun `trickplay sprite request resolves scoped absolute url and serves jpeg`() {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "image/jpeg")
                    .addHeader("Cache-Control", "public, max-age=86400")
                    .body("sprite-bytes")
                    .build()
            )
            server.start()
            val resolver = resolver(server.url("/mariner/").toString())
            val request = resolver.trickplaySpriteRequest("item/1")

            assertEquals(
                server.url("/mariner/api/v1/items/item%2F1/trickplay/sprite.jpg").toString(),
                request.urlString
            )
            assertEquals("Bearer session-token", request.header("Authorization"))
            assertEquals("device-token", request.header("X-Mariner-Device"))
            assertEquals("fr-CA", request.header("Accept-Language"))

            resolver.mediaHttpClient().newCall(requestBuilder(request).build())
                .execute()
                .use { response ->
                    assertEquals(200, response.code)
                    assertEquals("image/jpeg", response.header("Content-Type"))
                    assertEquals("public, max-age=86400", response.header("Cache-Control"))
                    assertEquals("sprite-bytes", response.body.string())
                }

            val recorded = server.takeRequest()
            assertEquals("/mariner/api/v1/items/item%2F1/trickplay/sprite.jpg", recorded.target)
            assertEquals("Bearer session-token", recorded.headers["Authorization"])
            assertEquals("device-token", recorded.headers["X-Mariner-Device"])
            assertEquals("fr-CA", recorded.headers["Accept-Language"])

            val manifestUrl = "/api/v1/items/item-1/trickplay/sprite.jpg"
            val fromManifest = resolver.resolve(manifestUrl)
            assertEquals(
                server.url("/mariner/api/v1/items/item-1/trickplay/sprite.jpg").toString(),
                fromManifest.urlString
            )
            assertEquals("Bearer session-token", fromManifest.header("Authorization"))
        }
    }

    @Test
    fun `scoped media transport passes range headers and surfaces 206 and 416`() {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(206)
                    .addHeader("Content-Type", "image/jpeg")
                    .addHeader("Content-Range", "bytes 0-7/16")
                    .addHeader("Accept-Ranges", "bytes")
                    .body("sprite!!")
                    .build()
            )
            server.enqueue(
                MockResponse.Builder()
                    .code(416)
                    .addHeader("Content-Range", "bytes */16")
                    .build()
            )
            server.start()
            val resolver = resolver(server.url("/mariner/").toString())
            val sprite = resolver.trickplaySpriteRequest("item-1")
            val subtitle = resolver.subtitleRequest("item-1", "track-1")
            val http = resolver.mediaHttpClient()

            http.newCall(
                requestBuilder(sprite).header("Range", "bytes=0-7").build()
            ).execute().use { response ->
                assertEquals(206, response.code)
                assertEquals("image/jpeg", response.header("Content-Type"))
                assertEquals("bytes 0-7/16", response.header("Content-Range"))
                assertEquals("bytes", response.header("Accept-Ranges"))
                assertEquals("sprite!!", response.body.string())
            }
            http.newCall(
                requestBuilder(subtitle).header("Range", "bytes=999-").build()
            ).execute().use { response ->
                assertEquals(416, response.code)
                assertEquals("bytes */16", response.header("Content-Range"))
            }

            assertEquals(2, server.requestCount)
            val first = server.takeRequest()
            assertEquals("/mariner/api/v1/items/item-1/trickplay/sprite.jpg", first.target)
            assertEquals("bytes=0-7", first.headers["Range"])
            assertEquals("Bearer session-token", first.headers["Authorization"])
            val second = server.takeRequest()
            assertEquals(
                "/mariner/api/v1/items/item-1/subtitles/track-1",
                second.target
            )
            assertEquals("bytes=999-", second.headers["Range"])
            assertEquals("Bearer session-token", second.headers["Authorization"])
        }
    }

    @Test
    fun `subtitle and sprite requests surface 404 errors without retrying`() {
        MockWebServer().use { server ->
            val missing = """{"code":"not_found","message":"subtitle not found"}"""
            server.enqueue(
                MockResponse.Builder()
                    .code(404)
                    .addHeader("Content-Type", "application/json")
                    .body(missing)
                    .build()
            )
            server.enqueue(
                MockResponse.Builder()
                    .code(404)
                    .addHeader("Content-Type", "application/json")
                    .body("""{"code":"not_found","message":"trickplay not found"}""")
                    .build()
            )
            server.start()
            val resolver = resolver(server.url("/").toString())
            val http = resolver.mediaHttpClient()

            http.newCall(requestBuilder(resolver.subtitleRequest("item-1", "track-1")).build())
                .execute()
                .use { response ->
                    assertEquals(404, response.code)
                    assertEquals(missing, response.body.string())
                }
            http.newCall(requestBuilder(resolver.trickplaySpriteRequest("item-1")).build())
                .execute()
                .use { response -> assertEquals(404, response.code) }

            assertEquals(2, server.requestCount)
            val first = server.takeRequest()
            assertEquals("/api/v1/items/item-1/subtitles/track-1", first.target)
            assertEquals("Bearer session-token", first.headers["Authorization"])
            val second = server.takeRequest()
            assertEquals("/api/v1/items/item-1/trickplay/sprite.jpg", second.target)
            assertEquals("device-token", second.headers["X-Mariner-Device"])
        }
    }

    @Test
    fun `cross origin and out of mount redirects strip credentials for subtitle and sprite`() {
        MockWebServer().use { allowed ->
            MockWebServer().use { other ->
                allowed.start()
                other.start()
                allowed.enqueue(
                    MockResponse.Builder()
                        .code(302)
                        .addHeader("Location", other.url("/subtitles/track.vtt").toString())
                        .build()
                )
                other.enqueue(
                    MockResponse.Builder()
                        .code(200)
                        .addHeader("Content-Type", "text/vtt; charset=utf-8")
                        .body("WEBVTT")
                        .build()
                )
                allowed.enqueue(
                    MockResponse.Builder()
                        .code(302)
                        .addHeader("Location", allowed.url("/other/sprite.jpg").toString())
                        .build()
                )
                allowed.enqueue(
                    MockResponse.Builder()
                        .code(200)
                        .addHeader("Content-Type", "image/jpeg")
                        .body("sprite")
                        .build()
                )
                val resolver = resolver(allowed.url("/mariner/").toString())
                val http = resolver.mediaHttpClient()

                http.newCall(
                    requestBuilder(resolver.subtitleRequest("item-1", "track-1")).build()
                ).execute().use { response ->
                    assertEquals(200, response.code)
                    assertEquals("WEBVTT", response.body.string())
                }
                http.newCall(
                    requestBuilder(resolver.trickplaySpriteRequest("item-1")).build()
                ).execute().use { response ->
                    assertEquals(200, response.code)
                    assertEquals("sprite", response.body.string())
                }

                val first = allowed.takeRequest()
                assertEquals("/mariner/api/v1/items/item-1/subtitles/track-1", first.target)
                assertEquals("Bearer session-token", first.headers["Authorization"])
                assertEquals("device-token", first.headers["X-Mariner-Device"])
                assertEquals("fr-CA", first.headers["Accept-Language"])
                val redirectedSubtitle = other.takeRequest()
                assertEquals("/subtitles/track.vtt", redirectedSubtitle.target)
                assertNull(redirectedSubtitle.headers["Authorization"])
                assertNull(redirectedSubtitle.headers["X-Mariner-Device"])
                assertNull(redirectedSubtitle.headers["Accept-Language"])
                val third = allowed.takeRequest()
                assertEquals("/mariner/api/v1/items/item-1/trickplay/sprite.jpg", third.target)
                assertEquals("Bearer session-token", third.headers["Authorization"])
                val redirectedSprite = allowed.takeRequest()
                assertEquals("/other/sprite.jpg", redirectedSprite.target)
                assertNull(redirectedSprite.headers["Authorization"])
                assertNull(redirectedSprite.headers["X-Mariner-Device"])
                assertNull(redirectedSprite.headers["Accept-Language"])

                val crossOrigin = resolver.resolve(
                    other.url("/api/v1/items/item-1/trickplay/sprite.jpg").toString()
                )
                val outOfMount = resolver.resolve(
                    allowed.url("/other/api/v1/items/item-1/trickplay/sprite.jpg").toString()
                )
                val thirdParty = resolver.resolve(
                    "https://cdn.example.com/api/v1/items/item-1/subtitles/track-1"
                )
                listOf(crossOrigin, outOfMount, thirdParty).forEach { resolved ->
                    assertTrue(resolved.headers.isEmpty())
                    assertNull(resolved.header("Authorization"))
                    assertNull(resolved.header("X-Mariner-Device"))
                    assertNull(resolved.header("Accept-Language"))
                }
            }
        }
    }

    @Test
    fun `player extras media requests redact header values from text`() {
        val resolver = resolver("https://media.example.com/mariner/")
        val subtitle = resolver.subtitleRequest("item-1", "track-1")
        val sprite = resolver.trickplaySpriteRequest("item-1")

        listOf(subtitle, sprite).forEach { request ->
            val rendered = request.toString()
            assertFalse(rendered.contains("session-token"))
            assertFalse(rendered.contains("device-token"))
            assertFalse(rendered.contains("Bearer"))
            assertTrue(rendered.contains("MediaRequest"))
            assertTrue(rendered.contains("Authorization"))
        }
    }

    @Test
    fun `player extras media helpers validate ids and share the client mount`() {
        MockWebServer().use { server ->
            server.start()
            val client = MarinerApiClient(
                server.url("/mariner/").toString(),
                credentials = credentials,
                languageProvider = { "ar-SA" }
            )

            val subtitle = client.mediaRequests.subtitleRequest("item-1", "track-1")
            val sprite = client.mediaRequests.trickplaySpriteRequest("item-1")

            assertEquals(
                "/mariner/api/v1/items/item-1/subtitles/track-1",
                subtitle.url.encodedPath
            )
            assertEquals(
                "/mariner/api/v1/items/item-1/trickplay/sprite.jpg",
                sprite.url.encodedPath
            )
            assertEquals("Bearer session-token", subtitle.header("Authorization"))
            assertEquals("device-token", subtitle.header("X-Mariner-Device"))
            assertEquals("ar-SA", subtitle.header("Accept-Language"))
            assertEquals("Bearer session-token", sprite.header("Authorization"))
            assertEquals("ar-SA", sprite.header("Accept-Language"))
        }

        val resolver = resolver("https://media.example.com/mariner/")
        listOf("", "..", "../secret", "a\\b", "a%2Fb").forEach { unsafe ->
            listOf(
                runCatching { resolver.subtitleRequest(unsafe, "track-1") }.exceptionOrNull(),
                runCatching { resolver.subtitleRequest("item-1", unsafe) }.exceptionOrNull(),
                runCatching { resolver.trickplaySpriteRequest(unsafe) }.exceptionOrNull()
            ).forEach { failure ->
                assertTrue(
                    "expected IllegalArgumentException but was $failure",
                    failure is IllegalArgumentException
                )
            }
        }
    }

    private fun resolver(baseUrl: String): MediaRequestResolver = MediaRequestResolver(
        baseUrl = baseUrl,
        credentials = credentials,
        languageProvider = { "fr-CA" }
    )

    private fun requestBuilder(request: MediaRequest): Request.Builder {
        val builder = Request.Builder().url(request.url).get()
        request.headers.forEach { (name, value) -> builder.header(name, value) }
        return builder
    }
}
