package blue.mariner.mariner.core.api

import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaRequestResolverTest {
    private val credentials = AuthCredentialsProvider {
        AuthCredentials(sessionToken = "session-token", deviceToken = "device-token")
    }

    @Test
    fun `stream request resolves against the mount and sends scoped headers`() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse.Builder().code(206).body("bytes").build())
            server.start()
            val resolver = resolver(server.url("/mariner/").toString())
            val request = resolver.streamRequest(
                itemId = "item/1",
                container = "mp4",
                videoCodec = "h264",
                audioCodec = "aac",
                startSeconds = 120.5,
                hdr = true
            )

            assertEquals("/mariner/api/v1/items/item%2F1/stream", request.url.encodedPath)
            assertEquals("mp4", request.url.queryParameter("container"))
            assertEquals("h264", request.url.queryParameter("video_codec"))
            assertEquals("aac", request.url.queryParameter("audio_codec"))
            assertEquals("120.5", request.url.queryParameter("start_seconds"))
            assertEquals("true", request.url.queryParameter("hdr"))
            assertEquals("Bearer session-token", request.header("Authorization"))
            assertEquals("device-token", request.header("X-Mariner-Device"))
            assertEquals("fr-CA", request.header("Accept-Language"))

            send(request)
            val recorded = server.takeRequest()
            assertEquals(
                "/mariner/api/v1/items/item%2F1/stream?container=mp4&video_codec=h264" +
                    "&audio_codec=aac&start_seconds=120.5&hdr=true",
                recorded.target
            )
            assertEquals("Bearer session-token", recorded.headers["Authorization"])
            assertEquals("device-token", recorded.headers["X-Mariner-Device"])
            assertEquals("fr-CA", recorded.headers["Accept-Language"])
        }
    }

    @Test
    fun `stream request omits unset options and optional headers`() {
        val resolver = MediaRequestResolver(
            "http://media.example.com/mariner",
            credentials = AuthCredentialsProvider {
                AuthCredentials(sessionToken = "session-token", deviceToken = null)
            },
            languageProvider = { "  " }
        )

        val request = resolver.streamRequest("item-1")
        val explicitSdr = resolver.streamRequest("item-1", hdr = false)

        assertEquals(
            "http://media.example.com/mariner/api/v1/items/item-1/stream",
            request.urlString
        )
        assertTrue(request.url.queryParameterNames.isEmpty())
        assertEquals(mapOf("Authorization" to "Bearer session-token"), request.headers)
        assertTrue(explicitSdr.url.queryParameterNames.isEmpty())
    }

    @Test
    fun `hls playlist paths resolve under the configured mount with scoped headers`() {
        val resolver = resolver("https://media.example.com/mariner/")

        val rooted = resolver.hlsPlaylistRequest("/api/v1/hls/session-1/master.m3u8")
        val relative = resolver.resolve("api/v1/hls/session-2/master.m3u8?variant=1080p")

        assertEquals(
            "https://media.example.com/mariner/api/v1/hls/session-1/master.m3u8",
            rooted.urlString
        )
        assertEquals("Bearer session-token", rooted.header("Authorization"))
        assertEquals("device-token", rooted.header("X-Mariner-Device"))
        assertEquals("fr-CA", rooted.header("Accept-Language"))
        assertEquals(
            "https://media.example.com/mariner/api/v1/hls/session-2/master.m3u8?variant=1080p",
            relative.urlString
        )
        assertEquals("1080p", relative.url.queryParameter("variant"))
        assertEquals("Bearer session-token", relative.header("Authorization"))
    }

    @Test
    fun `cross-origin and out of mount urls receive no scoped headers`() {
        MockWebServer().use { allowed ->
            MockWebServer().use { other ->
                other.enqueue(MockResponse.Builder().code(200).body("media").build())
                allowed.start()
                other.start()
                val resolver = resolver(allowed.url("/mariner/").toString())

                val crossOrigin = resolver.resolve(other.url("/master.m3u8").toString())
                val protocolRelative = resolver.resolve(
                    other.url("/master.m3u8").toString().removePrefix("http:")
                )
                val outOfMount = resolver.resolve(
                    allowed.url("/other/master.m3u8").toString()
                )
                val thirdParty = resolver.resolve("https://cdn.example.com/master.m3u8")

                listOf(crossOrigin, protocolRelative, outOfMount, thirdParty).forEach {
                    assertTrue(it.headers.isEmpty())
                    assertNull(it.header("Authorization"))
                    assertNull(it.header("X-Mariner-Device"))
                    assertNull(it.header("Accept-Language"))
                }
                assertEquals("/master.m3u8", crossOrigin.url.encodedPath)

                send(crossOrigin)
                val recorded = other.takeRequest()
                assertNull(recorded.headers["Authorization"])
                assertNull(recorded.headers["X-Mariner-Device"])
                assertNull(recorded.headers["Accept-Language"])
            }
        }
    }

    @Test
    @Suppress("UNCHECKED_CAST")
    fun `media requests redact headers from text and copy headers immutably`() {
        val resolver = resolver("https://media.example.com/mariner/")
        val request = resolver.streamRequest("item-1")

        val rendered = request.toString()
        assertFalse(rendered.contains("session-token"))
        assertFalse(rendered.contains("device-token"))
        assertFalse(rendered.contains("Bearer"))
        assertTrue(rendered.contains("MediaRequest"))

        val source = mutableMapOf("Authorization" to "Bearer original")
        val copied = MediaRequest(request.url, source)
        source["Authorization"] = "Bearer changed"
        assertEquals("Bearer original", copied.header("Authorization"))

        val mutation = runCatching {
            val headers = request.headers as MutableMap<String, String>
            headers["X-Injected"] = "value"
        }.exceptionOrNull()
        assertTrue(mutation is UnsupportedOperationException)
    }

    @Test
    fun `client media resolver shares the configured base scope and language`() {
        MockWebServer().use { server ->
            server.start()
            val client = MarinerApiClient(
                server.url("/mariner/").toString(),
                credentials = credentials,
                languageProvider = { "ar-SA" }
            )

            val request = client.mediaRequests.streamRequest("item-1")

            assertEquals("/mariner/api/v1/items/item-1/stream", request.url.encodedPath)
            assertEquals("Bearer session-token", request.header("Authorization"))
            assertEquals("device-token", request.header("X-Mariner-Device"))
            assertEquals("ar-SA", request.header("Accept-Language"))
        }
    }

    @Test
    fun `resolver rejects unsafe ids and invalid urls`() {
        val resolver = resolver("https://media.example.com/mariner/")

        listOf("", "..", "../secret", "a\\b", "a%2Fb").forEach { unsafe ->
            val failure = runCatching { resolver.streamRequest(unsafe) }.exceptionOrNull()
            assertTrue(
                "expected IllegalArgumentException but was $failure",
                failure is IllegalArgumentException
            )
        }
        listOf(
            "",
            "   ",
            "ftp://media.example.com/file",
            "https://user:pass@media.example.com/mariner/file",
            "http://"
        ).forEach { invalid ->
            val failure = runCatching { resolver.resolve(invalid) }.exceptionOrNull()
            assertTrue(
                "expected IllegalArgumentException but was $failure",
                failure is IllegalArgumentException
            )
        }
        val embedded = "https://user:pass@media.example.com/mariner/file".toHttpUrl()
        val failure = runCatching { resolver.requestFor(embedded) }.exceptionOrNull()
        assertTrue(
            "expected IllegalArgumentException but was $failure",
            failure is IllegalArgumentException
        )
    }

    private fun resolver(baseUrl: String): MediaRequestResolver = MediaRequestResolver(
        baseUrl = baseUrl,
        credentials = credentials,
        languageProvider = { "fr-CA" }
    )

    private fun send(request: MediaRequest) {
        val builder = Request.Builder().url(request.url)
        request.headers.forEach { (name, value) -> builder.header(name, value) }
        OkHttpClient.Builder().build().newCall(builder.build()).execute().use { response ->
            assertTrue(response.isSuccessful)
        }
    }
}
