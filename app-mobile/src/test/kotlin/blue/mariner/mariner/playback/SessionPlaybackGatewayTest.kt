package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.AuthCredentials
import blue.mariner.mariner.core.api.AuthCredentialsProvider
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PlaybackUpdateRequest
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.session.InMemoryServerAddressPreferences
import blue.mariner.mariner.core.session.InMemorySessionPersistence
import blue.mariner.mariner.core.session.SessionStore
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.testSession
import blue.mariner.mariner.downloads.FakeOfflineDownloadsGateway
import blue.mariner.mariner.downloads.sampleLocalCopy
import blue.mariner.mariner.session.SessionStoreGateway
import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SessionPlaybackGatewayTest {
    @Test
    fun `every call throws typed unauthorized without an authenticated client`() = runTest {
        val gateway =
            SessionPlaybackGateway(
                FakeSessionGateway(initialSession = null),
                FakeOfflineDownloadsGateway()
            )

        assertUnauthorized { gateway.technicalInfo("item-1") }
        assertUnauthorized { gateway.playbackState("item-1") }
        assertUnauthorized {
            gateway.updatePlaybackState(
                "item-1",
                PlaybackUpdateRequest(positionSeconds = 1.0, durationSeconds = 10.0)
            )
        }
        assertUnauthorized { gateway.startHlsSession("item-1") }
        assertUnauthorized { gateway.endHlsSession("session-1") }
        assertUnauthorized { gateway.hlsPlaylistStatus("/api/v1/hls/session-1/master.m3u8") }
        assertUnauthorized { gateway.directMediaRequest("item-1") }
        assertUnauthorized { gateway.hlsMediaRequest("/api/v1/hls/session-1/master.m3u8") }
    }

    @Test
    fun `wraps technical info playback state update and hls session endpoints`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, technicalInfoJson()))
            server.enqueue(jsonResponse(404, """{"code":"not_found","message":"missing"}"""))
            server.enqueue(MockResponse.Builder().code(204).build())
            server.enqueue(jsonResponse(200, hlsSessionJson()))
            server.enqueue(MockResponse.Builder().code(204).build())
            server.enqueue(MockResponse.Builder().code(200).body("#EXTM3U").build())
            server.start()
            val client = MarinerApiClient(
                baseUrl = server.url("/").toString().trimEnd('/'),
                credentials = AuthCredentialsProvider {
                    AuthCredentials("session-token", "device-token")
                }
            )
            val gateway =
                SessionPlaybackGateway(
                    FakeSessionGateway().apply {
                        this.client = client
                    },
                    FakeOfflineDownloadsGateway()
                )

            val info = gateway.technicalInfo("item/1")
            val state = gateway.playbackState("item/1")
            val updated = gateway.updatePlaybackState(
                "item/1",
                PlaybackUpdateRequest(positionSeconds = 12.5, durationSeconds = 100.0)
            )
            val session = gateway.startHlsSession(
                itemId = "item/1",
                startSeconds = 12.5,
                clientSessionId = "tab-1",
                subtitleTrackId = null,
                hdr = true
            )
            gateway.endHlsSession("session/1", clientSessionId = "tab-1")
            val playlistStatus = gateway.hlsPlaylistStatus("/api/v1/hls/session-1/master.m3u8")

            assertEquals("mp4", info.summary?.container)
            assertNull(state)
            assertNull(updated)
            assertEquals("session-1", session.sessionId)
            assertEquals(12.5, session.startSeconds, 0.0)
            assertEquals(200, playlistStatus)

            val technicalRequest = server.takeRequest()
            assertEquals("GET", technicalRequest.method)
            assertEquals("/api/v1/items/item%2F1/technical-info", technicalRequest.target)
            assertEquals("Bearer session-token", technicalRequest.headers["Authorization"])
            val stateRequest = server.takeRequest()
            assertEquals("/api/v1/items/item%2F1/playback-state", stateRequest.target)
            val updateRequest = server.takeRequest()
            assertEquals("PUT", updateRequest.method)
            assertEquals("/api/v1/items/item%2F1/playback-state", updateRequest.target)
            val hlsRequest = server.takeRequest()
            assertEquals("GET", hlsRequest.method)
            assertEquals(
                "/api/v1/items/item%2F1/hls?start_seconds=12.5&client_session_id=tab-1&hdr=true",
                hlsRequest.target
            )
            val endRequest = server.takeRequest()
            assertEquals("DELETE", endRequest.method)
            assertEquals("/api/v1/hls/session%2F1?client_session_id=tab-1", endRequest.target)
            val playlistRequest = server.takeRequest()
            assertEquals("GET", playlistRequest.method)
            assertEquals("/api/v1/hls/session-1/master.m3u8", playlistRequest.target)
            assertEquals("Bearer session-token", playlistRequest.headers["Authorization"])
            assertEquals("device-token", playlistRequest.headers["X-Mariner-Device"])
        }
    }

    @Test
    fun `start hls session omits hdr when false or unset`() = runTest {
        MockWebServer().use { server ->
            repeat(2) { server.enqueue(jsonResponse(200, hlsSessionJson())) }
            server.start()
            val client = MarinerApiClient(
                baseUrl = server.url("/").toString().trimEnd('/'),
                credentials = AuthCredentialsProvider {
                    AuthCredentials("session-token", "device-token")
                }
            )
            val gateway =
                SessionPlaybackGateway(
                    FakeSessionGateway().apply {
                        this.client = client
                    },
                    FakeOfflineDownloadsGateway()
                )

            gateway.startHlsSession("item-1", hdr = false)
            gateway.startHlsSession("item-1", hdr = null)

            assertEquals("/api/v1/items/item-1/hls", server.takeRequest().target)
            assertEquals("/api/v1/items/item-1/hls", server.takeRequest().target)
        }
    }

    @Test
    fun `owned hls cleanup uses the active client while the owner is current`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(loginResponse(token = "session-token"))
            server.enqueue(jsonResponse(200, hlsSessionJson()))
            server.enqueue(MockResponse.Builder().code(204).build())
            server.start()
            val store = SessionStore(
                InMemorySessionPersistence(),
                InMemoryServerAddressPreferences()
            )
            store.signIn(serverAddress(server), "alex", "secret")
            val gateway = SessionPlaybackGateway(
                SessionStoreGateway(store),
                FakeOfflineDownloadsGateway()
            )

            val started = gateway.startHlsSessionOwned(
                itemId = "item/1",
                startSeconds = 12.5,
                clientSessionId = "tab-1",
                hdr = true,
                audioIndex = 7
            )
            started.cleanup.endHlsSession(started.response.sessionId, "tab-1")

            assertEquals("/api/v1/auth/login", server.takeRequest().target)
            val startRequest = server.takeRequest()
            assertEquals(
                "/api/v1/items/item%2F1/hls?start_seconds=12.5&client_session_id=tab-1" +
                    "&hdr=true&audio_index=7",
                startRequest.target
            )
            assertEquals("Bearer session-token", startRequest.headers["Authorization"])
            val endRequest = server.takeRequest()
            assertEquals("DELETE", endRequest.method)
            assertEquals("/api/v1/hls/session-1?client_session_id=tab-1", endRequest.target)
            assertEquals("Bearer session-token", endRequest.headers["Authorization"])
        }
    }

    @Test
    fun `owned hls cleanup skips same user re-login replacement client`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(loginResponse(token = "old-session-token"))
            server.enqueue(jsonResponse(200, hlsSessionJson()))
            server.enqueue(MockResponse.Builder().code(204).build())
            server.enqueue(loginResponse(token = "new-session-token"))
            server.start()
            val store = SessionStore(
                InMemorySessionPersistence(),
                InMemoryServerAddressPreferences()
            )
            store.signIn(serverAddress(server), "alex", "secret")
            val gateway = SessionPlaybackGateway(
                SessionStoreGateway(store),
                FakeOfflineDownloadsGateway()
            )
            val started = gateway.startHlsSessionOwned(
                itemId = "item/1",
                startSeconds = 12.5,
                clientSessionId = "tab-1"
            )
            store.signOut()
            store.signIn(serverAddress(server), "alex", "secret")
            val requestsBeforeCleanup = server.requestCount

            started.cleanup.endHlsSession(started.response.sessionId, "tab-1")

            assertEquals(requestsBeforeCleanup, server.requestCount)
            assertEquals(4, server.requestCount)
            assertEquals("/api/v1/auth/login", server.takeRequest().target)
            assertEquals(
                "/api/v1/items/item%2F1/hls" +
                    "?start_seconds=12.5&client_session_id=tab-1",
                server.takeRequest().target
            )
            assertEquals("/api/v1/auth/logout", server.takeRequest().target)
            assertEquals("/api/v1/auth/login", server.takeRequest().target)
        }
    }

    @Test
    fun `owned hls cleanup skips account switch without stale credentials`() = runTest {
        MockWebServer().use { oldServer ->
            MockWebServer().use { newServer ->
                oldServer.enqueue(loginResponse(token = "old-session-token"))
                oldServer.enqueue(jsonResponse(200, hlsSessionJson()))
                newServer.enqueue(
                    loginResponse(
                        token = "new-session-token",
                        username = "other",
                        userId = "user-2"
                    )
                )
                oldServer.start()
                newServer.start()
                val store = SessionStore(
                    InMemorySessionPersistence(),
                    InMemoryServerAddressPreferences()
                )
                store.signIn(serverAddress(oldServer), "alex", "secret")
                val gateway = SessionPlaybackGateway(
                    SessionStoreGateway(store),
                    FakeOfflineDownloadsGateway()
                )
                val started = gateway.startHlsSessionOwned(
                    itemId = "item/1",
                    startSeconds = 12.5,
                    clientSessionId = "tab-1",
                    hdr = true
                )
                store.signIn(serverAddress(newServer), "other", "secret")
                val oldRequestsBeforeCleanup = oldServer.requestCount
                val newRequestsBeforeCleanup = newServer.requestCount

                started.cleanup.endHlsSession(started.response.sessionId, "tab-1")

                assertEquals(oldRequestsBeforeCleanup, oldServer.requestCount)
                assertEquals(newRequestsBeforeCleanup, newServer.requestCount)
                assertEquals(2, oldServer.requestCount)
                assertEquals(1, newServer.requestCount)
                assertEquals("/api/v1/auth/login", oldServer.takeRequest().target)
                assertEquals(
                    "/api/v1/items/item%2F1/hls" +
                        "?start_seconds=12.5&client_session_id=tab-1&hdr=true",
                    oldServer.takeRequest().target
                )
                assertEquals("/api/v1/auth/login", newServer.takeRequest().target)
            }
        }
    }

    @Test
    fun `owned hls cleanup is skipped after session expiry without an anonymous delete`() =
        runTest {
            MockWebServer().use { server ->
                server.enqueue(loginResponse(token = "session-token"))
                server.enqueue(jsonResponse(200, hlsSessionJson()))
                server.start()
                val store = SessionStore(
                    InMemorySessionPersistence(),
                    InMemoryServerAddressPreferences()
                )
                store.signIn(serverAddress(server), "alex", "secret")
                val gateway = SessionPlaybackGateway(
                    SessionStoreGateway(store),
                    FakeOfflineDownloadsGateway()
                )
                val started = gateway.startHlsSessionOwned(
                    itemId = "item/1",
                    startSeconds = 12.5,
                    clientSessionId = "tab-1"
                )
                store.handleUnauthorized()
                val requestsBeforeCleanup = server.requestCount

                started.cleanup.endHlsSession(started.response.sessionId, "tab-1")

                assertEquals(requestsBeforeCleanup, server.requestCount)
                assertEquals(2, server.requestCount)
            }
        }

    @Test
    fun `owned hls cleanup is skipped after sign out without an anonymous delete`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(loginResponse(token = "session-token"))
            server.enqueue(jsonResponse(200, hlsSessionJson()))
            server.enqueue(MockResponse.Builder().code(204).build())
            server.start()
            val store = SessionStore(
                InMemorySessionPersistence(),
                InMemoryServerAddressPreferences()
            )
            store.signIn(serverAddress(server), "alex", "secret")
            val gateway = SessionPlaybackGateway(
                SessionStoreGateway(store),
                FakeOfflineDownloadsGateway()
            )
            val started = gateway.startHlsSessionOwned(
                itemId = "item/1",
                startSeconds = 12.5,
                clientSessionId = "tab-1"
            )
            store.signOut()
            val requestsBeforeCleanup = server.requestCount

            started.cleanup.endHlsSession(started.response.sessionId, "tab-1")

            assertEquals(requestsBeforeCleanup, server.requestCount)
            assertEquals(3, server.requestCount)
            assertEquals("/api/v1/auth/login", server.takeRequest().target)
            assertEquals(
                "/api/v1/items/item%2F1/hls" +
                    "?start_seconds=12.5&client_session_id=tab-1",
                server.takeRequest().target
            )
            val logout = server.takeRequest()
            assertEquals("/api/v1/auth/logout", logout.target)
            assertEquals("Bearer session-token", logout.headers["Authorization"])
        }
    }

    @Test
    fun `media request builders keep scoped headers out of out of scope urls and redact text`() {
        val client = MarinerApiClient(
            baseUrl = "https://media.example.com/mariner",
            credentials = AuthCredentialsProvider {
                AuthCredentials("session-token", "device-token")
            }
        )
        val gateway =
            SessionPlaybackGateway(
                FakeSessionGateway().apply {
                    this.client = client
                },
                FakeOfflineDownloadsGateway()
            )

        val direct = gateway.directMediaRequest("item/1")
        val resumedDirect = gateway.directMediaRequest("item/1", startSeconds = 30.0)
        val hls = gateway.hlsMediaRequest("/api/v1/hls/session-1/master.m3u8")
        val external = gateway.hlsMediaRequest("https://cdn.example.com/master.m3u8")

        assertEquals(PlaybackMode.Direct, direct.source.mode)
        assertEquals(
            "https://media.example.com/mariner/api/v1/items/item%2F1/stream",
            direct.source.url
        )
        assertEquals(
            "https://media.example.com/mariner/api/v1/items/item%2F1/stream?start_seconds=30.0",
            resumedDirect.source.url
        )
        assertNotNull(direct.httpClient)
        assertNotNull(resumedDirect.httpClient)
        assertNotNull(hls.httpClient)
        assertNotNull(external.httpClient)
        assertEquals(PlaybackMode.Hls, hls.source.mode)
        assertEquals(
            "https://media.example.com/mariner/api/v1/hls/session-1/master.m3u8",
            hls.source.url
        )
        assertEquals("https://cdn.example.com/master.m3u8", external.source.url)
        listOf(direct, resumedDirect, hls, external).forEach { request ->
            assertTrue(request.toString().contains("headerCount=0"))
            val rendered = request.toString()
            assertFalse(rendered.contains("session-token"))
            assertFalse(rendered.contains("device-token"))
        }
    }

    @Test
    fun `local copy lookup delegates active session and local media request is header free`() =
        runTest {
            val file = Files.createTempFile("local-copy", ".mp4").toFile()
            try {
                file.writeBytes(byteArrayOf(1, 2, 3))
                val copy = sampleLocalCopy(file = file, itemId = "item-1")
                val offline = FakeOfflineDownloadsGateway()
                val session = FakeSessionGateway()
                offline.localCopyHandler = { active, itemId ->
                    assertEquals(session.sessionState.value, active)
                    assertEquals("item-1", itemId)
                    copy
                }
                val gateway = SessionPlaybackGateway(session, offline)

                assertEquals(copy, gateway.localCopy("item-1"))
                assertNull(
                    SessionPlaybackGateway(FakeSessionGateway(initialSession = null), offline)
                        .localCopy("item-1")
                )

                val request = gateway.localMediaRequest(copy)
                assertEquals(PlaybackMode.Direct, request.source.mode)
                assertTrue(request.source.url.startsWith("file:"))
                assertTrue(request.source.url.contains(file.name))
                assertNull(request.httpClient)
                assertTrue(request.toString().contains("headerCount=0"))
                assertFalse(request.toString().contains("session-token"))
            } finally {
                file.delete()
            }
        }

    @Test
    fun `local resume save and reconcile stay fenced by active account`() = runTest {
        val offline = FakeOfflineDownloadsGateway()
        val session = FakeSessionGateway(initialSession = null)
        val gateway = SessionPlaybackGateway(session, offline)
        val matching = PlaybackLocalAccount("https://media.example.com", "user-1")

        assertNull(gateway.localResume("item-1"))
        assertFalse(
            gateway.saveLocalResume("item-1", 10.0, 100.0, false, matching)
        )
        session.sessionState.value =
            blue.mariner.mariner.discovery.testSession()
        assertFalse(
            gateway.saveLocalResume(
                "item-1",
                10.0,
                100.0,
                false,
                PlaybackLocalAccount("https://media.example.com", "user-2")
            )
        )
        assertTrue(offline.localResumeCalls.isEmpty())
        assertTrue(offline.saveLocalResumeCalls.isEmpty())

        offline.localResumeHandler = { _, itemId ->
            blue.mariner.mariner.offline.OfflineLocalPlaybackState(
                itemId = itemId,
                positionSeconds = 12.0,
                durationSeconds = 100.0,
                completed = false,
                updatedAt = 1L
            )
        }
        val resumed = requireNotNull(gateway.localResume("item-1"))
        assertEquals("item-1", offline.localResumeCalls.single().second)
        assertEquals(12.0, resumed.positionSeconds, 0.0)

        assertTrue(gateway.saveLocalResume("item-1", 20.0, 100.0, false, matching))
        assertEquals(1, offline.saveLocalResumeCalls.size)
        assertEquals(20.0, offline.saveLocalResumeCalls.single().positionSeconds, 0.0)
        assertFalse(
            gateway.saveLocalResume(
                "item-1",
                25.0,
                100.0,
                false,
                PlaybackLocalAccount("https://other.example.com", "user-1")
            )
        )
        assertEquals(1, offline.saveLocalResumeCalls.size)

        gateway.reconcileLocalCopies()
        assertEquals(1, offline.restoreRequests.size)
        assertEquals(session.session.value, offline.restoreRequests.single())

        session.sessionState.value = null
        assertNull(gateway.localResume("item-1"))
        assertFalse(gateway.saveLocalResume("item-1", 30.0, 100.0, false, matching))
        gateway.reconcileLocalCopies()
        assertEquals(1, offline.restoreRequests.size)
    }

    private fun serverAddress(server: MockWebServer): String =
        server.url("/").toString().trimEnd('/')

    private fun loginResponse(
        token: String,
        username: String = "alex",
        userId: String = "user-1"
    ): MockResponse = jsonResponse(
        200,
        """{"token":"$token","user":{"id":"$userId","username":"$username",""" +
            """"display_name":"$username","is_admin":false,"profile":{""" +
            """"id":"profile-1","display_name":"$username","kind":"standard",""" +
            """"created_at":1704067200,"updated_at":1704067300}}}""",
        "Set-Cookie" to "mariner_session=$token; HttpOnly; Path=/",
        "Set-Cookie" to "mariner_device=device-token; HttpOnly; Path=/"
    )

    private fun technicalInfoJson(): String =
        """{"probe_state":"ok","source_hdr":false,"high_bit_depth":false,""" +
            """"hdr_output_available":false,"probe_attempts":0,"audio_tracks":[],""" +
            """"subtitle_tracks":[],"summary":{"container":"mp4","video_codec":"h264",""" +
            """"audio_codec":"aac","resolution_width":1920,"resolution_height":1080,""" +
            """"duration_seconds":100.0,"created_at":0,"updated_at":0}}"""

    private fun hlsSessionJson(): String = """{"session_id":"session-1","master_playlist_url":""" +
        """"/api/v1/hls/session-1/master.m3u8","active_tiers":["720p"],""" +
        """"duration_seconds":100.0,"start_seconds":12.5,"delivered_mode":"sdr_tone_mapped"}"""

    private fun jsonResponse(
        code: Int,
        body: String,
        vararg headers: Pair<String, String>
    ): MockResponse {
        val builder = MockResponse.Builder()
            .code(code)
            .addHeader("Content-Type", "application/json")
            .body(body)
        headers.forEach { (name, value) -> builder.addHeader(name, value) }
        return builder.build()
    }

    private suspend fun assertUnauthorized(block: suspend () -> Unit) {
        try {
            block()
            fail("Expected MarinerError.Unauthorized")
        } catch (error: MarinerError.Unauthorized) {
            assertEquals(MarinerError.Unauthorized::class.java, error::class.java)
        }
    }
}
