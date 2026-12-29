package blue.mariner.mariner.party

import blue.mariner.mariner.core.api.AuthCredentials
import blue.mariner.mariner.core.api.AuthCredentialsProvider
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.party.PartyChatKind
import blue.mariner.mariner.core.playback.party.PartyControlAction
import blue.mariner.mariner.core.playback.party.PartyState
import blue.mariner.mariner.discovery.DiscoveryBreadthSessionFixture
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.testSession
import blue.mariner.mariner.playback.FakePlaybackGateway
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionPartyGatewayTest {
    @Test
    fun `lists parties and maps summaries over the authenticated client`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, "[${summaryJson()}]"))
            server.start()
            val session = sessionFor(server)
            val gateway = SessionPartyGateway(session, FakePlaybackGateway())

            val parties = gateway.listParties()

            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/api/v1/parties", request.target)
            assertEquals("Bearer session-token", request.headers["Authorization"])
            assertEquals("device-token", request.headers["X-Mariner-Device"])
            assertEquals("party-1", parties.single().id)
            assertEquals(PartyState.Live, parties.single().state)
            assertEquals(2, parties.single().seatCount)
        }
    }

    @Test
    fun `create join ready start leave chat and control use verified endpoints`() = runTest {
        MockWebServer().use { server ->
            repeat(4) { server.enqueue(jsonResponse(200, detailJson())) }
            repeat(8) { server.enqueue(MockResponse.Builder().code(204).build()) }
            server.start()
            val gateway = SessionPartyGateway(sessionFor(server), FakePlaybackGateway())

            assertEquals("party-1", gateway.createParty("item/1").id)
            val create = server.takeRequest()
            assertEquals("POST", create.method)
            assertEquals("/api/v1/parties", create.target)
            assertTrue(create.body?.utf8().orEmpty().contains("\"item_id\":\"item/1\""))

            assertEquals("party-1", gateway.joinParty("party/1").id)
            assertEquals(
                "POST",
                server.takeRequest().method
            )
            assertEquals("party-1", gateway.setPartyReady("party-1", true).id)
            val readyRequest = server.takeRequest()
            assertEquals("/api/v1/parties/party-1/ready", readyRequest.target)
            assertTrue(readyRequest.body?.utf8().orEmpty().contains("\"ready\":true"))

            assertEquals("party-1", gateway.startParty("party-1").id)
            assertEquals("/api/v1/parties/party-1/start", server.takeRequest().target)

            gateway.sendPartyChat("party-1", PartyChatKind.Text, "Hello")
            val chat = server.takeRequest()
            assertEquals("/api/v1/parties/party-1/chat", chat.target)
            assertEquals(
                """{"kind":"text","body":"Hello"}""",
                chat.body?.utf8()
            )

            gateway.sendPartyChat("party-1", PartyChatKind.Reaction, "\uD83D\uDD25")
            val reaction = server.takeRequest()
            assertEquals("/api/v1/parties/party-1/chat", reaction.target)
            assertEquals("""{"kind":"reaction","body":"🔥"}""", reaction.body?.utf8())

            gateway.controlParty("party-1", PartyControlAction.Play)
            assertEquals("""{"action":"play"}""", server.takeRequest().body?.utf8())
            gateway.controlParty("party-1", PartyControlAction.Pause)
            assertEquals("""{"action":"pause"}""", server.takeRequest().body?.utf8())
            gateway.controlParty("party-1", PartyControlAction.Seek(12.5))
            assertEquals("""{"action":"seek","position":12.5}""", server.takeRequest().body?.utf8())
            gateway.controlParty("party-1", PartyControlAction.SetSubtitle("sub-1"))
            assertEquals(
                """{"action":"set_subtitle","track_id":"sub-1"}""",
                server.takeRequest().body?.utf8()
            )
            gateway.controlParty("party-1", PartyControlAction.SetSubtitle(null))
            val clear = server.takeRequest()
            assertEquals("/api/v1/parties/party-1/control", clear.target)
            assertEquals("""{"action":"set_subtitle"}""", clear.body?.utf8())

            gateway.leaveParty("party-1")
            val leave = server.takeRequest()
            assertEquals("POST", leave.method)
            assertEquals("/api/v1/parties/party-1/leave", leave.target)
            assertEquals(12, server.requestCount)
        }
    }

    @Test
    fun `maps 401 to unauthorized and maps server errors with status`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(401, """{"code":"unauthorized","message":"expired"}"""))
            server.enqueue(jsonResponse(409, """{"code":"conflict","message":"full"}"""))
            server.start()
            val gateway = SessionPartyGateway(sessionFor(server), FakePlaybackGateway())

            val unauthorized = runCatching { gateway.listParties() }.exceptionOrNull()
            assertTrue(unauthorized is MarinerError.Unauthorized)
            val conflict = runCatching { gateway.joinParty("party-1") }.exceptionOrNull()
            assertTrue(conflict is MarinerError.Server)
            assertEquals(409, (conflict as MarinerError.Server).statusCode)
            assertEquals("conflict", conflict.code)
        }
    }

    @Test
    fun `malformed detail payload maps to typed decoding error`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, detailJson().replace("\"lobby\"", "\"future\"")))
            server.start()
            val gateway = SessionPartyGateway(sessionFor(server), FakePlaybackGateway())

            val error = runCatching { gateway.party("party-1") }.exceptionOrNull()

            assertTrue("expected Decoding but was $error", error is MarinerError.Decoding)
        }
    }

    @Test
    fun `stream requests propagate last event id header`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "text/event-stream")
                    .body("data: {}\n\n")
                    .build()
            )
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "text/event-stream")
                    .body("data: {}\n\n")
                    .build()
            )
            server.start()
            val gateway = SessionPartyGateway(sessionFor(server), FakePlaybackGateway())

            gateway.viewerEvents("41").toList()
            gateway.partyEvents("party-1", "42").toList()

            assertEquals("41", server.takeRequest().headers["Last-Event-ID"])
            assertEquals("42", server.takeRequest().headers["Last-Event-ID"])
        }
    }

    @Test
    fun `subtitles map to core tracks and hls uses scoped request without ending`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                jsonResponse(
                    200,
                    """[{"id":"sub-1","media_item_id":"item-1","language":"en",
                            "title":"English","format":"vtt","source":"embedded",
                            "servable":true,"burnable":false,"forced":false,
                            "is_default":true,"hearing_impaired":false,
                            "created_at":0,"updated_at":0}]"""
                )
            )
            server.start()
            val playback = FakePlaybackGateway()
            val gateway = SessionPartyGateway(sessionFor(server), playback)

            val tracks = gateway.subtitles("item-1")
            assertEquals("sub-1", tracks.single().id)
            assertEquals(true, tracks.single().servable)
            assertEquals("/api/v1/items/item-1/subtitles", server.takeRequest().target)

            val request = gateway.partyHlsMediaRequest("session-1")
            assertEquals(
                "/api/v1/hls/session-1/master.m3u8",
                playback.hlsMediaRequests.single()
            )
            assertTrue(request.source.url.contains("/api/v1/hls/session-1/master.m3u8"))
            assertEquals(200, gateway.hlsPlaylistStatus("/api/v1/hls/session-1/master.m3u8"))
            assertTrue(playback.endHlsRequests.isEmpty())
            assertFalse(playback.hlsPlaylistStatusRequests.isEmpty())
        }
    }

    @Test
    fun `account switch during a request is fenced as unauthorized`() = runTest {
        MockWebServer().use { server ->
            lateinit var session: FakeSessionGateway
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    session.sessionState.value = testSession(
                        serverUrl =
                        session.sessionState.value?.serverUrl ?: "https://media.example.com",
                        userId = "user-2",
                        username = "other"
                    )
                    return jsonResponse(200, "[${summaryJson()}]")
                }
            }
            server.start()
            session = sessionFor(server)
            val gateway = SessionPartyGateway(session, FakePlaybackGateway())

            val result = runCatching { gateway.listParties() }.exceptionOrNull()

            assertTrue(result is MarinerError.Unauthorized)
        }
    }

    @Test
    fun `same-account login during a successful request rejects the old response`() = runTest {
        MockWebServer().use { server ->
            server.start()
            val session = DiscoveryBreadthSessionFixture(sessionFor(server))
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    session.relogin()
                    return jsonResponse(200, "[${summaryJson()}]")
                }
            }
            val gateway = SessionPartyGateway(session, FakePlaybackGateway())
            val result = runCatching { gateway.listParties() }.exceptionOrNull()
            assertTrue(result is MarinerError.Unauthorized)
            assertEquals(0, session.unauthorizedCalls)
        }
    }

    private fun sessionFor(server: MockWebServer): FakeSessionGateway {
        val base = server.url("/").toString().trimEnd('/')
        val session = FakeSessionGateway(testSession(serverUrl = base))
        session.client = MarinerApiClient(
            baseUrl = base,
            credentials = AuthCredentialsProvider {
                AuthCredentials("session-token", "device-token")
            }
        )
        return session
    }

    private fun jsonResponse(code: Int, body: String): MockResponse = MockResponse.Builder()
        .code(code)
        .addHeader("Content-Type", "application/json")
        .body(body)
        .build()

    private fun summaryJson() = """
        {"id":"party-1","item_id":"item-1","item_title":"Arrival",
         "poster_url":"/poster","state":"live","seat_count":2,
         "created_by_name":"Alex","created_by_avatar_key":null}
    """.trimIndent()

    private fun detailJson() = """
        {"id":"party-1","item_id":"item-1","item_title":"Arrival",
         "poster_url":"/poster","state":"lobby",
         "created_by":{"user_id":"user-1","display_name":"Alex","avatar_key":null},
         "seats":[{"user_id":"user-1","display_name":"Alex","ready":false,
                   "connected":true,"avatar_key":null}],
         "duration_seconds":120.0,"recent_chat":[],"transport":null}
    """.trimIndent()
}
