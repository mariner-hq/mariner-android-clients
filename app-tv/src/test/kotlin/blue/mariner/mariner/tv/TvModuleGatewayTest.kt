package blue.mariner.mariner.tv

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.AuthCredentials
import blue.mariner.mariner.core.api.AuthCredentialsProvider
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackProfile
import blue.mariner.mariner.core.session.DataStoreServerAddressPreferences
import blue.mariner.mariner.core.session.EncryptedSessionPersistence
import blue.mariner.mariner.core.session.InMemoryServerAddressPreferences
import blue.mariner.mariner.core.session.InMemorySessionPersistence
import blue.mariner.mariner.core.session.SessionStore
import blue.mariner.mariner.tv.di.TvModule
import blue.mariner.mariner.tv.gateway.SessionTvGateway
import blue.mariner.mariner.tv.playback.Media3TvPlaybackEngine
import blue.mariner.mariner.tv.playback.TvPlaybackTicker
import blue.mariner.mariner.tv.session.SessionStoreGateway
import kotlinx.coroutines.test.runTest
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TvModuleTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `module wiring provides encrypted persistence preferences and playback seams`() = runTest {
        val persistence = TvModule.provideSessionPersistence(context)
        val addresses = TvModule.provideServerAddressPreferences(context)
        assertTrue(persistence is EncryptedSessionPersistence)
        assertTrue(addresses is DataStoreServerAddressPreferences)
        persistence.clear()
        addresses.clear()
        assertNull(addresses.restore())

        val store = SessionStore(
            InMemorySessionPersistence(),
            InMemoryServerAddressPreferences()
        )
        val sessionGateway = TvModule.provideSessionGateway(store)
        assertTrue(sessionGateway is SessionStoreGateway)
        val gateway = TvModule.provideTvGateway(sessionGateway)
        assertTrue(gateway is SessionTvGateway)
        assertNotNull(TvModule.provideTvErrorMessages(context))
        val capabilities = TvModule.providePlaybackCapabilities()
        assertTrue(capabilities.hdrVideoCodecs.isEmpty())
        assertTrue(capabilities.highBitDepthVideoCodecs.isEmpty())
        assertTrue(TvModule.provideTvPlaybackEngine(context) is Media3TvPlaybackEngine)
        assertTrue(TvModule.provideTvPlaybackTicker() is TvPlaybackTicker)
        val ids = TvModule.provideTvPlaybackClientSessionIdProvider()
        assertNotEquals(ids.newId(), ids.newId())
    }

    @Test
    fun `session module store restores empty and signs out without error`() = runTest {
        val store = TvModule.provideSessionStore(
            TvModule.provideSessionPersistence(context),
            InMemoryServerAddressPreferences("https://media.example.com")
        )
        store.restore()
        assertNull(store.session.value)
        val gateway = TvModule.provideSessionGateway(store)
        gateway.signOut()
        assertNull(gateway.notice.value)
        assertFalse(store.session.value != null)
    }
}

@RunWith(RobolectricTestRunner::class)
class SessionTvGatewayTest {
    private val credentials = AuthCredentialsProvider {
        AuthCredentials(sessionToken = "session-token", deviceToken = "device-token")
    }

    @Test
    fun `TV loads item markers through the scoped authenticated client`() = runTest {
        MockWebServer().use { server ->
            val response = """{"analysis_status":"pending","markers":[
                {"id":"two","kind":"chapter","source":"embedded","start_seconds":10.25},
                {"id":"one","kind":"chapter","source":"embedded","start_seconds":0},
                {"id":"bad","kind":"chapter","source":"embedded","start_seconds":-2}
            ]}"""
            server.enqueue(MockResponse.Builder().code(200).body(response).build())
            server.start()
            val url = server.url("/mariner").toString()
            val session = FakeTvSessionGateway(testTvSession(serverUrl = url))
            session.client = MarinerApiClient(url, credentials)
            val responseMarkers = SessionTvGateway(session).markers("item-1")
            assertEquals(listOf("one", "two"), responseMarkers.chapters.map { it.id })
            assertTrue(responseMarkers.isAnalysisPending)
            val request = server.takeRequest()
            assertEquals("/mariner/api/v1/items/item-1/markers", request.target)
            assertEquals("Bearer session-token", request.headers["Authorization"])
            assertEquals("device-token", request.headers["X-Mariner-Device"])
        }
    }

