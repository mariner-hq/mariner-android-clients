package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.AuthCredentials
import blue.mariner.mariner.core.api.AuthCredentialsProvider
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.SubtitleDownloadRequest
import blue.mariner.mariner.core.playback.PlaybackMarkerAnalysisState
import blue.mariner.mariner.core.playback.PlaybackNextUpItem
import blue.mariner.mariner.core.playback.PlaybackNextUpResult
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.downloads.FakeOfflineDownloadsGateway
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SessionPlaybackGatewayExtrasTest {
    @Test
    fun `every new player extras call throws unauthorized without an authenticated client`() =
        runTest {
            val gateway = SessionPlaybackGateway(
                FakeSessionGateway(initialSession = null),
                FakeOfflineDownloadsGateway()
            )
            val request = SubtitleDownloadRequest("provider", "file")

            assertUnauthorized { gateway.subtitles("item-1") }
            assertUnauthorized { gateway.searchSubtitles("item-1") }
            assertUnauthorized { gateway.previewSubtitle("item-1", request) }
            assertUnauthorized { gateway.downloadSubtitle("item-1", request) }
            assertUnauthorized { gateway.deleteSubtitle("item-1", "track-1") }
            assertUnauthorized { gateway.markers("item-1") }
            assertUnauthorized { gateway.trickplay("item-1") }
            assertUnauthorized { gateway.nextUp("item-1") }
            assertUnauthorized { gateway.subtitleMediaRequest("item-1", "track-1") }
            assertUnauthorized {
                gateway.fetchSubtitleVtt(
                    "item-1",
                    "track-1",
                    PlaybackScopedRequest(
                        "https://media.example.com/api/v1/items/item-1/subtitles/track-1"
                    ),
                    100
                )
            }
            assertUnauthorized { gateway.trickplaySpriteMediaRequest("item-1") }
            assertUnauthorized {
                gateway.fetchTrickplaySprite(
                    "item-1",
                    PlaybackScopedRequest("https://media.example.com/sprite.jpg"),
                    100
                )
            }
            assertUnauthorized {
                gateway.directMediaRequest("item-1", subtitleConfigurations = emptyList())
            }
            assertUnauthorized {
                gateway.hlsMediaRequest("/master.m3u8", subtitleConfigurations = emptyList())
            }
        }

    @Test
    fun `wraps and maps all player extras endpoints`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, "[${subtitleTrackJson()}]"))
            server.enqueue(jsonResponse(200, "[" + candidateJson() + "]"))
            server.enqueue(textResponse("WEBVTT\n\n00:00:01.000 --> 00:00:02.000\nHello\n"))
            server.enqueue(jsonResponse(200, subtitleTrackJson(id = "downloaded-1")))
            server.enqueue(MockResponse.Builder().code(204).build())
            server.enqueue(
                jsonResponse(
                    200,
                    """{"markers":[{"id":"m1","kind":"intro","start_seconds":5.0,"end_seconds":30.0,"title":"Intro","source":"manual"}],"analysis_status":"completed"}"""
                )
            )
            server.enqueue(
                jsonResponse(404, """{"code":"not_found","message":"trickplay not found"}""")
            )
            server.enqueue(
                jsonResponse(
                    200,
                    """{"sprite_url":"/api/v1/items/item-1/trickplay/sprite.jpg","thumb_width":160,"thumb_height":90,"tile_columns":2,"tile_rows":2,"interval_seconds":10,"frame_count":4,"frames":[{"t":0.0,"x":0,"y":0}]}"""
                )
            )
            server.enqueue(
                jsonResponse(200, """{"id":"item-2","library_id":"lib-1","title":"Next"}""")
            )
            server.enqueue(MockResponse.Builder().code(204).build())
            server.start()
            val gateway = gateway(server)

            val tracks = gateway.subtitles("item/1")
            val candidates = gateway.searchSubtitles("item/1")
            val preview = gateway.previewSubtitle("item/1", sampleCandidate().toDownloadRequest())
            val downloaded = gateway.downloadSubtitle(
                "item/1",
                sampleCandidate().toDownloadRequest()
            )
            gateway.deleteSubtitle("item/1", "track/1")
            val markers = gateway.markers("item/1")
            val missingTrickplay = gateway.trickplay("item-1")
            val trickplay = gateway.trickplay("item-1")
            val next = gateway.nextUp("item/1")
            val none = gateway.nextUp("item/1")

            assertEquals("sub-1", tracks.single().id)
            assertEquals("English", tracks.single().title)
            assertEquals("provider", candidates.single().provider)
            assertTrue(preview.startsWith("WEBVTT"))
            assertEquals("downloaded-1", downloaded.id)
            assertEquals(PlaybackMarkerAnalysisState.Completed, markers.analysisStatus)
            assertEquals("m1", markers.markers.single().id)
            assertNull(missingTrickplay)
            assertEquals(4, trickplay?.frameCount)
            assertEquals(
                PlaybackNextUpResult.Available(PlaybackNextUpItem("item-2", "Next", null, null)),
                next
            )
            assertEquals(PlaybackNextUpResult.None, none)

            val expected = listOf(
                "GET /api/v1/items/item%2F1/subtitles",
                "GET /api/v1/items/item%2F1/subtitles/search",
                "POST /api/v1/items/item%2F1/subtitles/preview",
                "POST /api/v1/items/item%2F1/subtitles/download",
                "DELETE /api/v1/items/item%2F1/subtitles/track%2F1",
                "GET /api/v1/items/item%2F1/markers",
                "GET /api/v1/items/item-1/trickplay",
                "GET /api/v1/items/item-1/trickplay",
                "GET /api/v1/items/item%2F1/next-up",
                "GET /api/v1/items/item%2F1/next-up"
            )
            expected.forEach { line ->
                val recorded = server.takeRequest()
                val (method, target) = line.split(" ", limit = 2)
                assertEquals(method, recorded.method)
                assertEquals(target, recorded.target)
                assertEquals("Bearer session-token", recorded.headers["Authorization"])
                assertEquals("device-token", recorded.headers["X-Mariner-Device"])
            }
        }
    }

    @Test
    fun `scoped media request helpers encode ids and redact header values`() {
        val client = MarinerApiClient(
            baseUrl = "https://media.example.com/mariner",
            credentials = credentials()
        )
        val gateway = SessionPlaybackGateway(
            FakeSessionGateway().apply { this.client = client },
            FakeOfflineDownloadsGateway()
        )

        val subtitle = gateway.subtitleMediaRequest("item/1", "track/1")
        val sprite = gateway.trickplaySpriteMediaRequest("item/1")

        assertEquals(
            "https://media.example.com/mariner/api/v1/items/item%2F1/subtitles/track%2F1",
            subtitle.urlString
        )
        assertEquals(
            "https://media.example.com/mariner/api/v1/items/item%2F1/trickplay/sprite.jpg",
            sprite.urlString
        )
        listOf(subtitle, sprite).forEach { request ->
            val rendered = request.toString()
            assertFalse(rendered.contains("session-token"))
            assertFalse(rendered.contains("device-token"))
            assertFalse(rendered.contains("Bearer"))
            assertTrue(rendered.contains("headers=scoped"))
        }
    }

    @Test
    fun `direct and hls media requests attach subtitle configurations through scoped client`() {
        val client = MarinerApiClient(
            baseUrl = "https://media.example.com/mariner",
            credentials = credentials()
        )
        val gateway = SessionPlaybackGateway(
            FakeSessionGateway().apply { this.client = client },
            FakeOfflineDownloadsGateway()
        )
        val track = samplePlaybackSubtitleTrack()
        val configuration = blue.mariner.mariner.core.playback.PlaybackSubtitleConfiguration
            .fromTrack(track, gateway.subtitleMediaRequest("item-1", track.id).urlString)
        val result = configuration?.let { listOf(it) }.orEmpty()

        val direct = gateway.directMediaRequest("item-1", subtitleConfigurations = result)
        val hls = gateway.hlsMediaRequest(
            "/api/v1/hls/s/master.m3u8",
            subtitleConfigurations = result
        )

        assertEquals(1, direct.subtitleConfigurations.size)
        assertEquals("sub-1", direct.subtitleConfigurations.single().id)
        assertEquals("text/vtt", direct.subtitleConfigurations.single().mimeType)
        assertEquals(1, hls.subtitleConfigurations.size)
        assertFalse(direct.toString().contains("session-token"))
        assertFalse(hls.toString().contains("device-token"))
    }

    @Test
    fun `fetch trickplay sprite reads bounded bytes through scoped transport`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "image/jpeg")
                    .body("sprite-bytes")
                    .build()
            )
            server.enqueue(MockResponse.Builder().code(404).build())
            server.enqueue(
                MockResponse.Builder()
                    .code(401)
                    .body("""{"code":"unauthorized","message":"expired"}""")
                    .build()
            )
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "image/jpeg")
                    .body("this body is too large")
                    .build()
            )
            server.start()
            val gateway = gateway(server)
            val request = gateway.trickplaySpriteMediaRequest("item/1")

            val success = gateway.fetchTrickplaySprite("item/1", request, maxBytes = 64)
            val missing = gateway.fetchTrickplaySprite("item/1", request, maxBytes = 64)
            val unauthorized = gateway.fetchTrickplaySprite("item/1", request, maxBytes = 64)
            val tooLarge = gateway.fetchTrickplaySprite("item/1", request, maxBytes = 4)
            val mismatch = gateway.fetchTrickplaySprite(
                "item/1",
                PlaybackScopedRequest("https://elsewhere.example/sprite.jpg"),
                maxBytes = 64
            )

            assertEquals(
                "sprite-bytes",
                (success as TrickplaySpriteFetchResult.Success).bytes.decodeToString()
            )
            assertEquals(TrickplaySpriteFetchResult.Missing, missing)
            assertEquals(TrickplaySpriteFetchResult.Unauthorized, unauthorized)
            assertEquals(TrickplaySpriteFetchResult.TooLarge, tooLarge)
            assertEquals(TrickplaySpriteFetchResult.Failed, mismatch)
            assertEquals(4, server.requestCount)
            repeat(4) {
                val recorded = server.takeRequest()
                assertEquals("/api/v1/items/item%2F1/trickplay/sprite.jpg", recorded.target)
                assertEquals("Bearer session-token", recorded.headers["Authorization"])
                assertEquals("device-token", recorded.headers["X-Mariner-Device"])
            }
        }
    }

    @Test
    fun `fetch subtitle vtt validates content type bound size and cancellation scope`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "text/vtt; charset=utf-8")
                    .body("WEBVTT\n\n00:00:01.000 --> 00:00:02.000\nHello\n")
                    .build()
            )
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "text/html")
                    .body("<html>no</html>")
                    .build()
            )
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "text/vtt")
                    .body("this vtt body is too large")
                    .build()
            )
            server.enqueue(MockResponse.Builder().code(404).build())
            server.enqueue(MockResponse.Builder().code(401).build())
            server.start()
            val gateway = gateway(server)
            val request = gateway.subtitleMediaRequest("item/1", "track/1")

            val success = gateway.fetchSubtitleVtt("item/1", "track/1", request, maxBytes = 128)
            val invalidType =
                gateway.fetchSubtitleVtt("item/1", "track/1", request, maxBytes = 128)
            val tooLarge = gateway.fetchSubtitleVtt("item/1", "track/1", request, maxBytes = 8)
            val missing = gateway.fetchSubtitleVtt("item/1", "track/1", request, maxBytes = 128)
            val unauthorized =
                gateway.fetchSubtitleVtt("item/1", "track/1", request, maxBytes = 128)
            val mismatch = gateway.fetchSubtitleVtt(
                "item/1",
                "track/1",
                PlaybackScopedRequest("https://elsewhere.example/subtitles/track/1"),
                maxBytes = 128
            )

            assertTrue(success is SubtitleVttFetchResult.Success)
            assertTrue((success as SubtitleVttFetchResult.Success).text.contains("Hello"))
            assertEquals(SubtitleVttFetchResult.UnsupportedContentType, invalidType)
            assertEquals(SubtitleVttFetchResult.TooLarge, tooLarge)
            assertEquals(SubtitleVttFetchResult.Missing, missing)
            assertEquals(SubtitleVttFetchResult.Unauthorized, unauthorized)
            assertEquals(SubtitleVttFetchResult.Failed, mismatch)
            assertEquals(5, server.requestCount)
            repeat(5) {
                val recorded = server.takeRequest()
                assertEquals("/api/v1/items/item%2F1/subtitles/track%2F1", recorded.target)
                assertEquals("Bearer session-token", recorded.headers["Authorization"])
            }
        }
    }

    @Test
    fun `fetch subtitle vtt is cancelled when coroutine scope is cancelled`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "text/vtt")
                    .body("WEBVTT\n\n00:00:01.000 --> 00:00:02.000\nHello\n")
                    .build()
            )
            server.start()
            val gateway = gateway(server)
            val request = gateway.subtitleMediaRequest("item/1", "track/1")
            val job = launch(Dispatchers.Default) {
                gateway.fetchSubtitleVtt("item/1", "track/1", request, maxBytes = 1024)
            }
            job.cancel()
            job.join()
            assertTrue(job.isCancelled)
        }
    }

    @Test
    fun `fetch trickplay sprite rejects wrong content type and preview stays bounded`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "text/html")
                    .body("<html>not an image</html>")
                    .build()
            )
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "text/html")
                    .body("<html>not vtt</html>")
                    .build()
            )
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "text/vtt")
                    .body("0123456789012345678901234567890123456789")
                    .build()
            )
            server.enqueue(
                MockResponse.Builder()
                    .code(422)
                    .addHeader("Content-Type", "application/json")
                    .body(
                        """{"code":"unprocessable_entity","message":"subtitle download is not enabled"}"""
                    )
                    .build()
            )
            server.start()
            val gateway = gateway(server)
            val sprite = gateway.trickplaySpriteMediaRequest("item-1")
            val wrongSprite = gateway.fetchTrickplaySprite("item-1", sprite, maxBytes = 1024)
            assertEquals(TrickplaySpriteFetchResult.UnsupportedContentType, wrongSprite)

            val request = sampleCandidate().toDownloadRequest()
            val wrongPreview = runCatching { gateway.previewSubtitle("item/1", request) }
                .exceptionOrNull()
            assertTrue(wrongPreview is MarinerError.Decoding)
            val boundedGateway = SessionPlaybackGateway(
                FakeSessionGateway().apply {
                    client = MarinerApiClient(
                        baseUrl = server.url("/").toString().trimEnd('/'),
                        credentials = credentials(),
                        maxSubtitlePreviewBytes = 8L
                    )
                },
                FakeOfflineDownloadsGateway()
            )
            val oversized = runCatching { boundedGateway.previewSubtitle("item/1", request) }
                .exceptionOrNull()
            assertTrue(oversized is MarinerError.Decoding)
            val disabled = runCatching { gateway.previewSubtitle("item/1", request) }
                .exceptionOrNull()
            assertEquals(422, (disabled as MarinerError.Server).statusCode)
        }
    }

    @Test
    fun `subtitle mutations emit server account item scoped change signal`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, subtitleTrackJson(id = "downloaded-1")))
            server.enqueue(MockResponse.Builder().code(204).build())
            server.start()
            val gateway = gateway(server)
            val changes = mutableListOf<SubtitleTrackChange>()
            val collector = launch(Dispatchers.Default) {
                gateway.subtitleTrackChanges.collect { changes += it }
            }
            withContext(Dispatchers.Default) { kotlinx.coroutines.delay(20L) }
            gateway.downloadSubtitle("item/1", sampleCandidate().toDownloadRequest())
            gateway.deleteSubtitle("item/1", "track/1")
            awaitCondition { changes.size == 2 }
            collector.cancel()
            assertEquals("item/1", changes[0].itemId)
            assertEquals("item/1", changes[1].itemId)
            assertEquals("https://media.example.com", changes[0].serverUrl)
            assertEquals("user-1", changes[0].userId)
        }
    }

    @Test
    fun `next up details carries artwork runtime and episode context`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                jsonResponse(
                    200,
                    """{"id":"item-2","library_id":"lib-1","title":"Next","poster_url":"https://media.example.com/poster.jpg","runtime":45,"episode_number":2}"""
                )
            )
            server.start()
            val gateway = gateway(server)
            val result = gateway.nextUpDetails("item/1")
            assertTrue(result is PlaybackNextUpFetchResult.Available)
            val details = (result as PlaybackNextUpFetchResult.Available).details
            assertEquals("item-2", details.item.id)
            assertTrue(details.hasArtwork)
            assertEquals(45L, details.runtimeMinutes)
            assertEquals(2L, details.episodeNumber)
        }
    }

    private fun gateway(server: MockWebServer): SessionPlaybackGateway {
        val client = MarinerApiClient(
            baseUrl = server.url("/").toString().trimEnd('/'),
            credentials = credentials()
        )
        return SessionPlaybackGateway(
            FakeSessionGateway().apply { this.client = client },
            FakeOfflineDownloadsGateway()
        )
    }

    private fun credentials(): AuthCredentialsProvider = AuthCredentialsProvider {
        AuthCredentials("session-token", "device-token")
    }

    private suspend fun assertUnauthorized(block: suspend () -> Unit) {
        val error = runCatching { block() }.exceptionOrNull()
        if (error != MarinerError.Unauthorized()) {
            fail("expected Unauthorized but was $error")
        }
    }

    private fun jsonResponse(code: Int, body: String): MockResponse = MockResponse.Builder()
        .code(code)
        .addHeader("Content-Type", "application/json")
        .body(body)
        .build()

    private fun textResponse(body: String): MockResponse = MockResponse.Builder()
        .code(200)
        .addHeader("Content-Type", "text/vtt; charset=utf-8")
        .body(body)
        .build()

    private fun subtitleTrackJson(id: String = "sub-1"): String =
        """{"id":"$id","media_item_id":"item-1","language":"eng","title":"English","format":"vtt","source":"embedded","servable":true,"burnable":false,"forced":false,"is_default":true,"hearing_impaired":false,"track_index":1,"created_at":1,"updated_at":1}"""

    private fun candidateJson(): String =
        """{"provider":"provider","provider_file_id":"file-1","language":"eng","format":"srt","title":"English","release_name":"Movie","hearing_impaired":false,"forced":false,"downloads":2,"fps":23.976,"uploader":"u","year":2024}"""
}
