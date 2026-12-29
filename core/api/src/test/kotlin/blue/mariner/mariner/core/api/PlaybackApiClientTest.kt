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

class PlaybackApiClientTest {
    @Test
    fun `technical info sends escaped path and decodes verdict summary and tracks`() = apiTest {
        server.enqueue(jsonResponse(200, fixture("TechnicalInfoResponse")))

        val info = client.technicalInfo("item/1")

        val request = server.expectRequest("GET", "/api/v1/items/item%2F1/technical-info")
        request.assertScopedHeaders()
        assertEquals("ok", info.probeState)
        assertEquals(0L, info.probeAttempts)
        assertTrue(info.sourceHdr)
        assertTrue(info.highBitDepth)
        assertTrue(info.hdrOutputAvailable)
        assertEquals("hevc", info.hdrOutputCodec)
        assertNull(info.probeError)
        assertEquals("matroska", info.summary?.container)
        assertEquals("hevc", info.summary?.videoCodec)
        assertEquals("Main 10", info.summary?.videoProfile)
        assertEquals(3840L, info.summary?.resolutionWidth)
        assertEquals(1, info.audioTracks.size)
        assertEquals(1L, info.audioTracks.single().trackIndex)
        assertEquals(6L, info.audioTracks.single().channels)
        assertEquals(1, info.subtitleTracks.size)
        assertEquals("vtt", info.subtitleTracks.single().format)
        assertTrue(info.subtitleTracks.single().isDefault)
    }

    @Test
    fun `technical info pending verdict decodes without a summary`() = apiTest {
        server.enqueue(
            jsonResponse(
                200,
                """{"probe_state":"pending","source_hdr":false,"high_bit_depth":false,""" +
                    """"hdr_output_available":false,"probe_attempts":2,""" +
                    """"audio_tracks":[],"subtitle_tracks":[]}"""
            )
        )

        val info = client.technicalInfo("item-1")

        assertNull(info.summary)
        assertEquals("pending", info.probeState)
        assertEquals(2L, info.probeAttempts)
        assertFalse(info.sourceHdr)
        assertFalse(info.highBitDepth)
        assertFalse(info.hdrOutputAvailable)
        assertNull(info.probeError)
        assertTrue(info.audioTracks.isEmpty())
        assertTrue(info.subtitleTracks.isEmpty())
    }

    @Test
    fun `playback state returns saved state and maps 404 to null`() = apiTest {
        server.enqueue(jsonResponse(200, fixture("PlaybackStateResponse")))
        server.enqueue(
            jsonResponse(404, """{"code":"not_found","message":"playback state not found"}""")
        )

        val state = client.playbackState("item/1")
        val missing = client.playbackState("item-2")

        val first = server.expectRequest("GET", "/api/v1/items/item%2F1/playback-state")
        first.assertAuthenticated()
        assertNotNull(state)
        assertEquals("item-1", state?.mediaItemId)
        assertEquals(50.0, state?.positionSeconds ?: 0.0, 0.0)
        assertEquals(100.0, state?.durationSeconds ?: 0.0, 0.0)
        assertFalse(state?.completed ?: true)
        assertEquals(1_704_067_200L, state?.updatedAt)
        assertNull(missing)
        assertEquals("/api/v1/items/item-2/playback-state", server.takeRequest().target)
    }

    @Test
    fun `update playback state sends put body and handles 200 and 204`() = apiTest {
        server.enqueue(jsonResponse(200, fixture("PlaybackStateResponse")))
        server.enqueue(MockResponse.Builder().code(204).build())

        val saved = client.updatePlaybackState(
            "item/1",
            PlaybackUpdateRequest(positionSeconds = 50.0, durationSeconds = 100.0)
        )
        val unchanged = client.updatePlaybackState(
            "item-1",
            PlaybackUpdateRequest(positionSeconds = 1.0, durationSeconds = 100.0)
        )

        val first = server.expectRequest("PUT", "/api/v1/items/item%2F1/playback-state")
        assertEquals("Bearer session-token", first.headers["Authorization"])
        assertEquals(
            "application/json",
            first.headers["Content-Type"]?.substringBefore(';')
        )
        val body = first.jsonBody()
        assertEquals(setOf("position_seconds", "duration_seconds"), body.keys)
        assertEquals(
            50.0,
            body.getValue("position_seconds").jsonPrimitive.content.toDouble(),
            0.0
        )
        assertEquals(
            100.0,
            body.getValue("duration_seconds").jsonPrimitive.content.toDouble(),
            0.0
        )
        assertNotNull(saved)
        assertEquals(50.0, saved?.positionSeconds ?: 0.0, 0.0)
        assertNull(unchanged)
        server.expectRequest("PUT", "/api/v1/items/item-1/playback-state")
    }

