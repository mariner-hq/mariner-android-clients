package blue.mariner.mariner.core.api

import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PartyApiClientTest {
    @Test
    fun `list parties sends GET and decodes visible party summaries`() = apiTest {
        server.enqueue(jsonResponse(200, "[${fixture("PartySummaryResponse")}]"))

        val parties = client.listParties()

        val request = server.expectRequest("GET", "/api/v1/parties")
        request.assertScopedHeaders()
        assertEquals(1, parties.size)
        val summary = parties.single()
        assertEquals("party-1", summary.id)
        assertEquals("item-1", summary.itemId)
        assertEquals("Sample Movie", summary.itemTitle)
        assertEquals("/api/v1/items/item-1/images/poster", summary.posterUrl)
        assertEquals("lobby", summary.state)
        assertEquals(2, summary.seatCount)
        assertEquals("Alex", summary.createdByName)
        assertEquals("1", summary.createdByAvatarKey)
    }

    @Test
    fun `create party posts the item body and decodes lobby detail`() = apiTest {
        server.enqueue(jsonResponse(200, fixture("PartyDetailResponse")))

        val party = client.createParty("item/1?raw")

        val request = server.expectRequest("POST", "/api/v1/parties")
        request.assertAuthenticated()
        assertEquals(
            "application/json",
            request.headers["Content-Type"]?.substringBefore(';')
        )
        val body = request.jsonBody()
        assertEquals(setOf("item_id"), body.keys)
        assertEquals("item/1?raw", body.getValue("item_id").jsonPrimitive.content)
        assertEquals("party-1", party.id)
        assertEquals("live", party.state)
        assertEquals("Sample Movie", party.itemTitle)
        assertEquals(1, party.seats.size)
        assertEquals(7L, party.recentChat.single().id)
        assertTrue(party.transport?.playing == true)
    }

    @Test
    fun `party join ready and start escape the party id and decode detail`() = apiTest {
        repeat(4) { server.enqueue(jsonResponse(200, fixture("PartyDetailResponse"))) }

        val detail = client.party("party/1")
        val joined = client.joinParty("party/1")
        val ready = client.setPartyReady("party/1", true)
        val started = client.startParty("party/1")

        val getRequest = server.expectRequest("GET", "/api/v1/parties/party%2F1")
        assertEquals("Bearer session-token", getRequest.headers["Authorization"])

        val joinRequest = server.expectRequest("POST", "/api/v1/parties/party%2F1/join")
        assertEquals("device-token", joinRequest.headers["X-Mariner-Device"])

        val readyRequest = server.expectRequest("POST", "/api/v1/parties/party%2F1/ready")
        val readyBody = readyRequest.jsonBody()
        assertEquals(setOf("ready"), readyBody.keys)
        assertTrue(readyBody.getValue("ready").jsonPrimitive.content.toBoolean())

        val startRequest = server.expectRequest("POST", "/api/v1/parties/party%2F1/start")
        assertEquals("fr-CA", startRequest.headers["Accept-Language"])

        listOf(detail, joined, ready, started).forEach { party ->
            assertEquals("party-1", party.id)
            assertEquals("live", party.state)
            assertEquals(1, party.seats.size)
            assertEquals("party-session-1", party.transport?.session?.sessionId)
        }
    }

    @Test
    fun `leave chat and control accept 204 and send verified bodies`() = apiTest {
        repeat(8) { server.enqueue(MockResponse.Builder().code(204).build()) }

        client.leaveParty("party/1")
        client.sendPartyChat("party/1", ChatRequest(kind = "text", body = "Hello there"))
        client.sendPartyChat("party/1", ChatRequest(kind = "reaction", body = "🔥"))
        client.controlParty("party/1", ControlAction.play())
        client.controlParty("party/1", ControlAction.pause())
        client.controlParty("party/1", ControlAction.seek(42.5))
        client.controlParty("party/1", ControlAction.setSubtitle("subtitle-1"))
        client.controlParty("party/1", ControlAction.setSubtitle(null))

        val leaveRequest = server.expectRequest("POST", "/api/v1/parties/party%2F1/leave")
        assertEquals("Bearer session-token", leaveRequest.headers["Authorization"])

        val textRequest = server.expectRequest("POST", "/api/v1/parties/party%2F1/chat")
        assertEquals(
            "application/json",
            textRequest.headers["Content-Type"]?.substringBefore(';')
        )
        val textBody = textRequest.jsonBody()
        assertEquals(setOf("kind", "body"), textBody.keys)
        assertEquals("text", textBody.getValue("kind").jsonPrimitive.content)
        assertEquals("Hello there", textBody.getValue("body").jsonPrimitive.content)

        val reactionRequest = server.takeRequest()
        val reactionBody = reactionRequest.jsonBody()
        assertEquals("reaction", reactionBody.getValue("kind").jsonPrimitive.content)
        assertEquals("🔥", reactionBody.getValue("body").jsonPrimitive.content)

        val playRequest = server.expectRequest("POST", "/api/v1/parties/party%2F1/control")
        val playBody = playRequest.jsonBody()
        assertEquals(setOf("action"), playBody.keys)
        assertEquals("play", playBody.getValue("action").jsonPrimitive.content)

        val pauseBody = server.takeRequest().jsonBody()
        assertEquals(setOf("action"), pauseBody.keys)
        assertEquals("pause", pauseBody.getValue("action").jsonPrimitive.content)

        val seekBody = server.takeRequest().jsonBody()
        assertEquals(setOf("action", "position"), seekBody.keys)
        assertEquals("seek", seekBody.getValue("action").jsonPrimitive.content)
        assertEquals(42.5, seekBody.getValue("position").jsonPrimitive.content.toDouble(), 0.0)

        val subtitleBody = server.takeRequest().jsonBody()
        assertEquals(setOf("action", "track_id"), subtitleBody.keys)
        assertEquals("set_subtitle", subtitleBody.getValue("action").jsonPrimitive.content)
        assertEquals(
            "subtitle-1",
            subtitleBody.getValue("track_id").jsonPrimitive.content
        )

        val clearBody = server.takeRequest().jsonBody()
        assertEquals(setOf("action"), clearBody.keys)
        assertEquals("set_subtitle", clearBody.getValue("action").jsonPrimitive.content)
    }

    @Test
    fun `party endpoints map 401 responses to Unauthorized`() = apiTest {
        repeat(9) {
            server.enqueue(unauthorizedResponse())
        }

        assertUnauthorized { client.listParties() }
        assertUnauthorized { client.createParty("item-1") }
        assertUnauthorized { client.party("party-1") }
        assertUnauthorized { client.joinParty("party-1") }
        assertUnauthorized { client.leaveParty("party-1") }
        assertUnauthorized { client.setPartyReady("party-1", true) }
        assertUnauthorized { client.startParty("party-1") }
        assertUnauthorized {
            client.sendPartyChat("party-1", ChatRequest("text", "Hello"))
        }
        assertUnauthorized { client.controlParty("party-1", ControlAction.pause()) }
    }

    @Test
    fun `party errors preserve status code message and server error code`() = apiTest {
        server.enqueue(jsonResponse(404, """{"code":"not_found","message":"item not found"}"""))
        server.enqueue(
            jsonResponse(
                422,
                """{"code":"unprocessable_entity","message":"this item cannot be watched together"}"""
            )
        )
        server.enqueue(
            jsonResponse(404, """{"code":"not_found","message":"party not found"}""")
        )
        server.enqueue(
            jsonResponse(409, """{"code":"conflict","message":"this party is full"}""")
        )
        server.enqueue(
            jsonResponse(
                403,
                """{"code":"forbidden","message":"you are not a participant in this party"}"""
            )
        )
        server.enqueue(
            jsonResponse(
                503,
                """{"code":"service_unavailable","message":"another stream is being transcoded"}"""
            )
        )
        server.enqueue(
            jsonResponse(
                429,
                """{"code":"too_many_requests","message":"you are sending messages too quickly"}"""
            )
        )
        server.enqueue(
            jsonResponse(
                422,
                """{"code":"unprocessable_entity","message":"subtitle track cannot be burned"}"""
            )
        )

        assertEquals(
            MarinerError.Server(404, "item not found", "not_found"),
            runCatching { client.createParty("item-1") }.exceptionOrNull()
        )
        assertEquals(
            MarinerError.Server(
                422,
                "this item cannot be watched together",
                "unprocessable_entity"
            ),
            runCatching { client.createParty("item-2") }.exceptionOrNull()
        )
        assertEquals(
            MarinerError.Server(404, "party not found", "not_found"),
            runCatching { client.party("party-1") }.exceptionOrNull()
        )
        assertEquals(
            MarinerError.Server(409, "this party is full", "conflict"),
            runCatching { client.joinParty("party-1") }.exceptionOrNull()
        )
        assertEquals(
            MarinerError.Server(
                403,
                "you are not a participant in this party",
                "forbidden"
            ),
            runCatching { client.leaveParty("party-1") }.exceptionOrNull()
        )
        assertEquals(
            MarinerError.Server(
                503,
                "another stream is being transcoded",
                "service_unavailable"
            ),
            runCatching { client.startParty("party-1") }.exceptionOrNull()
        )
        assertEquals(
            MarinerError.Server(
                429,
                "you are sending messages too quickly",
                "too_many_requests"
            ),
            runCatching {
                client.sendPartyChat("party-1", ChatRequest("text", "Hello"))
            }.exceptionOrNull()
        )
        assertEquals(
            MarinerError.Server(
                422,
                "subtitle track cannot be burned",
                "unprocessable_entity"
            ),
            runCatching {
                client.controlParty("party-1", ControlAction.play())
            }.exceptionOrNull()
        )
    }

    @Test
    fun `empty party response bodies map to Decoding errors`() = apiTest {
        repeat(2) {
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "application/json")
                    .body("")
                    .build()
            )
        }

        val listError = runCatching { client.listParties() }.exceptionOrNull()
        assertTrue("expected Decoding but was $listError", listError is MarinerError.Decoding)
        val detailError = runCatching { client.party("party-1") }.exceptionOrNull()
        assertTrue(
            "expected Decoding but was $detailError",
            detailError is MarinerError.Decoding
        )
    }

    @Test
    fun `party endpoints reject unsafe party ids before sending a request`() = apiTest {
        listOf("", "..", "../secret", "a\\b", "a%2Fb").forEach { unsafe ->
            assertRejected { client.party(unsafe) }
            assertRejected { client.joinParty(unsafe) }
            assertRejected { client.leaveParty(unsafe) }
            assertRejected { client.setPartyReady(unsafe, true) }
            assertRejected { client.startParty(unsafe) }
            assertRejected {
                client.sendPartyChat(unsafe, ChatRequest("text", "Hello"))
            }
            assertRejected { client.controlParty(unsafe, ControlAction.play()) }
            assertRejected { client.partyEvents(unsafe) }
        }
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `party calls preserve cancellation instead of mapping to a network error`() = apiTest {
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "application/json")
                .body(fixture("PartyDetailResponse"))
                .headersDelay(5, TimeUnit.SECONDS)
                .build()
        )
        assertCancelledInFlight { client.party("party-1") }
    }
}
