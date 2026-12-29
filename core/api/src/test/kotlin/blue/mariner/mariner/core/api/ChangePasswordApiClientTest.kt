package blue.mariner.mariner.core.api

import java.io.IOException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChangePasswordApiClientTest {
    @Test
    fun `change password sends both passwords and decodes the status`() = apiTest {
        server.enqueue(jsonResponse(200, fixture("ChangePasswordResponse")))
        server.enqueue(jsonResponse(200, fixture("ChangePasswordResponse")))

        val result = client.changePassword("current-secret", "new-secret")
        val fromRequest = client.changePassword(
            ChangePasswordRequest("current-secret", "new-secret")
        )

        val request = server.expectRequest("PUT", "/api/v1/me/password")
        assertEquals("Bearer session-token", request.headers["Authorization"])
        val body = request.jsonBody()
        assertEquals("current-secret", body.getValue("current_password").jsonPrimitive.content)
        assertEquals("new-secret", body.getValue("new_password").jsonPrimitive.content)
        val secondBody = server.takeRequest().jsonBody()
        assertEquals(
            "current-secret",
            secondBody.getValue("current_password").jsonPrimitive.content
        )
        assertEquals("password_changed", result.status)
        assertEquals("password_changed", fromRequest.status)
        assertFalse(result.toString().contains("current-secret"))
    }

    @Test
    fun `change password distinguishes wrong current password from expired session`() = apiTest {
        server.enqueue(
            jsonResponse(
                401,
                """{"code":"unauthorized","message":"invalid username or password"}"""
            )
        )
        server.enqueue(jsonResponse(200, fixture("User")))
        server.enqueue(unauthorizedResponse())
        server.enqueue(unauthorizedResponse())
        server.enqueue(
            jsonResponse(
                422,
                """{"code":"unprocessable_entity","message":"password too short"}"""
            )
        )
        server.enqueue(
            MockResponse.Builder()
                .code(429)
                .addHeader("Content-Type", "application/json")
                .addHeader("Retry-After", "30")
                .body("""{"code":"too_many_requests","message":"too many attempts"}""")
                .build()
        )

        val wrong = runCatching {
            client.changePassword("wrong", "newpass12")
        }.exceptionOrNull()
        val expired = runCatching {
            client.changePassword("current", "newpass12")
        }.exceptionOrNull()
        val short = runCatching {
            client.changePassword("current", "short")
        }.exceptionOrNull()
        val throttled = runCatching {
            client.changePassword("current", "newpass12")
        }.exceptionOrNull()

        assertEquals(
            MarinerError.Server(401, "invalid username or password", "unauthorized"),
            wrong
        )
        assertFalse(wrong is MarinerError.Unauthorized)
        assertEquals(MarinerError.Unauthorized(), expired)
        assertEquals(
            MarinerError.Server(422, "password too short", "unprocessable_entity"),
            short
        )
        assertEquals(
            MarinerError.Server(
                429,
                "too many attempts",
                "too_many_requests",
                retryAfterSeconds = 30
            ),
            throttled
        )
        val wrongRequest = server.takeRequest()
        assertEquals("/api/v1/me/password", wrongRequest.target)
        val wrongProbe = server.expectRequest("GET", "/api/v1/auth/me")
        wrongProbe.assertAuthenticated()
        assertEquals("/api/v1/me/password", server.takeRequest().target)
        assertEquals("/api/v1/auth/me", server.takeRequest().target)
        assertEquals("/api/v1/me/password", server.takeRequest().target)
        assertEquals("/api/v1/me/password", server.takeRequest().target)
    }

    @Test
    fun `change password probes auth me for unexpected 401 wording with a valid session`() =
        apiTest {
            server.enqueue(
                jsonResponse(
                    401,
                    """{"code":"unauthorized","message":"mot de passe actuel incorrect"}"""
                )
            )
            server.enqueue(jsonResponse(200, fixture("User")))

            val error = runCatching {
                client.changePassword("wrong", "newpass12")
            }.exceptionOrNull()

            assertEquals(
                MarinerError.Server(
                    401,
                    "mot de passe actuel incorrect",
                    "unauthorized"
                ),
                error
            )
            assertFalse(error is MarinerError.Unauthorized)
            assertEquals("/api/v1/me/password", server.takeRequest().target)
            assertEquals("/api/v1/auth/me", server.takeRequest().target)
        }

    @Test
    fun `change password probe network failure stays a typed network error`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                jsonResponse(
                    401,
                    """{"code":"unauthorized","message":"invalid username or password"}"""
                )
            )
            server.start()
            val failingProbe = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    if (chain.request().url.encodedPath == "/api/v1/auth/me") {
                        throw IOException("probe offline")
                    }
                    chain.proceed(chain.request())
                }
                .build()
            val client = authenticatedClient(server.url("/").toString(), failingProbe)

            val error = runCatching {
                client.changePassword("wrong", "newpass12")
            }.exceptionOrNull()

            assertTrue("unexpected error: $error", error is MarinerError.Network)
            assertFalse(error is MarinerError.Unauthorized)
            assertFalse(error is MarinerError.Server)
            assertEquals(1, server.requestCount)
        }
    }
}
