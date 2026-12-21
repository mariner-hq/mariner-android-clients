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

class PlaybackApiClientTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `technical info sends escaped path and decodes verdict summary and tracks`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, fixture("TechnicalInfoResponse")))
            server.start()
            val client = client(server)

            val info = client.technicalInfo("item/1")

            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/api/v1/items/item%2F1/technical-info", request.target)
            assertEquals("Bearer session-token", request.headers["Authorization"])
            assertEquals("device-token", request.headers["X-Mariner-Device"])
            assertEquals("fr-CA", request.headers["Accept-Language"])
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
    }

    @Test
    fun `technical info pending verdict decodes without a summary`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                jsonResponse(
                    200,
                    """{"probe_state":"pending","source_hdr":false,"high_bit_depth":false,""" +
                        """"hdr_output_available":false,"probe_attempts":2,""" +
                        """"audio_tracks":[],"subtitle_tracks":[]}"""
                )
            )
            server.start()
            val client = client(server)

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
    }

    @Test
    fun `playback state returns saved state and maps 404 to null`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, fixture("PlaybackStateResponse")))
            server.enqueue(
                jsonResponse(404, """{"code":"not_found","message":"playback state not found"}""")
            )
            server.start()
            val client = client(server)

            val state = client.playbackState("item/1")
            val missing = client.playbackState("item-2")

            val first = server.takeRequest()
            assertEquals("GET", first.method)
            assertEquals("/api/v1/items/item%2F1/playback-state", first.target)
            assertEquals("Bearer session-token", first.headers["Authorization"])
            assertEquals("device-token", first.headers["X-Mariner-Device"])
            assertNotNull(state)
            assertEquals("item-1", state?.mediaItemId)
            assertEquals(50.0, state?.positionSeconds ?: 0.0, 0.0)
            assertEquals(100.0, state?.durationSeconds ?: 0.0, 0.0)
            assertFalse(state?.completed ?: true)
            assertEquals(1_704_067_200L, state?.updatedAt)
            assertNull(missing)
            assertEquals("/api/v1/items/item-2/playback-state", server.takeRequest().target)
        }
    }

    @Test
    fun `update playback state sends put body and handles 200 and 204`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, fixture("PlaybackStateResponse")))
            server.enqueue(MockResponse.Builder().code(204).build())
            server.start()
            val client = client(server)

            val saved = client.updatePlaybackState(
                "item/1",
                PlaybackUpdateRequest(positionSeconds = 50.0, durationSeconds = 100.0)
            )
            val unchanged = client.updatePlaybackState(
                "item-1",
                PlaybackUpdateRequest(positionSeconds = 1.0, durationSeconds = 100.0)
            )

            val first = server.takeRequest()
            assertEquals("PUT", first.method)
            assertEquals("/api/v1/items/item%2F1/playback-state", first.target)
            assertEquals("Bearer session-token", first.headers["Authorization"])
            assertEquals(
                "application/json",
                first.headers["Content-Type"]?.substringBefore(';')
            )
            val body = json.parseToJsonElement(checkNotNull(first.body).utf8()).jsonObject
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
            val second = server.takeRequest()
            assertEquals("PUT", second.method)
            assertEquals("/api/v1/items/item-1/playback-state", second.target)
        }
    }

    @Test
    fun `start hls session sends verified query parameters and decodes response`() = runTest {
        MockWebServer().use { server ->
            repeat(3) { server.enqueue(jsonResponse(200, fixture("HlsSessionResponse"))) }
            server.start()
            val client = client(server)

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
    }

    @Test
    fun `technical info and hls decode legacy payloads with additive defaults`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, """{"probe_state":"pending"}"""))
            server.enqueue(
                jsonResponse(
                    200,
                    """{"session_id":"session-1",""" +
                        """"master_playlist_url":"/api/v1/hls/session-1/master.m3u8",""" +
                        """"duration_seconds":7200.0,"start_seconds":0.0}"""
                )
            )
            server.start()
            val client = client(server)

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
    }

    @Test
    fun `end hls session deletes escaped path with optional client session query`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse.Builder().code(204).build())
            server.enqueue(MockResponse.Builder().code(204).build())
            server.start()
            val client = client(server)

            client.endHlsSession("session/1", clientSessionId = "tab 1")
            client.endHlsSession("session-2")

            val first = server.takeRequest()
            assertEquals("DELETE", first.method)
            assertEquals("/api/v1/hls/session%2F1?client_session_id=tab%201", first.target)
            assertEquals("Bearer session-token", first.headers["Authorization"])
            val second = server.takeRequest()
            assertEquals("DELETE", second.method)
            assertEquals("/api/v1/hls/session-2", second.target)
        }
    }

    @Test
    fun `playback and hls session 401 responses map to Unauthorized`() = runTest {
        MockWebServer().use { server ->
            repeat(5) {
                server.enqueue(
                    jsonResponse(
                        401,
                        """{"code":"unauthorized","message":"authentication required"}"""
                    )
                )
            }
            server.start()
            val client = client(server)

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
    }

    @Test
    fun `playback and streaming errors preserve server status code message and code`() = runTest {
        MockWebServer().use { server ->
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
            server.start()
            val client = client(server)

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
    }

    @Test
    fun `new path parameters reject traversal before sending a request`() = runTest {
        MockWebServer().use { server ->
            server.start()
            val client = client(server)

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
    }

    @Test
    fun `playback cancellation is preserved instead of mapping to a network error`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .body("{}")
                    .headersDelay(5, TimeUnit.SECONDS)
                    .build()
            )
            server.start()
            val client = client(server)
            val deferred = async(Dispatchers.IO) { client.startHlsSession("item-1") }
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
