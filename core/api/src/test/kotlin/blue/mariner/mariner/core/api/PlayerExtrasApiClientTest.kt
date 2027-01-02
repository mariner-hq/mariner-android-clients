package blue.mariner.mariner.core.api

import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerExtrasApiClientTest {
    @Test
    fun `subtitles lists tracks with escaped item path and scoped headers`() = apiTest {
        server.enqueue(jsonResponse(200, "[${fixture("SubtitleResponse")}]"))

        val tracks = client.subtitles("item/1?raw")

        val request = server.expectRequest("GET", "/api/v1/items/item%2F1%3Fraw/subtitles")
        request.assertScopedHeaders()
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

    @Test
    fun `search subtitles returns provider candidates without query parameters`() = apiTest {
        server.enqueue(
            jsonResponse(200, "[${fixture("SubtitleCandidateResponse")}]")
        )

        val candidates = client.searchSubtitles("item-1")

        val request = server.expectRequest("GET", "/api/v1/items/item-1/subtitles/search")
        request.assertAuthenticated()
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

    @Test
    fun `preview subtitle posts candidate and returns webvtt text`() = apiTest {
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
        val first = server.expectRequest("POST", "/api/v1/items/item%2F1/subtitles/preview")
        first.assertAuthenticated()
        assertEquals("text/vtt, text/plain", first.headers["Accept"])
        assertEquals(
            "application/json",
            first.headers["Content-Type"]?.substringBefore(';')
        )
        val body = first.jsonBody()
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
        val minimalBody = second.jsonBody()
        assertEquals(setOf("provider", "provider_file_id"), minimalBody.keys)
    }

    @Test
    fun `download subtitle posts candidate and decodes the stored track`() = apiTest {
        server.enqueue(jsonResponse(200, fixture("SubtitleResponse")))

        val track = client.downloadSubtitle(
            "item/1",
            SubtitleDownloadRequest(
                provider = "opensubtitles",
                providerFileId = "file-1",
                language = "eng",
                forced = true
            )
        )

        val request = server.expectRequest("POST", "/api/v1/items/item%2F1/subtitles/download")
        assertEquals("Bearer session-token", request.headers["Authorization"])
        val body = request.jsonBody()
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

    @Test
    fun `delete subtitle sends delete with both escaped path segments and accepts 204`() = apiTest {
        repeat(2) { server.enqueue(MockResponse.Builder().code(204).build()) }

        client.deleteSubtitle("item/1", "track/1")
        client.deleteSubtitle("item-2", "track-2")

        val first = server.expectRequest("DELETE", "/api/v1/items/item%2F1/subtitles/track%2F1")
        first.assertAuthenticated()
        val second = server.expectRequest("DELETE", "/api/v1/items/item-2/subtitles/track-2")
        assertEquals("fr-CA", second.headers["Accept-Language"])
    }

    @Test
    fun `unmarked movie loads empty but missing analysis status fails decoding`() = apiTest {
        server.enqueue(jsonResponse(200, """{"markers":[],"analysis_status":"completed"}"""))
        server.enqueue(jsonResponse(200, """{"markers":[]}"""))

        assertEquals(MarkersResponse(emptyList(), "completed"), client.markers("movie"))
        val error = runCatching { client.markers("movie") }.exceptionOrNull()
        assertTrue(error is MarinerError.Decoding)
    }

    @Test
    fun `markers returns item markers and analysis status`() = apiTest {
        server.enqueue(jsonResponse(200, fixture("MarkersResponse")))
        server.enqueue(
            jsonResponse(200, """{"markers":[],"analysis_status":"pending"}""")
        )

        val markers = client.markers("item/1")
        val pending = client.markers("item-2")

        val first = server.expectRequest("GET", "/api/v1/items/item%2F1/markers")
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

    @Test
    fun `trickplay returns manifest with frame grid offsets`() = apiTest {
        server.enqueue(jsonResponse(200, fixture("TrickplayManifestResponse")))

        val manifest = client.trickplay("item/1")

        val request = server.expectRequest("GET", "/api/v1/items/item%2F1/trickplay")
        request.assertAuthenticated()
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

    @Test
    fun `next up returns the next episode or null for 204`() = apiTest {
        server.enqueue(jsonResponse(200, fixture("ItemDetail")))
        server.enqueue(MockResponse.Builder().code(204).build())

        val next = client.nextUp("item/1")
        val none = client.nextUp("item-2")

        val first = server.expectRequest("GET", "/api/v1/items/item%2F1/next-up")
        first.assertAuthenticated()
        assertNotNull(next)
        assertEquals("item-1", next?.id)
        assertEquals("Sample Movie", next?.title)
        server.expectRequest("GET", "/api/v1/items/item-2/next-up")
        assertNull(none)
    }

    @Test
    fun `player extras map errors preserving server status message and code`() = apiTest {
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
                """{"code":"service_unavailable","message":"internal server error"}"""
            )
        )
        server.enqueue(
            jsonResponse(404, """{"code":"not_found","message":"trickplay not found"}""")
        )
        server.enqueue(
            jsonResponse(404, """{"code":"not_found","message":"item not found"}""")
        )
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
                "internal server error",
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

    @Test
    fun `player extras map 401 responses to Unauthorized`() = apiTest {
        repeat(8) {
            server.enqueue(unauthorizedResponse())
        }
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

    @Test
    fun `empty response bodies map to Decoding errors`() = apiTest {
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

    @Test
    fun `player extras reject unsafe path parameters before sending a request`() = apiTest {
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

    @Test
    fun `player extras preserve cancellation instead of mapping to a network error`() = apiTest {
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "text/vtt; charset=utf-8")
                .body("WEBVTT")
                .headersDelay(5, TimeUnit.SECONDS)
                .build()
        )
        val request = SubtitleDownloadRequest("opensubtitles", "file-1")
        assertCancelledInFlight { client.previewSubtitle("item-1", request) }
    }
}