    @Test
    fun `TV reads typed profile settings and sends the absolute HLS audio index once`() = runTest {
        MockWebServer().use { server ->
            val metadata = """"section":"playback","source":"profile","hidden":false"""
            val prefs = """{"preferences":[
                {"key":"playback.save_percent","kind":"int","value":1,$metadata},
                {"key":"playback.completion_percent","kind":"int","value":88,$metadata},
                {"key":"playback.preferred_audio_language","kind":"language","value":"fr",$metadata}
            ]}"""
            val response = """{"session_id":"abc","master_playlist_url":"/master.m3u8",
                "duration_seconds":100,"start_seconds":0}"""
            server.enqueue(MockResponse.Builder().code(200).body(prefs).build())
            server.enqueue(MockResponse.Builder().code(200).body(response).build())
            server.start()
            val url = server.url("/").toString().trimEnd('/')
            val session = FakeTvSessionGateway(initialSession = testTvSession(serverUrl = url))
            session.client = MarinerApiClient(url, credentials)
            val gateway = SessionTvGateway(session)
            assertEquals(PlaybackProfile(1, 88, "fr"), gateway.playbackProfile())
            assertEquals("/api/v1/me/preferences", server.takeRequest().target)
            gateway.startHlsSession("item-1", audioIndex = 7)
            assertEquals("/api/v1/items/item-1/hls?audio_index=7", server.takeRequest().target)
        }
    }

    @Test
    fun `gateway sends scoped auth headers and builds scoped direct and hls media requests`() =
        runTest {
            MockWebServer().use { server ->
                server.enqueue(MockResponse.Builder().code(200).body("{}").build())
                server.enqueue(MockResponse.Builder().code(200).body("{}").build())
                server.enqueue(MockResponse.Builder().code(200).body("#EXTM3U").build())
                server.start()
                val baseUrl = server.url("/mariner").toString().trimEnd('/')
                val sessionGateway = FakeTvSessionGateway(
                    initialSession = testTvSession(serverUrl = baseUrl)
                )
                sessionGateway.client = MarinerApiClient(baseUrl, credentials)
                val gateway = SessionTvGateway(sessionGateway)

                val home = gateway.home()
                val request = server.takeRequest()
                assertTrue(home.libraries.isEmpty())
                assertEquals("/mariner/api/v1/home", request.target)
                assertEquals("Bearer session-token", request.headers["Authorization"])
                assertEquals("device-token", request.headers["X-Mariner-Device"])

                val direct = gateway.directMediaRequest("item-1", startSeconds = 12.5)
                assertEquals(PlaybackMode.Direct, direct.source.mode)
                assertEquals(
                    "$baseUrl/api/v1/items/item-1/stream?start_seconds=12.5",
                    direct.source.url
                )
                assertNotNull(direct.httpClient)
                assertNotNull(gateway.mediaRequests())
                assertEquals(
                    direct.source.url,
                    gateway.streamRequest("item-1", startSeconds = 12.5).source.url
                )
                assertFalse(direct.toString().contains("session-token"))
                assertFalse(direct.toString().contains("device-token"))

                val hls = gateway.hlsMediaRequest("/api/v1/hls/session-1/master.m3u8")
                assertEquals(PlaybackMode.Hls, hls.source.mode)
                assertEquals(
                    "$baseUrl/api/v1/hls/session-1/master.m3u8",
                    hls.source.url
                )
                assertNotNull(hls.httpClient)
                assertEquals(
                    hls.source.url,
                    gateway.hlsPlaylistRequest("/api/v1/hls/session-1/master.m3u8").source.url
                )

                assertEquals(200, gateway.hlsPlaylistStatus("/api/v1/hls/session-1/master.m3u8"))
                val statusRequest = server.takeRequest()
                assertEquals("/mariner/api/v1/hls/session-1/master.m3u8", statusRequest.target)
                assertEquals("Bearer session-token", statusRequest.headers["Authorization"])
            }
        }

