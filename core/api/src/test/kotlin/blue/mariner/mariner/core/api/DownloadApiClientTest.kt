package blue.mariner.mariner.core.api

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadApiClientTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `downloads lists the caller records with scoped headers`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, "[${fixture("DownloadResponse")}]"))
            server.start()
            val client = client(server)

            val downloads = client.downloads()

            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/api/v1/downloads", request.target)
            assertEquals("Bearer session-token", request.headers["Authorization"])
            assertEquals("device-token", request.headers["X-Mariner-Device"])
            assertEquals("fr-CA", request.headers["Accept-Language"])
            assertEquals(1, downloads.size)
            val download = downloads.single()
            assertEquals("download-1", download.id)
            assertEquals("user-1", download.userId)
            assertEquals("item-1", download.mediaItemId)
            assertEquals("Sample Movie", download.title)
            assertEquals("Pixel 9", download.deviceLabel)
            assertEquals("ready", download.status)
            assertEquals("job-1", download.jobId)
            assertNotNull(download.progress)
            assertEquals(120_000L, download.progress?.done)
            assertEquals(240_000L, download.progress?.total)
            assertEquals("bytes", download.progress?.unit)
            assertEquals(50.0, download.progress?.percent ?: 0.0, 0.0)
            assertEquals(240.5, download.progress?.rate ?: 0.0, 0.0)
            assertEquals("1080p", download.tierName)
            assertEquals("mp4", download.container)
            assertEquals("hevc", download.videoCodec)
            assertEquals("aac", download.audioCodec)
            assertEquals("subtitle-1", download.subtitleTrackId)
            assertTrue(download.hdr)
            assertEquals("hdr10", download.deliveredMode)
            assertEquals(14_800_000L, download.fileSize)
            assertEquals(15_000_000L, download.estimatedBytes)
            assertEquals(1_704_067_200L, download.createdAt)
            assertEquals(1_704_067_320L, download.readyAt)
            assertEquals(1_704_153_600L, download.expiresAt)
        }
    }

    @Test
    fun `download options sends escaped item path and decodes tiers codecs original`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, fixture("DownloadOptionsResponse")))
            server.start()
            val client = client(server)

            val options = client.downloadOptions("item/1?raw")

            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/api/v1/items/item%2F1%3Fraw/download/options", request.target)
            assertEquals("Bearer session-token", request.headers["Authorization"])
            assertEquals("device-token", request.headers["X-Mariner-Device"])
            assertEquals("fr-CA", request.headers["Accept-Language"])
            assertTrue(options.hdrAvailable)
            assertEquals(1, options.tiers.size)
            assertEquals("720p", options.tiers.single().name)
            assertEquals(1280L, options.tiers.single().width)
            assertEquals(720L, options.tiers.single().height)
            assertEquals(2800L, options.tiers.single().videoBitrateKbps)
            assertEquals(1, options.codecs.size)
            assertEquals("h264", options.codecs.single().videoCodec)
            assertEquals("mp4", options.codecs.single().container)
            assertEquals("H.264", options.codecs.single().label)
            assertTrue(options.codecs.single().hardware)
            val original = options.original
            assertNotNull(original)
            assertEquals("Sample.Movie.mkv", original?.filename)
            assertEquals(123_456_789L, original?.sizeBytes)
            assertEquals("video/x-matroska", original?.contentType)
            assertEquals("matroska", original?.container)
            assertEquals("hevc", original?.videoCodec)
            assertEquals("aac", original?.audioCodec)
            assertEquals(7200.0, original?.durationSeconds ?: 0.0, 0.0)
        }
    }

    @Test
    fun `request download posts verified body and accepts 202 response`() = runTest {
        MockWebServer().use { server ->
            repeat(3) { server.enqueue(jsonResponse(202, fixture("DownloadResponse"))) }
            server.start()
            val client = client(server)

            val full = client.requestDownload(
                "item/1",
                DownloadRequest(
                    tier = "1080p",
                    videoCodec = "hevc",
                    subtitleTrackId = "subtitle-1",
                    hdr = true
                )
            )
            val defaults = client.requestDownload("item-1")
            val tierOnly = client.requestDownload("item-2", DownloadRequest(tier = "720p"))

            val first = server.takeRequest()
            assertEquals("POST", first.method)
            assertEquals("/api/v1/items/item%2F1/download", first.target)
            assertEquals("Bearer session-token", first.headers["Authorization"])
            assertEquals("device-token", first.headers["X-Mariner-Device"])
            assertEquals(
                "application/json",
                first.headers["Content-Type"]?.substringBefore(';')
            )
            val body = json.parseToJsonElement(checkNotNull(first.body).utf8()).jsonObject
            assertEquals(setOf("tier", "video_codec", "subtitle_track_id", "hdr"), body.keys)
            assertEquals("1080p", body.getValue("tier").jsonPrimitive.content)
            assertEquals("hevc", body.getValue("video_codec").jsonPrimitive.content)
            assertEquals("subtitle-1", body.getValue("subtitle_track_id").jsonPrimitive.content)
            assertTrue(body.getValue("hdr").jsonPrimitive.content.toBoolean())
            assertEquals("download-1", full.id)
            assertEquals("ready", full.status)

            val second = server.takeRequest()
            assertEquals("/api/v1/items/item-1/download", second.target)
            val defaultBody = json.parseToJsonElement(
                checkNotNull(second.body).utf8()
            ).jsonObject
            assertTrue(defaultBody.isEmpty())
            assertEquals("download-1", defaults.id)

            val third = server.takeRequest()
            assertEquals("/api/v1/items/item-2/download", third.target)
            val tierBody = json.parseToJsonElement(checkNotNull(third.body).utf8()).jsonObject
            assertEquals(setOf("tier"), tierBody.keys)
            assertEquals("720p", tierBody.getValue("tier").jsonPrimitive.content)
            assertEquals("download-1", tierOnly.id)
        }
    }

    @Test
    fun `cancel and retry post escaped download paths and decode 200 state`() = runTest {
        MockWebServer().use { server ->
            repeat(2) { server.enqueue(jsonResponse(200, fixture("DownloadResponse"))) }
            server.start()
            val client = client(server)

            val cancelled = client.cancelDownload("download/1")
            val retried = client.retryDownload("download/2")

            val cancelRequest = server.takeRequest()
            assertEquals("POST", cancelRequest.method)
            assertEquals("/api/v1/downloads/download%2F1/cancel", cancelRequest.target)
            assertEquals("Bearer session-token", cancelRequest.headers["Authorization"])
            assertEquals("download-1", cancelled.id)
            val retryRequest = server.takeRequest()
            assertEquals("POST", retryRequest.method)
            assertEquals("/api/v1/downloads/download%2F2/retry", retryRequest.target)
            assertEquals("device-token", retryRequest.headers["X-Mariner-Device"])
            assertEquals("fr-CA", retryRequest.headers["Accept-Language"])
            assertEquals("download-1", retried.id)
        }
    }

    @Test
    fun `delete download sends delete and accepts 204 empty body`() = runTest {
        MockWebServer().use { server ->
            repeat(2) { server.enqueue(MockResponse.Builder().code(204).build()) }
            server.start()
            val client = client(server)

            client.deleteDownload("download/1")
            client.deleteDownload("download-1")

            val first = server.takeRequest()
            assertEquals("DELETE", first.method)
            assertEquals("/api/v1/downloads/download%2F1", first.target)
            assertEquals("Bearer session-token", first.headers["Authorization"])
            assertEquals("device-token", first.headers["X-Mariner-Device"])
            val second = server.takeRequest()
            assertEquals("DELETE", second.method)
            assertEquals("/api/v1/downloads/download-1", second.target)
            assertEquals(2, server.requestCount)
        }
    }

    @Test
    fun `download actions map errors preserving server status message and code`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(500, """{"code":"internal_error","message":"boom"}"""))
            server.enqueue(
                jsonResponse(404, """{"code":"not_found","message":"item not found"}""")
            )
            server.enqueue(
                jsonResponse(
                    422,
                    """{"code":"unprocessable_entity","message":"item must be probed first"}"""
                )
            )
            server.enqueue(
                jsonResponse(409, """{"code":"conflict","message":"no active preparation"}""")
            )
            server.enqueue(jsonResponse(409, """{"code":"conflict","message":"already ready"}"""))
            server.enqueue(
                jsonResponse(422, """{"code":"unprocessable_entity","message":"invalid id"}""")
            )
            server.start()
            val client = client(server)

            assertEquals(
                MarinerError.Server(500, "boom", "internal_error"),
                runCatching { client.downloads() }.exceptionOrNull()
            )
            assertEquals(
                MarinerError.Server(404, "item not found", "not_found"),
                runCatching { client.downloadOptions("item-1") }.exceptionOrNull()
            )
            assertEquals(
                MarinerError.Server(422, "item must be probed first", "unprocessable_entity"),
                runCatching { client.requestDownload("item-1") }.exceptionOrNull()
            )
            assertEquals(
                MarinerError.Server(409, "no active preparation", "conflict"),
                runCatching { client.cancelDownload("download-1") }.exceptionOrNull()
            )
            assertEquals(
                MarinerError.Server(409, "already ready", "conflict"),
                runCatching { client.retryDownload("download-1") }.exceptionOrNull()
            )
            assertEquals(
                MarinerError.Server(422, "invalid id", "unprocessable_entity"),
                runCatching { client.deleteDownload("bad-id") }.exceptionOrNull()
            )
        }
    }

    @Test
    fun `download endpoints map 401 responses to Unauthorized`() = runTest {
        MockWebServer().use { server ->
            repeat(6) {
                server.enqueue(
                    jsonResponse(
                        401,
                        """{"code":"unauthorized","message":"authentication required"}"""
                    )
                )
            }
            server.start()
            val client = client(server)

            assertUnauthorized { client.downloads() }
            assertUnauthorized { client.downloadOptions("item-1") }
            assertUnauthorized { client.requestDownload("item-1") }
            assertUnauthorized { client.cancelDownload("download-1") }
            assertUnauthorized { client.retryDownload("download-1") }
            assertUnauthorized { client.deleteDownload("download-1") }
        }
    }

    @Test
    fun `download path parameters reject traversal before sending a request`() = runTest {
        MockWebServer().use { server ->
            server.start()
            val client = client(server)

            listOf("", "..", "../secret", "a\\b", "a%2Fb").forEach { unsafe ->
                assertRejected { client.downloadOptions(unsafe) }
                assertRejected { client.requestDownload(unsafe) }
                assertRejected { client.cancelDownload(unsafe) }
                assertRejected { client.retryDownload(unsafe) }
                assertRejected { client.deleteDownload(unsafe) }
            }
            assertEquals(0, server.requestCount)
        }
    }

    @Test
    fun `download cancellation is preserved instead of mapping to a network error`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(202)
                    .addHeader("Content-Type", "application/json")
                    .body(fixture("DownloadResponse"))
                    .headersDelay(5, TimeUnit.SECONDS)
                    .build()
            )
            server.start()
            val client = client(server)
            val deferred = async(Dispatchers.IO) { client.requestDownload("item-1") }
            val request = withContext(Dispatchers.IO) {
                server.takeRequest(2, TimeUnit.SECONDS)
            }
            assertNotNull(request)
            deferred.cancel()

            val error = try {
                deferred.await()
                null
            } catch (cancellation: CancellationException) {
                cancellation
            }

            assertTrue(error is CancellationException)
        }
    }

    private suspend fun assertUnauthorized(block: suspend () -> Unit) {
        val error = runCatching { block() }.exceptionOrNull()
        assertEquals(MarinerError.Unauthorized(), error)
    }

    private suspend fun assertRejected(block: suspend () -> Unit) {
        val error = runCatching { block() }.exceptionOrNull()
        assertTrue(
            "expected IllegalArgumentException but was $error",
            error is IllegalArgumentException
        )
    }

    private fun client(server: MockWebServer): MarinerApiClient = MarinerApiClient(
        server.url("/").toString(),
        credentials = AuthCredentialsProvider {
            AuthCredentials(sessionToken = "session-token", deviceToken = "device-token")
        },
        languageProvider = { "fr-CA" }
    )

    private fun jsonResponse(code: Int, body: String): MockResponse = MockResponse.Builder()
        .code(code)
        .addHeader("Content-Type", "application/json")
        .body(body)
        .build()

    private fun fixture(name: String): String = fixtures().getValue(name).toString()

    private fun fixtures(): JsonObject {
        val stream = checkNotNull(
            javaClass.classLoader?.getResourceAsStream("contracts/openapi-dto-fixtures.json")
        ) { "missing contract fixtures" }
        return json.parseToJsonElement(stream.bufferedReader().use { it.readText() }).jsonObject
    }
}
