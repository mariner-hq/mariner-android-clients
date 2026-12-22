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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerExtrasApiClientTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `subtitles lists tracks with escaped item path and scoped headers`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, "[${fixture("SubtitleResponse")}]"))
            server.start()
            val client = client(server)

            val tracks = client.subtitles("item/1?raw")

            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/api/v1/items/item%2F1%3Fraw/subtitles", request.target)
            assertEquals("Bearer session-token", request.headers["Authorization"])
            assertEquals("device-token", request.headers["X-Mariner-Device"])
            assertEquals("fr-CA", request.headers["Accept-Language"])
            assertNull(request.headers["Accept"])
            assertEquals(1, tracks.size)
            val track = tracks.single()
            assertEquals("subtitle-1", track.id)
            assertEquals("item-1", track.mediaItemId)
            assertEquals("eng", track.language)
            assertEquals("English", track.title)
            assertEquals("vtt", track.format)
            assertEquals("embedded", track.source)
            assertTrue(track.servable)
            assertFalse(track.burnable)
            assertFalse(track.forced)
            assertTrue(track.isDefault)
            assertFalse(track.hearingImpaired)
            assertEquals(2L, track.trackIndex)
            assertEquals(1_704_067_200L, track.createdAt)
            assertEquals(1_704_067_200L, track.updatedAt)
        }
    }

    @Test
    fun `search subtitles returns provider candidates without query parameters`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                jsonResponse(200, "[${fixture("SubtitleCandidateResponse")}]")
            )
            server.start()
            val client = client(server)

            val candidates = client.searchSubtitles("item-1")

            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/api/v1/items/item-1/subtitles/search", request.target)
            assertEquals("Bearer session-token", request.headers["Authorization"])
            assertEquals("device-token", request.headers["X-Mariner-Device"])
            val candidate = candidates.single()
            assertEquals("opensubtitles", candidate.provider)
            assertEquals("file-1", candidate.providerFileId)
            assertEquals("eng", candidate.language)
            assertEquals("srt", candidate.format)
            assertEquals("English", candidate.title)
            assertEquals("Sample.Movie.2024.1080p", candidate.releaseName)
            assertFalse(candidate.hearingImpaired)
            assertFalse(candidate.forced)
            assertEquals(1200L, candidate.downloads)
            assertEquals(23.976, candidate.fps ?: 0.0, 0.0)
            assertEquals("uploader-1", candidate.uploader)
            assertEquals(2024L, candidate.year)
        }
    }

    @Test
    fun `preview subtitle posts candidate and returns webvtt text`() = runTest {
        MockWebServer().use { server ->
            val vtt = "WEBVTT\n\n00:00:01.000 --> 00:00:03.000\nHello\n"
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "text/vtt; charset=utf-8")
                    .addHeader("Cache-Control", "no-store")
                    .body(vtt)
                    .build()
            )
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "text/vtt; charset=utf-8")
                    .body(vtt)
                    .build()
            )
            server.start()
            val client = client(server)

            val full = client.previewSubtitle(
                "item/1",
                SubtitleDownloadRequest(
                    provider = "opensubtitles",
                    providerFileId = "file-1",
                    language = "eng",
                    title = "English",
                    releaseName = "Sample.Movie.2024.1080p",
                    forced = true,
                    hearingImpaired = true
                )
            )
            val minimal = client.previewSubtitle(
                "item-2",
                SubtitleDownloadRequest(
                    provider = "opensubtitles",
                    providerFileId = "file-2"
                )
            )

            assertEquals(vtt, full)
            assertEquals(vtt, minimal)
            val first = server.takeRequest()
            assertEquals("POST", first.method)
            assertEquals("/api/v1/items/item%2F1/subtitles/preview", first.target)
            assertEquals("Bearer session-token", first.headers["Authorization"])
            assertEquals("device-token", first.headers["X-Mariner-Device"])
            assertEquals("text/vtt, text/plain", first.headers["Accept"])
            assertEquals(
                "application/json",
                first.headers["Content-Type"]?.substringBefore(';')
            )
            val body = json.parseToJsonElement(checkNotNull(first.body).utf8()).jsonObject
            assertEquals(
                setOf(
                    "provider",
                    "provider_file_id",
                    "language",
                    "title",
                    "release_name",
                    "forced",
                    "hearing_impaired"
                ),
                body.keys
            )
            assertEquals("opensubtitles", body.getValue("provider").jsonPrimitive.content)
            assertEquals("file-1", body.getValue("provider_file_id").jsonPrimitive.content)
            assertEquals("eng", body.getValue("language").jsonPrimitive.content)
            assertEquals("English", body.getValue("title").jsonPrimitive.content)
            assertEquals(
                "Sample.Movie.2024.1080p",
                body.getValue("release_name").jsonPrimitive.content
            )
            assertTrue(body.getValue("forced").jsonPrimitive.content.toBoolean())
            assertTrue(body.getValue("hearing_impaired").jsonPrimitive.content.toBoolean())

            val second = server.takeRequest()
            assertEquals("/api/v1/items/item-2/subtitles/preview", second.target)
            assertEquals("text/vtt, text/plain", second.headers["Accept"])
            val minimalBody = json.parseToJsonElement(
                checkNotNull(second.body).utf8()
            ).jsonObject
            assertEquals(setOf("provider", "provider_file_id"), minimalBody.keys)
        }
    }

    @Test
    fun `download subtitle posts candidate and decodes the stored track`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, fixture("SubtitleResponse")))
            server.start()
            val client = client(server)

            val track = client.downloadSubtitle(
                "item/1",
                SubtitleDownloadRequest(
                    provider = "opensubtitles",
                    providerFileId = "file-1",
                    language = "eng",
                    forced = true
                )
            )

            val request = server.takeRequest()
            assertEquals("POST", request.method)
            assertEquals("/api/v1/items/item%2F1/subtitles/download", request.target)
            assertEquals("Bearer session-token", request.headers["Authorization"])
            val body = json.parseToJsonElement(checkNotNull(request.body).utf8()).jsonObject
            assertEquals(
                setOf("provider", "provider_file_id", "language", "forced"),
                body.keys
            )
            assertEquals("opensubtitles", body.getValue("provider").jsonPrimitive.content)
            assertEquals("file-1", body.getValue("provider_file_id").jsonPrimitive.content)
            assertEquals("eng", body.getValue("language").jsonPrimitive.content)
            assertTrue(body.getValue("forced").jsonPrimitive.content.toBoolean())
            assertEquals("subtitle-1", track.id)
            assertEquals("vtt", track.format)
            assertEquals("embedded", track.source)
            assertTrue(track.servable)
        }
    }

    @Test
    fun `delete subtitle sends delete with both escaped path segments and accepts 204`() = runTest {
        MockWebServer().use { server ->
            repeat(2) { server.enqueue(MockResponse.Builder().code(204).build()) }
            server.start()
            val client = client(server)

            client.deleteSubtitle("item/1", "track/1")
            client.deleteSubtitle("item-2", "track-2")

            val first = server.takeRequest()
            assertEquals("DELETE", first.method)
            assertEquals("/api/v1/items/item%2F1/subtitles/track%2F1", first.target)
            assertEquals("Bearer session-token", first.headers["Authorization"])
            assertEquals("device-token", first.headers["X-Mariner-Device"])
            val second = server.takeRequest()
            assertEquals("DELETE", second.method)
            assertEquals("/api/v1/items/item-2/subtitles/track-2", second.target)
            assertEquals("fr-CA", second.headers["Accept-Language"])
        }
    }

    @Test
    fun `markers returns item markers and analysis status`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, fixture("MarkersResponse")))
            server.enqueue(
                jsonResponse(200, """{"markers":[],"analysis_status":"pending"}""")
            )
            server.start()
            val client = client(server)

            val markers = client.markers("item/1")
            val pending = client.markers("item-2")

            val first = server.takeRequest()
            assertEquals("GET", first.method)
            assertEquals("/api/v1/items/item%2F1/markers", first.target)
            assertEquals("Bearer session-token", first.headers["Authorization"])
            assertEquals("completed", markers.analysisStatus)
            val marker = markers.markers.single()
            assertEquals("marker-1", marker.id)
            assertEquals("intro", marker.kind)
            assertEquals(5.0, marker.startSeconds, 0.0)
            assertEquals(95.0, marker.endSeconds ?: 0.0, 0.0)
            assertEquals("Opening", marker.title)
            assertEquals("manual", marker.source)
            assertEquals(0.9, marker.confidence ?: 0.0, 0.0)

            val second = server.takeRequest()
            assertEquals("/api/v1/items/item-2/markers", second.target)
            assertTrue(pending.markers.isEmpty())
            assertEquals("pending", pending.analysisStatus)
        }
    }

    @Test
    fun `trickplay returns manifest with frame grid offsets`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, fixture("TrickplayManifestResponse")))
            server.start()
            val client = client(server)

            val manifest = client.trickplay("item/1")

            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/api/v1/items/item%2F1/trickplay", request.target)
            assertEquals("Bearer session-token", request.headers["Authorization"])
            assertEquals("device-token", request.headers["X-Mariner-Device"])
            assertEquals(
                "/api/v1/items/item-1/trickplay/sprite.jpg",
                manifest.spriteUrl
            )
            assertEquals(320L, manifest.thumbWidth)
            assertEquals(180L, manifest.thumbHeight)
            assertEquals(5L, manifest.tileColumns)
            assertEquals(2L, manifest.tileRows)
            assertEquals(10L, manifest.intervalSeconds)
            assertEquals(2L, manifest.frameCount)
            assertEquals(2, manifest.frames.size)
            assertEquals(0.0, manifest.frames[0].timestamp, 0.0)
            assertEquals(0L, manifest.frames[0].x)
            assertEquals(0L, manifest.frames[0].y)
            assertEquals(10.0, manifest.frames[1].timestamp, 0.0)
            assertEquals(320L, manifest.frames[1].x)
            assertEquals(0L, manifest.frames[1].y)
        }
    }

    @Test
    fun `next up returns the next episode or null for 204`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, fixture("ItemDetail")))
            server.enqueue(MockResponse.Builder().code(204).build())
            server.start()
            val client = client(server)

            val next = client.nextUp("item/1")
            val none = client.nextUp("item-2")

            val first = server.takeRequest()
            assertEquals("GET", first.method)
            assertEquals("/api/v1/items/item%2F1/next-up", first.target)
            assertEquals("Bearer session-token", first.headers["Authorization"])
            assertEquals("device-token", first.headers["X-Mariner-Device"])
            assertNotNull(next)
            assertEquals("item-1", next?.id)
            assertEquals("Sample Movie", next?.title)
            val second = server.takeRequest()
            assertEquals("GET", second.method)
            assertEquals("/api/v1/items/item-2/next-up", second.target)
            assertNull(none)
        }
    }

    @Test
    fun `player extras map errors preserving server status message and code`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                jsonResponse(404, """{"code":"not_found","message":"item not found"}""")
            )
            server.enqueue(
                jsonResponse(
                    422,
                    """{"code":"unprocessable_entity","message":"subtitle download is not enabled"}"""
                )
            )
            server.enqueue(
                jsonResponse(
                    422,
                    """{"code":"unprocessable_entity","message":"subtitle download is not enabled"}"""
                )
            )
            server.enqueue(
                jsonResponse(
                    429,
                    """{"code":"too_many_requests","message":"too many downloaded subtitles"}"""
                )
            )
            server.enqueue(
                jsonResponse(
                    422,
                    """{"code":"unprocessable_entity","message":"track is not downloaded"}"""
                )
            )
            server.enqueue(
                jsonResponse(
                    503,
                    """{"code":"service_unavailable","message":"markers are not configured"}"""
                )
            )
            server.enqueue(
                jsonResponse(404, """{"code":"not_found","message":"trickplay not found"}""")
            )
            server.enqueue(
                jsonResponse(404, """{"code":"not_found","message":"item not found"}""")
            )
            server.start()
            val client = client(server)
            val request = SubtitleDownloadRequest("opensubtitles", "file-1")

            assertEquals(
                MarinerError.Server(404, "item not found", "not_found"),
                runCatching { client.subtitles("item-1") }.exceptionOrNull()
            )
            assertEquals(
                MarinerError.Server(
                    422,
                    "subtitle download is not enabled",
                    "unprocessable_entity"
                ),
                runCatching { client.searchSubtitles("item-1") }.exceptionOrNull()
            )
            assertEquals(
                MarinerError.Server(
                    422,
                    "subtitle download is not enabled",
                    "unprocessable_entity"
                ),
                runCatching { client.previewSubtitle("item-1", request) }.exceptionOrNull()
            )
            assertEquals(
                MarinerError.Server(
                    429,
                    "too many downloaded subtitles",
                    "too_many_requests"
                ),
                runCatching { client.downloadSubtitle("item-1", request) }.exceptionOrNull()
            )
            assertEquals(
                MarinerError.Server(
                    422,
                    "track is not downloaded",
                    "unprocessable_entity"
                ),
                runCatching {
                    client.deleteSubtitle("item-1", "subtitle-1")
                }.exceptionOrNull()
            )
            assertEquals(
                MarinerError.Server(
                    503,
                    "markers are not configured",
                    "service_unavailable"
                ),
                runCatching { client.markers("item-1") }.exceptionOrNull()
            )
            assertEquals(
                MarinerError.Server(404, "trickplay not found", "not_found"),
                runCatching { client.trickplay("item-1") }.exceptionOrNull()
            )
            assertEquals(
                MarinerError.Server(404, "item not found", "not_found"),
                runCatching { client.nextUp("item-1") }.exceptionOrNull()
            )
        }
    }

    @Test
    fun `player extras map 401 responses to Unauthorized`() = runTest {
        MockWebServer().use { server ->
            repeat(8) {
                server.enqueue(
                    jsonResponse(
                        401,
                        """{"code":"unauthorized","message":"authentication required"}"""
                    )
                )
            }
            server.start()
            val client = client(server)
            val request = SubtitleDownloadRequest("opensubtitles", "file-1")

            assertUnauthorized { client.subtitles("item-1") }
            assertUnauthorized { client.searchSubtitles("item-1") }
            assertUnauthorized { client.previewSubtitle("item-1", request) }
            assertUnauthorized { client.downloadSubtitle("item-1", request) }
            assertUnauthorized { client.deleteSubtitle("item-1", "subtitle-1") }
            assertUnauthorized { client.markers("item-1") }
            assertUnauthorized { client.trickplay("item-1") }
            assertUnauthorized { client.nextUp("item-1") }
        }
    }

    @Test
    fun `empty response bodies map to Decoding errors`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "application/json")
                    .body("")
                    .build()
            )
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "text/vtt; charset=utf-8")
                    .body("")
                    .build()
            )
            server.start()
            val client = client(server)
            val request = SubtitleDownloadRequest("opensubtitles", "file-1")

            val listError = runCatching { client.subtitles("item-1") }.exceptionOrNull()
            assertTrue("expected Decoding but was $listError", listError is MarinerError.Decoding)
            val previewError = runCatching {
                client.previewSubtitle("item-1", request)
            }.exceptionOrNull()
            assertTrue(
                "expected Decoding but was $previewError",
                previewError is MarinerError.Decoding
            )
        }
    }

    @Test
    fun `player extras reject unsafe path parameters before sending a request`() = runTest {
        MockWebServer().use { server ->
            server.start()
            val client = client(server)
            val request = SubtitleDownloadRequest("opensubtitles", "file-1")

            listOf("", "..", "../secret", "a\\b", "a%2Fb").forEach { unsafe ->
                assertRejected { client.subtitles(unsafe) }
                assertRejected { client.searchSubtitles(unsafe) }
                assertRejected { client.previewSubtitle(unsafe, request) }
                assertRejected { client.downloadSubtitle(unsafe, request) }
                assertRejected { client.markers(unsafe) }
                assertRejected { client.trickplay(unsafe) }
                assertRejected { client.nextUp(unsafe) }
                assertRejected { client.deleteSubtitle(unsafe, "track-1") }
                assertRejected { client.deleteSubtitle("item-1", unsafe) }
            }
            assertEquals(0, server.requestCount)
        }
    }

    @Test
    fun `player extras preserve cancellation instead of mapping to a network error`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "text/vtt; charset=utf-8")
                    .body("WEBVTT")
                    .headersDelay(5, TimeUnit.SECONDS)
                    .build()
            )
            server.start()
            val client = client(server)
            val request = SubtitleDownloadRequest("opensubtitles", "file-1")
            val deferred = async(Dispatchers.IO) {
                client.previewSubtitle("item-1", request)
            }
            val received = withContext(Dispatchers.IO) {
                server.takeRequest(2, TimeUnit.SECONDS)
            }
            assertNotNull(received)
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
