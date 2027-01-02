package blue.mariner.mariner.core.api

import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceAuthTest {
    @Test
    fun `transport leaves retries to the caller even on immediate retry hint`() = apiTest {
        server.enqueue(jsonResponse(200, fixture("DeviceStartResponse")))
        val challenge = client.startDeviceSignIn()
        repeat(3) { server.enqueue(jsonResponse(503, "{}", "Retry-After" to "0")) }
        server.enqueue(MockResponse.Builder().code(204).build())
        val expected = MarinerError.Server(503, retryAfterSeconds = 0)
        assertEquals(expected, runCatching { challenge.poll() }.exceptionOrNull())
        assertEquals(expected, runCatching { client.logoutEverywhere("user-1") }.exceptionOrNull())
        val decision = runCatching { client.decideDevice("ABCD-2345", "user-1", true) }
        assertEquals(expected, decision.exceptionOrNull())
        assertEquals(4, server.requestCount)
    }

    @Test
    fun `private code remains in anonymous poll body on original mount`() = apiTest(
        createClient = { authenticatedClient(it.url("/mount/").toString()) }
    ) {
        server.enqueue(jsonResponse(200, fixture("DeviceStartResponse")))
        server.enqueue(MockResponse.Builder().code(202).build())
        server.enqueue(jsonResponse(429, "{}", "Retry-After" to "8"))
        server.enqueue(jsonResponse(400, "{}"))

        val challenge = client.startDeviceSignIn()
        assertEquals(server.url("/mount/connect").toString(), challenge.verificationUrl)
        assertFalse(challenge.toString().contains("private-fixture"))
        server.expectRequest("POST", "/mount/api/v1/auth/device/start").assertNoScopedHeaders()
        assertEquals(DevicePollResult.Pending, challenge.poll())
        assertEquals(DevicePollResult.Throttled(8), challenge.poll())
        assertEquals(DevicePollResult.DeniedOrExpired, challenge.poll())
        repeat(3) {
            val request = server.expectRequest("POST", "/mount/api/v1/auth/device/poll")
            request.assertNoScopedHeaders()
            assertEquals(MarinerJson.parseToJsonElement(fixture("DevicePoll")), request.jsonBody())
        }
    }

    @Test
    fun `redirects cannot relay private codes or confirmation headers`() = apiTest {
        server.enqueue(jsonResponse(200, fixture("DeviceStartResponse")))
        val challenge = client.startDeviceSignIn()
        repeat(2) {
            server.enqueue(jsonResponse(307, "{}", "Location" to "/outside"))
        }
        val poll = runCatching { challenge.poll() }.exceptionOrNull()
        val logout = runCatching { client.logoutEverywhere("user-1") }.exceptionOrNull()
        assertEquals(MarinerError.Server(307), poll)
        assertEquals(MarinerError.Server(307), logout)
        assertEquals(3, server.requestCount)
    }

    @Test
    fun `invalid verification address and echoed secrets stay out of errors`() = apiTest {
        val start = fixture("DeviceStartResponse")
        server.enqueue(jsonResponse(200, start.replace("/connect", "//other.example/connect")))
        server.enqueue(jsonResponse(200, start.replace("300", "\"private-fixture\"")))
        repeat(2) {
            val error = runCatching { client.startDeviceSignIn() }.exceptionOrNull()
            assertTrue(error is MarinerError.Decoding)
            assertFalse(error?.stackTraceToString().orEmpty().contains("private-fixture"))
        }
        server.enqueue(jsonResponse(200, start))
        server.enqueue(jsonResponse(503, """{"code":"busy","message":"private-fixture"}"""))
        val challenge = client.startDeviceSignIn()
        val failure = runCatching { challenge.poll() }.exceptionOrNull()
        assertEquals(MarinerError.Server(503), failure)
    }

    @Test
    fun `decisions and logout send only confirmed account with live credentials`() = apiTest {
        for (approve in listOf(true, false)) {
            server.enqueue(MockResponse.Builder().code(204).build())
            client.decideDevice("ABCD-2345", "user-1", approve)
            val request = server.expectRequest("POST", "/api/v1/auth/device/approve")
            request.assertScopedHeaders()
            val body = request.jsonBody()
            assertEquals("user-1", body.getValue("expected_user_id").jsonPrimitive.content)
            assertEquals("ABCD-2345", body.getValue("user_code").jsonPrimitive.content)
            assertEquals(approve.toString(), body.getValue("approve").jsonPrimitive.content)
        }
        server.enqueue(MockResponse.Builder().code(204).build())
        client.logoutEverywhere("user-1")
        val logout = server.expectRequest("DELETE", "/api/v1/me/sessions")
        logout.assertScopedHeaders()
        assertEquals("user-1", logout.headers["X-Mariner-Expected-User"])
        server.enqueue(jsonResponse(409, "{}"))
        val error = runCatching { client.logoutEverywhere("user-1") }.exceptionOrNull()
        assertEquals(MarinerError.Server(409), error)
        server.enqueue(unauthorizedResponse())
        assertUnauthorized { client.decideDevice("ABCD-2345", "user-1", true) }
    }
}
