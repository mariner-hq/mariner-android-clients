package blue.mariner.mariner.core.api

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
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

class MarinerApiClientTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `login sends the request shape and parses auth plus device cookie`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                jsonResponse(
                    200,
                    """{"token":"session-token","user":$userJson,"additive":"ignored"}""",
                    "Set-Cookie" to "mariner_session=session-token; HttpOnly; Path=/",
                    "Set-Cookie" to "mariner_device=device-token; HttpOnly; Path=/"
                )
            )
            server.start()
            val client = MarinerApiClient(server.url("/").toString())

            val result = client.login("alex", "super-secret")

            val request = server.takeRequest()
            assertEquals("POST", request.method)
            assertEquals("/api/v1/auth/login", request.target)
            assertEquals(
                "application/json",
                request.headers["Content-Type"]?.substringBefore(';')
            )
            assertNull(request.headers["Authorization"])
            assertNull(request.headers["X-Mariner-Device"])
            val body = json.parseToJsonElement(checkNotNull(request.body).utf8()).jsonObject
            assertEquals("alex", body.getValue("username").jsonPrimitive.content)
            assertEquals("super-secret", body.getValue("password").jsonPrimitive.content)
            assertEquals("session-token", result.auth.token)
            assertEquals("alex", result.auth.user.username)
            assertEquals("device-token", result.deviceToken)
        }
    }

    @Test
    fun `me sends bearer and device headers and decodes the user`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, userJson))
            server.start()
            val client = client(server, credentials = sessionCredentials)

            val user = client.me()

            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/api/v1/auth/me", request.target)
            assertEquals("Bearer session-token", request.headers["Authorization"])
            assertEquals("device-token", request.headers["X-Mariner-Device"])
            assertEquals("user-1", user.id)
            assertEquals("alex", user.username)
            assertEquals("Alex", user.displayName)
            assertTrue(user.isAdmin)
            assertEquals("standard", user.profile.kind)
        }
    }

    @Test
    fun `home sends scoped credentials and decodes every rail`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, homeJson))
            server.start()
            val client = client(server, credentials = sessionCredentials)

            val home = client.home()

            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/api/v1/home", request.target)
            assertEquals("Bearer session-token", request.headers["Authorization"])
            assertEquals("device-token", request.headers["X-Mariner-Device"])
            assertEquals(1, home.libraries.size)
            assertEquals("Movies", home.libraries.single().name)
            assertEquals(1, home.featured.size)
            assertEquals("movie", home.featured.single().kind)
            assertEquals(1, home.continueWatching.size)
            assertEquals(120.5, home.continueWatching.single().positionSeconds ?: 0.0, 0.0)
            assertEquals(1, home.upNext.size)
            assertEquals("Sample Show", home.upNext.single().showTitle)
            assertEquals(1, home.favorites.size)
            assertEquals(1, home.recentlyAdded.size)
            assertEquals("Movies", home.recentlyAdded.single().library.name)
        }
    }

    @Test
    fun `logout posts once with scoped credentials`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .body("""{"status":"logged_out"}""")
                    .build()
            )
            server.start()
            val client = client(server, credentials = sessionCredentials)

            client.logout()

            val request = server.takeRequest()
            assertEquals("POST", request.method)
            assertEquals("/api/v1/auth/logout", request.target)
            assertEquals("Bearer session-token", request.headers["Authorization"])
            assertEquals("device-token", request.headers["X-Mariner-Device"])
            assertEquals(1, server.requestCount)
        }
    }

    @Test
    fun `client paths keep the configured mount and only credentialed origin`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, userJson))
            server.start()
            val client = MarinerApiClient(
                server.url("/mariner/").toString(),
                credentials = sessionCredentials
            )

            client.me()

            val request = server.takeRequest()
            assertEquals("/mariner/api/v1/auth/me", request.target)
            assertEquals("Bearer session-token", request.headers["Authorization"])
            assertEquals("device-token", request.headers["X-Mariner-Device"])
        }
    }

    @Test
    fun `cross-origin redirect strips credentials`() = runTest {
        MockWebServer().use { allowed ->
            MockWebServer().use { other ->
                allowed.start()
                other.start()
                allowed.enqueue(
                    MockResponse.Builder()
                        .code(302)
                        .addHeader("Location", other.url("/redirected").toString())
                        .build()
                )
                other.enqueue(jsonResponse(200, userJson))
                val client = client(allowed, credentials = sessionCredentials)

                val user = client.me()

                val first = allowed.takeRequest()
                assertEquals("Bearer session-token", first.headers["Authorization"])
                assertEquals("device-token", first.headers["X-Mariner-Device"])
                val second = other.takeRequest()
                assertNull(second.headers["Authorization"])
                assertNull(second.headers["X-Mariner-Device"])
                assertEquals("alex", user.username)
            }
        }
    }

    @Test
    fun `login 401 is a server credential rejection with the error body message`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                jsonResponse(
                    401,
                    """{"code":"unauthorized","message":"invalid username or password"}"""
                )
            )
            server.start()
            val client = MarinerApiClient(server.url("/").toString())

            val error = runCatching { client.login("alex", "wrong") }.exceptionOrNull()

            assertEquals(
                MarinerError.Server(401, "invalid username or password", "unauthorized"),
                error
            )
        }
    }

    @Test
    fun `session 401 responses map to Unauthorized for me home and logout`() = runTest {
        MockWebServer().use { server ->
            repeat(3) {
                server.enqueue(
                    jsonResponse(
                        401,
                        """{"code":"unauthorized","message":"authentication required"}"""
                    )
                )
            }
            server.start()
            val client = client(server, credentials = sessionCredentials)

            assertUnauthorized { client.me() }
            assertUnauthorized { client.home() }
            assertUnauthorized { client.logout() }
        }
    }

    @Test
    fun `server errors decode the error body message and tolerate missing bodies`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                jsonResponse(
                    500,
                    """{"code":"internal_error","message":"The request could not be completed."}"""
                )
            )
            server.enqueue(
                MockResponse.Builder()
                    .code(503)
                    .body("upstream unavailable")
                    .build()
            )
            server.start()
            val client = client(server, credentials = sessionCredentials)

            val withBody = runCatching { client.home() }.exceptionOrNull()
            assertEquals(
                MarinerError.Server(500, "The request could not be completed.", "internal_error"),
                withBody
            )
            val withoutJson = runCatching { client.home() }.exceptionOrNull()
            assertEquals(MarinerError.Server(503, null, null), withoutJson)
        }
    }

    @Test
    fun `invalid response JSON maps to Decoding`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .body("not-json")
                    .build()
            )
            server.start()
            val client = client(server, credentials = sessionCredentials)

            val error = runCatching { client.me() }.exceptionOrNull()

            assertTrue(error is MarinerError.Decoding)
        }
    }

    @Test
    fun `transport failure maps to Network`() = runTest {
        val server = MockWebServer()
        server.start()
        val baseUrl = server.url("/").toString()
        server.close()
        val client = MarinerApiClient(baseUrl, credentials = sessionCredentials)

        val error = runCatching { client.me() }.exceptionOrNull()

        assertTrue(error is MarinerError.Network)
    }

    @Test
    fun `login without a device cookie returns a null device token`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                jsonResponse(
                    200,
                    """{"token":"session-token","user":$userJson}""",
                    "Set-Cookie" to "mariner_session=session-token; HttpOnly; Path=/"
                )
            )
            server.start()
            val client = MarinerApiClient(server.url("/").toString())

            val result = client.login("alex", "secret")

            assertNull(result.deviceToken)
            assertEquals("session-token", result.auth.token)
        }
    }

    @Test
    fun `device cookie lookup is case insensitive and scans multiple headers`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                jsonResponse(
                    200,
                    """{"token":"session-token","user":$userJson}""",
                    "set-cookie" to "mariner_session=session-token; HttpOnly; Path=/",
                    "Set-Cookie" to "Mariner_Device=case-token; HttpOnly; Path=/"
                )
            )
            server.start()
            val client = MarinerApiClient(server.url("/").toString())

            val result = client.login("alex", "secret")

            assertEquals("case-token", result.deviceToken)
        }
    }

    @Test
    fun `mutations are never retried`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                jsonResponse(500, """{"code":"internal_error","message":"first failure"}""")
            )
            server.enqueue(
                jsonResponse(500, """{"code":"internal_error","message":"logout failure"}""")
            )
            server.start()
            val client = MarinerApiClient(server.url("/").toString())

            val loginError = runCatching { client.login("alex", "secret") }.exceptionOrNull()
            assertEquals(MarinerError.Server(500, "first failure", "internal_error"), loginError)
            assertEquals(1, server.requestCount)

            val logoutError = runCatching { client.logout() }.exceptionOrNull()
            assertEquals(
                MarinerError.Server(500, "logout failure", "internal_error"),
                logoutError
            )
            assertEquals(2, server.requestCount)
        }
    }

    @Test
    fun `auth credentials redact tokens from text and request failures`() = runTest {
        val credentials = AuthCredentials(
            sessionToken = "secret-session-token",
            deviceToken = "secret-device-token"
        )
        val rendered = credentials.toString()
        assertFalse(rendered.contains("secret-session-token"))
        assertFalse(rendered.contains("secret-device-token"))
        assertTrue(rendered.contains("<redacted>"))

        MockWebServer().use { server ->
            server.enqueue(
                jsonResponse(
                    500,
                    """{"code":"internal_error","message":"The request could not be completed."}"""
                )
            )
            server.start()
            val client = MarinerApiClient(
                server.url("/").toString(),
                credentials = AuthCredentialsProvider { credentials }
            )

            val error = checkNotNull(
                runCatching { client.home() }.exceptionOrNull()
            )
            val text = error.toString() + "\n" + error.stackTraceToString()
            assertFalse(text.contains("secret-session-token"))
            assertFalse(text.contains("secret-device-token"))
            assertEquals(
                MarinerError.Server(500, "The request could not be completed.", "internal_error"),
                error
            )
        }
    }

    @Test
    fun `cancellation is preserved instead of mapping to a network error`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .body("{}")
                    .headersDelay(5, TimeUnit.SECONDS)
                    .build()
            )
            server.start()
            val client = client(server, credentials = sessionCredentials)
            val deferred = async(Dispatchers.IO) { client.home() }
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

    private fun client(
        server: MockWebServer,
        credentials: AuthCredentialsProvider = AuthCredentialsProvider { null }
    ): MarinerApiClient = MarinerApiClient(server.url("/").toString(), credentials = credentials)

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

    private val sessionCredentials = AuthCredentialsProvider {
        AuthCredentials(sessionToken = "session-token", deviceToken = "device-token")
    }

    private val profileJson =
        """{"id":"profile-1","display_name":"Alex","kind":"standard","avatar_key":"1",""" +
            """"max_content_rating":"PG-13","theme_id":"mariner-dark","created_at":1,"updated_at":2}"""

    private val userJson =
        """{"id":"user-1","username":"alex","display_name":"Alex","is_admin":true,""" +
            """"profile":$profileJson,"created_at":1,"updated_at":2}"""

    private val mediaItemJson =
        """{"id":"item-1","library_id":"library-1","path":"/library/item.mkv","size":1,""" +
            """"mtime":1,"created_at":1,"updated_at":2,"title":"Sample Movie","year":2024,""" +
            """"overview":"A sample item.","poster_url":"/api/v1/items/item-1/images/poster",""" +
            """"backdrop_url":"/api/v1/items/item-1/images/backdrop","position_seconds":120.5,""" +
            """"duration_seconds":7200.0,"episode_number":3,"season_number":1,""" +
            """"show_title":"Sample Show","favorited":true,"art_chain_resolved":true,""" +
            """"needs_review":false,"has_overrides":false,"unknown_field":"ignored"}"""

    private val showJson =
        """{"id":"show-1","library_id":"library-1","title":"Sample Show","year":2024,""" +
            """"overview":"A sample show.","poster_url":"/api/v1/shows/show-1/images/poster",""" +
            """"backdrop_url":"/api/v1/shows/show-1/images/backdrop","needs_review":false,""" +
            """"created_at":1,"updated_at":2}"""

    private val libraryJson =
        """{"id":"library-1","name":"Movies","type":"movie","path":"/movies",""" +
            """"scan_status":"idle","item_count":12,"created_at":1,"updated_at":2}"""

    private val homeJson =
        """{"libraries":[$libraryJson],""" +
            """"featured":[{"kind":"movie","item":$mediaItemJson}],""" +
            """"continue_watching":[$mediaItemJson],""" +
            """"up_next":[$mediaItemJson],""" +
            """"favorites":[$mediaItemJson],""" +
            """"recently_added":[{"library":$libraryJson,""" +
            """"recently_added":[{"kind":"tv","show":$showJson,"episode_count":12}]}]}"""
}