    @Test
    fun `gateway rejects calls without active session or client`() = runTest {
        val gateway = SessionTvGateway(FakeTvSessionGateway(initialSession = null))
        var failure: Throwable? = null
        try {
            gateway.home()
        } catch (error: Throwable) {
            failure = error
        }
        assertTrue(failure is MarinerError.Unauthorized)

        val noClient = SessionTvGateway(FakeTvSessionGateway())
        failure = null
        try {
            noClient.home()
        } catch (error: Throwable) {
            failure = error
        }
        assertTrue(failure is MarinerError.Unauthorized)
    }

    @Test
    fun `gateway maps blank and unsafe path ids to decoding without sending requests`() = runTest {
        MockWebServer().use { server ->
            server.start()
            val baseUrl = server.url("/").toString().trimEnd('/')
            val sessionGateway = FakeTvSessionGateway(
                initialSession = testTvSession(serverUrl = baseUrl)
            )
            sessionGateway.client = MarinerApiClient(baseUrl, credentials)
            val gateway = SessionTvGateway(sessionGateway)
            val unsafeIds = listOf("", " ", "../", "%2e%2e", "item\\evil")

            suspend fun assertDecoding(block: suspend () -> Unit) {
                val failure = try {
                    block()
                    null
                } catch (error: Throwable) {
                    error
                }
                assertTrue("expected Decoding but was $failure", failure is MarinerError.Decoding)
            }

            unsafeIds.forEach { id ->
                assertDecoding { gateway.item(id) }
                assertDecoding { gateway.show(id) }
                assertDecoding { gateway.season(id) }
                assertDecoding { gateway.seasonItems(id) }
                assertDecoding { gateway.technicalInfo(id) }
                assertDecoding { gateway.playbackState(id) }
                assertDecoding {
                    gateway.updatePlaybackState(
                        id,
                        blue.mariner.mariner.core.api.PlaybackUpdateRequest(1.0, 10.0)
                    )
                }
                assertDecoding {
                    gateway.startHlsSession(
                        itemId = id,
                        startSeconds = 0.0,
                        clientSessionId = "client-1"
                    )
                }
                assertDecoding { gateway.endHlsSession(id, "client-1") }
                val directFailure = try {
                    gateway.directMediaRequest(id, null)
                    null
                } catch (error: Throwable) {
                    error
                }
                assertTrue(
                    "expected Decoding for direct $id but was $directFailure",
                    directFailure is MarinerError.Decoding
                )
            }
            val badUrlFailure = try {
                gateway.hlsMediaRequest("ftp://example.com/master.m3u8")
                null
            } catch (error: Throwable) {
                error
            }
            assertTrue(badUrlFailure is MarinerError.Decoding)
            assertDecoding { gateway.hlsPlaylistStatus("https://evil.example.com/master.m3u8") }
            assertEquals(0, server.requestCount)
        }
    }

    @Test
    fun `gateway maps malformed response bodies to decoding`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse.Builder().code(200).body("{not-json").build())
            server.enqueue(MockResponse.Builder().code(200).body("{}").build())
            server.start()
            val baseUrl = server.url("/").toString().trimEnd('/')
            val sessionGateway = FakeTvSessionGateway(
                initialSession = testTvSession(serverUrl = baseUrl)
            )
            sessionGateway.client = MarinerApiClient(baseUrl, credentials)
            val gateway = SessionTvGateway(sessionGateway)
            val malformedHome = try {
                gateway.home()
                null
            } catch (error: Throwable) {
                error
            }
            assertTrue(malformedHome is MarinerError.Decoding)
            val missingFields = try {
                gateway.item("item-1")
                null
            } catch (error: Throwable) {
                error
            }
            assertTrue(missingFields is MarinerError.Decoding)
        }
    }

    @Test
    fun `gateway fences a response after account switch during request`() = runTest {
        MockWebServer().use { server ->
            val sessionGateway = FakeTvSessionGateway()
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    sessionGateway.sessionState.value = null
                    return MockResponse.Builder().code(200).body("{}").build()
                }
            }
            server.start()
            val baseUrl = server.url("/").toString().trimEnd('/')
            sessionGateway.sessionState.value = testTvSession(serverUrl = baseUrl)
            sessionGateway.client = MarinerApiClient(baseUrl, credentials)
            val gateway = SessionTvGateway(sessionGateway)

            var failure: Throwable? = null
            try {
                gateway.home()
            } catch (error: Throwable) {
                failure = error
            }
            assertTrue(failure is MarinerError.Unauthorized)
        }
    }
}
