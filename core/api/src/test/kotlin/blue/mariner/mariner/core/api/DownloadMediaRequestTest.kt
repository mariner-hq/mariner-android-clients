package blue.mariner.mariner.core.api

import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadMediaRequestTest {
    private val credentials = AuthCredentialsProvider {
        AuthCredentials(sessionToken = "session-token", deviceToken = "device-token")
    }

    @Test
    fun `download file request resolves scoped headers and range streaming`() {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(206)
                    .addHeader("Content-Type", "video/mp4")
                    .addHeader("Content-Length", "8")
                    .addHeader("Content-Range", "bytes 0-7/14")
                    .addHeader("Content-Disposition", "attachment; filename=\"copy.mp4\"")
                    .addHeader("Accept-Ranges", "bytes")
                    .body("prepared")
                    .build()
            )
            server.start()
            val resolver = resolver(server.url("/mariner/").toString())
            val request = resolver.downloadFileRequest("download/1")

            assertEquals(
                server.url("/mariner/api/v1/downloads/download%2F1/file").toString(),
                request.urlString
            )
            assertEquals("Bearer session-token", request.header("Authorization"))
            assertEquals("device-token", request.header("X-Mariner-Device"))
            assertEquals("fr-CA", request.header("Accept-Language"))

            resolver.mediaHttpClient().newCall(
                requestBuilder(request).header("Range", "bytes=0-7").build()
            ).execute().use { response ->
                assertEquals(206, response.code)
                assertEquals("video/mp4", response.header("Content-Type"))
                assertEquals("bytes 0-7/14", response.header("Content-Range"))
                assertEquals(
                    "attachment; filename=\"copy.mp4\"",
                    response.header("Content-Disposition")
                )
                assertEquals("bytes", response.header("Accept-Ranges"))
                assertEquals("prepared", response.body.string())
            }

            val recorded = server.takeRequest()
            assertEquals("/mariner/api/v1/downloads/download%2F1/file", recorded.target)
            assertEquals("bytes=0-7", recorded.headers["Range"])
            assertEquals("Bearer session-token", recorded.headers["Authorization"])
            assertEquals("device-token", recorded.headers["X-Mariner-Device"])
            assertEquals("fr-CA", recorded.headers["Accept-Language"])
        }
    }

    @Test
    fun `original download request resolves attachment streaming with scoped headers`() {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "video/x-matroska")
                    .addHeader("Content-Length", "12")
                    .addHeader("Content-Disposition", "attachment; filename=\"original.mkv\"")
                    .addHeader("Accept-Ranges", "bytes")
                    .body("source bytes")
                    .build()
            )
            server.start()
            val resolver = resolver(server.url("/mariner/").toString())
            val request = resolver.originalDownloadRequest("item/1")

            assertEquals(
                server.url("/mariner/api/v1/items/item%2F1/download/original").toString(),
                request.urlString
            )
            assertEquals("Bearer session-token", request.header("Authorization"))
            assertEquals("device-token", request.header("X-Mariner-Device"))
            assertEquals("fr-CA", request.header("Accept-Language"))

            resolver.mediaHttpClient().newCall(requestBuilder(request).build())
                .execute()
                .use { response ->
                    assertEquals(200, response.code)
                    assertEquals("video/x-matroska", response.header("Content-Type"))
                    assertEquals(
                        "attachment; filename=\"original.mkv\"",
                        response.header("Content-Disposition")
                    )
                    assertEquals("bytes", response.header("Accept-Ranges"))
                    assertEquals("source bytes", response.body.string())
                }

            val recorded = server.takeRequest()
            assertEquals("/mariner/api/v1/items/item%2F1/download/original", recorded.target)
            assertEquals("Bearer session-token", recorded.headers["Authorization"])
            assertEquals("device-token", recorded.headers["X-Mariner-Device"])
            assertEquals("fr-CA", recorded.headers["Accept-Language"])
        }
    }

    @Test
    fun `download media transport surfaces 409 not ready without retrying`() {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(409)
                    .addHeader("Content-Type", "application/json")
                    .body("""{"code":"conflict","message":"download is still being prepared"}""")
                    .build()
            )
            server.start()
            val resolver = resolver(server.url("/").toString())
            val request = resolver.downloadFileRequest("download-1")

            resolver.mediaHttpClient().newCall(requestBuilder(request).build())
                .execute()
                .use { response ->
                    assertEquals(409, response.code)
                    assertEquals(
                        """{"code":"conflict","message":"download is still being prepared"}""",
                        response.body.string()
                    )
                }
            assertEquals(1, server.requestCount)
            val recorded = server.takeRequest()
            assertEquals("/api/v1/downloads/download-1/file", recorded.target)
            assertEquals("Bearer session-token", recorded.headers["Authorization"])
        }
    }

    @Test
    fun `download media requests redact header values from text`() {
        val resolver = resolver("https://media.example.com/mariner/")
        val fileRequest = resolver.downloadFileRequest("download-1")
        val originalRequest = resolver.originalDownloadRequest("item-1")

        listOf(fileRequest, originalRequest).forEach { request ->
            val rendered = request.toString()
            assertFalse(rendered.contains("session-token"))
            assertFalse(rendered.contains("device-token"))
            assertFalse(rendered.contains("Bearer"))
            assertTrue(rendered.contains("MediaRequest"))
            assertTrue(rendered.contains("Authorization"))
        }
    }

    @Test
    fun `cross origin redirects and out of scope download urls receive no credentials`() {
        MockWebServer().use { allowed ->
            MockWebServer().use { other ->
                allowed.start()
                other.start()
                allowed.enqueue(
                    MockResponse.Builder()
                        .code(302)
                        .addHeader("Location", other.url("/copy.mp4").toString())
                        .build()
                )
                other.enqueue(
                    MockResponse.Builder()
                        .code(206)
                        .addHeader("Content-Type", "video/mp4")
                        .addHeader("Content-Disposition", "attachment; filename=\"copy.mp4\"")
                        .body("copy")
                        .build()
                )
                val resolver = resolver(allowed.url("/mariner/").toString())
                val request = resolver.downloadFileRequest("download-1")

                resolver.mediaHttpClient().newCall(requestBuilder(request).build())
                    .execute()
                    .use { response -> assertEquals(206, response.code) }

                val first = allowed.takeRequest()
                assertEquals("/mariner/api/v1/downloads/download-1/file", first.target)
                assertEquals("Bearer session-token", first.headers["Authorization"])
                assertEquals("device-token", first.headers["X-Mariner-Device"])
                assertEquals("fr-CA", first.headers["Accept-Language"])
                val second = other.takeRequest()
                assertEquals("/copy.mp4", second.target)
                assertNull(second.headers["Authorization"])
                assertNull(second.headers["X-Mariner-Device"])
                assertNull(second.headers["Accept-Language"])

                val crossOrigin = resolver.resolve(other.url("/downloads/d/file").toString())
                val outOfMount = resolver.resolve(
                    allowed.url("/other/api/v1/downloads/d/file").toString()
                )
                val thirdParty = resolver.resolve("https://cdn.example.com/downloads/d/file")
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
    fun `same origin redirect outside the mount strips download credentials`() {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(
                MockResponse.Builder()
                    .code(302)
                    .addHeader("Location", server.url("/other/copy.mp4").toString())
                    .build()
            )
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "video/mp4")
                    .body("copy")
                    .build()
            )
            val resolver = resolver(server.url("/mariner/").toString())
            val request = resolver.originalDownloadRequest("item-1")

            resolver.mediaHttpClient().newCall(requestBuilder(request).build())
                .execute()
                .use { response -> assertEquals(200, response.code) }

            val first = server.takeRequest()
            assertEquals("/mariner/api/v1/items/item-1/download/original", first.target)
            assertEquals("Bearer session-token", first.headers["Authorization"])
            val second = server.takeRequest()
            assertEquals("/other/copy.mp4", second.target)
            assertNull(second.headers["Authorization"])
            assertNull(second.headers["X-Mariner-Device"])
            assertNull(second.headers["Accept-Language"])
        }
    }

    @Test
    fun `download media helpers validate ids and share the client mount`() {
        MockWebServer().use { server ->
            server.start()
            val client = MarinerApiClient(
                server.url("/mariner/").toString(),
                credentials = credentials,
                languageProvider = { "ar-SA" }
            )

            val fileRequest = client.mediaRequests.downloadFileRequest("download-1")
            val originalRequest = client.mediaRequests.originalDownloadRequest("item-1")

            assertEquals(
                "/mariner/api/v1/downloads/download-1/file",
                fileRequest.url.encodedPath
            )
            assertEquals(
                "/mariner/api/v1/items/item-1/download/original",
                originalRequest.url.encodedPath
            )
            assertEquals("Bearer session-token", fileRequest.header("Authorization"))
            assertEquals("device-token", fileRequest.header("X-Mariner-Device"))
            assertEquals("ar-SA", fileRequest.header("Accept-Language"))
            assertEquals("Bearer session-token", originalRequest.header("Authorization"))
        }

        val resolver = resolver("https://media.example.com/mariner/")
        listOf("", "..", "../secret", "a\\b", "a%2Fb").forEach { unsafe ->
            listOf(
                runCatching { resolver.downloadFileRequest(unsafe) }.exceptionOrNull(),
                runCatching { resolver.originalDownloadRequest(unsafe) }.exceptionOrNull()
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
