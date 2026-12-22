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

class PartyApiClientTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `list parties sends GET and decodes visible party summaries`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, "[${fixture("PartySummaryResponse")}]"))
            server.start()
            val client = client(server)

            val parties = client.listParties()

            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/api/v1/parties", request.target)
            assertEquals("Bearer session-token", request.headers["Authorization"])
            assertEquals("device-token", request.headers["X-Mariner-Device"])
            assertEquals("fr-CA", request.headers["Accept-Language"])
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
    }

    @Test
    fun `create party posts the item body and decodes lobby detail`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, fixture("PartyDetailResponse")))
            server.start()
            val client = client(server)

            val party = client.createParty("item/1?raw")

            val request = server.takeRequest()
            assertEquals("POST", request.method)
            assertEquals("/api/v1/parties", request.target)
            assertEquals("Bearer session-token", request.headers["Authorization"])
            assertEquals("device-token", request.headers["X-Mariner-Device"])
            assertEquals(
                "application/json",
                request.headers["Content-Type"]?.substringBefore(';')
            )
            val body = json.parseToJsonElement(checkNotNull(request.body).utf8()).jsonObject
            assertEquals(setOf("item_id"), body.keys)
            assertEquals("item/1?raw", body.getValue("item_id").jsonPrimitive.content)
            assertEquals("party-1", party.id)
            assertEquals("live", party.state)
            assertEquals("Sample Movie", party.itemTitle)
            assertEquals(1, party.seats.size)
            assertEquals(7L, party.recentChat.single().id)
            assertTrue(party.transport?.playing == true)
        }
    }

    @Test
    fun `party join ready and start escape the party id and decode detail`() = runTest {
        MockWebServer().use { server ->
            repeat(4) { server.enqueue(jsonResponse(200, fixture("PartyDetailResponse"))) }
            server.start()
            val client = client(server)

            val detail = client.party("party/1")
            val joined = client.joinParty("party/1")
            val ready = client.setPartyReady("party/1", true)
            val started = client.startParty("party/1")

            val getRequest = server.takeRequest()
            assertEquals("GET", getRequest.method)
            assertEquals("/api/v1/parties/party%2F1", getRequest.target)
            assertEquals("Bearer session-token", getRequest.headers["Authorization"])

            val joinRequest = server.takeRequest()
            assertEquals("POST", joinRequest.method)
            assertEquals("/api/v1/parties/party%2F1/join", joinRequest.target)
            assertEquals("device-token", joinRequest.headers["X-Mariner-Device"])

            val readyRequest = server.takeRequest()
            assertEquals("POST", readyRequest.method)
            assertEquals("/api/v1/parties/party%2F1/ready", readyRequest.target)
            val readyBody = json.parseToJsonElement(
                checkNotNull(readyRequest.body).utf8()
            ).jsonObject
            assertEquals(setOf("ready"), readyBody.keys)
            assertTrue(readyBody.getValue("ready").jsonPrimitive.content.toBoolean())

            val startRequest = server.takeRequest()
            assertEquals("POST", startRequest.method)
            assertEquals("/api/v1/parties/party%2F1/start", startRequest.target)
            assertEquals("fr-CA", startRequest.headers["Accept-Language"])

            listOf(detail, joined, ready, started).forEach { party ->
                assertEquals("party-1", party.id)
                assertEquals("live", party.state)
                assertEquals(1, party.seats.size)
                assertEquals("party-session-1", party.transport?.session?.sessionId)
            }
        }
    }

    @Test
    fun `leave chat and control accept 204 and send verified bodies`() = runTest {
        MockWebServer().use { server ->
            repeat(8) { server.enqueue(MockResponse.Builder().code(204).build()) }
            server.start()
            val client = client(server)

            client.leaveParty("party/1")
            client.sendPartyChat("party/1", ChatRequest(kind = "text", body = "Hello there"))
            client.sendPartyChat("party/1", ChatRequest(kind = "reaction", body = "🔥"))
            client.controlParty("party/1", ControlAction.play())
            client.controlParty("party/1", ControlAction.pause())
            client.controlParty("party/1", ControlAction.seek(42.5))
            client.controlParty("party/1", ControlAction.setSubtitle("subtitle-1"))
            client.controlParty("party/1", ControlAction.setSubtitle(null))

            val leaveRequest = server.takeRequest()
            assertEquals("POST", leaveRequest.method)
            assertEquals("/api/v1/parties/party%2F1/leave", leaveRequest.target)
            assertEquals("Bearer session-token", leaveRequest.headers["Authorization"])

            val textRequest = server.takeRequest()
            assertEquals("POST", textRequest.method)
            assertEquals("/api/v1/parties/party%2F1/chat", textRequest.target)
            assertEquals(
                "application/json",
                textRequest.headers["Content-Type"]?.substringBefore(';')
            )
            val textBody = json.parseToJsonElement(
                checkNotNull(textRequest.body).utf8()
            ).jsonObject
            assertEquals(setOf("kind", "body"), textBody.keys)
            assertEquals("text", textBody.getValue("kind").jsonPrimitive.content)
            assertEquals("Hello there", textBody.getValue("body").jsonPrimitive.content)

            val reactionRequest = server.takeRequest()
            val reactionBody = json.parseToJsonElement(
                checkNotNull(reactionRequest.body).utf8()
            ).jsonObject
            assertEquals("reaction", reactionBody.getValue("kind").jsonPrimitive.content)
            assertEquals("🔥", reactionBody.getValue("body").jsonPrimitive.content)

            val playRequest = server.takeRequest()
            assertEquals("POST", playRequest.method)
            assertEquals("/api/v1/parties/party%2F1/control", playRequest.target)
            val playBody = json.parseToJsonElement(
                checkNotNull(playRequest.body).utf8()
            ).jsonObject
            assertEquals(setOf("action"), playBody.keys)
            assertEquals("play", playBody.getValue("action").jsonPrimitive.content)

            val pauseBody = json.parseToJsonElement(
                checkNotNull(server.takeRequest().body).utf8()
            ).jsonObject
            assertEquals(setOf("action"), pauseBody.keys)
            assertEquals("pause", pauseBody.getValue("action").jsonPrimitive.content)

            val seekBody = json.parseToJsonElement(
                checkNotNull(server.takeRequest().body).utf8()
            ).jsonObject
            assertEquals(setOf("action", "position"), seekBody.keys)
            assertEquals("seek", seekBody.getValue("action").jsonPrimitive.content)
            assertEquals(42.5, seekBody.getValue("position").jsonPrimitive.content.toDouble(), 0.0)

            val subtitleBody = json.parseToJsonElement(
                checkNotNull(server.takeRequest().body).utf8()
            ).jsonObject
            assertEquals(setOf("action", "track_id"), subtitleBody.keys)
            assertEquals("set_subtitle", subtitleBody.getValue("action").jsonPrimitive.content)
            assertEquals(
                "subtitle-1",
                subtitleBody.getValue("track_id").jsonPrimitive.content
            )

            val clearBody = json.parseToJsonElement(
                checkNotNull(server.takeRequest().body).utf8()
            ).jsonObject
            assertEquals(setOf("action"), clearBody.keys)
            assertEquals("set_subtitle", clearBody.getValue("action").jsonPrimitive.content)
        }
    }

    @Test
    fun `party endpoints map 401 responses to Unauthorized`() = runTest {
        MockWebServer().use { server ->
            repeat(9) {
                server.enqueue(
                    jsonResponse(
                        401,
                        """{"code":"unauthorized","message":"authentication required"}"""
                    )
                )
            }
            server.start()
            val client = client(server)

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
    }

    @Test
    fun `party errors preserve status code message and server error code`() = runTest {
        MockWebServer().use { server ->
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
            server.start()
            val client = client(server)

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
    }

    @Test
    fun `empty party response bodies map to Decoding errors`() = runTest {
        MockWebServer().use { server ->
            repeat(2) {
                server.enqueue(
                    MockResponse.Builder()
                        .code(200)
                        .addHeader("Content-Type", "application/json")
                        .body("")
                        .build()
                )
            }
            server.start()
            val client = client(server)

            val listError = runCatching { client.listParties() }.exceptionOrNull()
            assertTrue("expected Decoding but was $listError", listError is MarinerError.Decoding)
            val detailError = runCatching { client.party("party-1") }.exceptionOrNull()
            assertTrue(
                "expected Decoding but was $detailError",
                detailError is MarinerError.Decoding
            )
        }
    }

    @Test
    fun `party endpoints reject unsafe party ids before sending a request`() = runTest {
        MockWebServer().use { server ->
            server.start()
            val client = client(server)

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
    }

    @Test
    fun `party calls preserve cancellation instead of mapping to a network error`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "application/json")
                    .body(fixture("PartyDetailResponse"))
                    .headersDelay(5, TimeUnit.SECONDS)
                    .build()
            )
            server.start()
            val client = client(server)
            val deferred = async(Dispatchers.IO) { client.party("party-1") }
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