    @Test
    fun `start hls session sends verified query parameters and decodes response`() = apiTest {
        repeat(3) { server.enqueue(jsonResponse(200, fixture("HlsSessionResponse"))) }

        val session = client.startHlsSession(
            itemId = "item/1",
            startSeconds = 120.5,
            clientSessionId = "tab-1",
            subtitleTrackId = "sub-2",
            hdr = true
        )
        val defaults = client.startHlsSession("item-1")
        val sdr = client.startHlsSession("item-2", hdr = false)

        assertEquals(
            "/api/v1/items/item%2F1/hls?start_seconds=120.5&client_session_id=tab-1" +
                "&subtitle_track_id=sub-2&hdr=true",
            server.takeRequest().target
        )
        assertEquals("/api/v1/items/item-1/hls", server.takeRequest().target)
        assertEquals("/api/v1/items/item-2/hls", server.takeRequest().target)
        assertEquals("session-1", session.sessionId)
        assertEquals("/api/v1/hls/session-1/master.m3u8", session.masterPlaylistUrl)
        assertEquals(listOf("720p", "1080p"), session.activeTiers)
        assertEquals(7200.0, session.durationSeconds, 0.0)
        assertEquals(120.5, session.startSeconds, 0.0)
        assertEquals("sdr_tone_mapped", session.deliveredMode)
        assertEquals("session-1", defaults.sessionId)
        assertEquals("session-1", sdr.sessionId)
    }

    @Test
    fun `technical info and hls decode legacy payloads with additive defaults`() = apiTest {
        server.enqueue(jsonResponse(200, """{"probe_state":"pending"}"""))
        server.enqueue(
            jsonResponse(
                200,
                """{"session_id":"session-1",""" +
                    """"master_playlist_url":"/api/v1/hls/session-1/master.m3u8",""" +
                    """"duration_seconds":7200.0,"start_seconds":0.0}"""
            )
        )

        val info = client.technicalInfo("item-1")
        val hls = client.startHlsSession("item-1")

        assertNull(info.summary)
        assertEquals("pending", info.probeState)
        assertFalse(info.sourceHdr)
        assertFalse(info.highBitDepth)
        assertFalse(info.hdrOutputAvailable)
        assertEquals(0L, info.probeAttempts)
        assertTrue(info.audioTracks.isEmpty())
        assertTrue(info.subtitleTracks.isEmpty())
        assertEquals("session-1", hls.sessionId)
        assertEquals(7200.0, hls.durationSeconds, 0.0)
        assertTrue(hls.activeTiers.isEmpty())
        assertNull(hls.deliveredMode)
    }

    @Test
    fun `end hls session deletes escaped path with optional client session query`() = apiTest {
        server.enqueue(MockResponse.Builder().code(204).build())
        server.enqueue(MockResponse.Builder().code(204).build())

        client.endHlsSession("session/1", clientSessionId = "tab 1")
        client.endHlsSession("session-2")

        val first = server.expectRequest(
            "DELETE",
            "/api/v1/hls/session%2F1?client_session_id=tab%201"
        )
        assertEquals("Bearer session-token", first.headers["Authorization"])
        server.expectRequest("DELETE", "/api/v1/hls/session-2")
    }

    @Test
    fun `playback and hls session 401 responses map to Unauthorized`() = apiTest {
        repeat(5) {
            server.enqueue(unauthorizedResponse())
        }

        assertUnauthorized { client.technicalInfo("item-1") }
        assertUnauthorized { client.playbackState("item-1") }
        assertUnauthorized {
            client.updatePlaybackState(
                "item-1",
                PlaybackUpdateRequest(positionSeconds = 50.0, durationSeconds = 100.0)
            )
        }
        assertUnauthorized { client.startHlsSession("item-1") }
        assertUnauthorized { client.endHlsSession("session-1") }
    }

    @Test
    fun `playback and streaming errors preserve server status code message and code`() = apiTest {
        server.enqueue(jsonResponse(404, """{"code":"not_found","message":"item not found"}"""))
        server.enqueue(
            jsonResponse(
                422,
                """{"code":"unprocessable_entity","message":"item not viewable"}"""
            )
        )
        server.enqueue(jsonResponse(500, """{"code":"internal_error","message":"boom"}"""))
        server.enqueue(
            jsonResponse(404, """{"code":"not_found","message":"session not found"}""")
        )

        val technical = runCatching { client.technicalInfo("item-1") }.exceptionOrNull()
        assertEquals(MarinerError.Server(404, "item not found", "not_found"), technical)
        val state = runCatching { client.playbackState("item-1") }.exceptionOrNull()
        assertEquals(
            MarinerError.Server(422, "item not viewable", "unprocessable_entity"),
            state
        )
        val hls = runCatching { client.startHlsSession("item-1") }.exceptionOrNull()
        assertEquals(MarinerError.Server(500, "boom", "internal_error"), hls)
        val end = runCatching { client.endHlsSession("session-1") }.exceptionOrNull()
        assertEquals(MarinerError.Server(404, "session not found", "not_found"), end)
    }

    @Test
    fun `new path parameters reject traversal before sending a request`() = apiTest {
        listOf("..", "../secret", "a\\b", "").forEach { unsafe ->
            assertRejected { client.technicalInfo(unsafe) }
            assertRejected { client.playbackState(unsafe) }
            assertRejected {
                client.updatePlaybackState(
                    unsafe,
                    PlaybackUpdateRequest(positionSeconds = 50.0, durationSeconds = 100.0)
                )
            }
            assertRejected { client.startHlsSession(unsafe) }
            assertRejected { client.endHlsSession(unsafe) }
        }
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `playback cancellation is preserved instead of mapping to a network error`() = apiTest {
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .body("{}")
                .headersDelay(5, TimeUnit.SECONDS)
                .build()
        )
        assertCancelledInFlight { client.startHlsSession("item-1") }
    }
}
