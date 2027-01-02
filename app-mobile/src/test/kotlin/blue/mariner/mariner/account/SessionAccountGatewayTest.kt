package blue.mariner.mariner.account

import blue.mariner.mariner.core.api.AuthCredentials
import blue.mariner.mariner.core.api.AuthCredentialsProvider
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.InMemoryServerAddressPreferences
import blue.mariner.mariner.core.session.InMemorySessionPersistence
import blue.mariner.mariner.core.session.SessionStore
import blue.mariner.mariner.session.SessionStoreGateway
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionAccountGatewayTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `confirmed actions reject a previous login before sending`() = runTest {
        MockWebServer().use { server ->
            server.start()
            val sessions = GenerationSession(AccountFakeSessionGateway(client = client(server)))
            val gateway = SessionAccountGateway(sessions)
            val old = checkNotNull(sessions.currentSignOutFence())
            sessions.relogin()
            val decision = runCatching { gateway.decideDevice(old, "ABCD-1234", true) }
            val logout = runCatching { gateway.logoutEverywhere(old) }
            assertTrue(decision.exceptionOrNull() is MarinerError.Unauthorized)
            assertTrue(logout.exceptionOrNull() is MarinerError.Unauthorized)
            assertEquals(0, server.requestCount)
            val active = checkNotNull(sessions.currentSignOutFence())
            repeat(2) { server.enqueue(MockResponse.Builder().code(204).build()) }
            gateway.decideDevice(active, "ABCD-1234", false)
            gateway.logoutEverywhere(active)
            assertEquals("/api/v1/auth/device/approve", server.takeRequest().target)
            assertEquals(active.userId, server.takeRequest().headers["X-Mariner-Expected-User"])
        }
    }

    @Test
    fun `account calls use verified endpoints and map decoded responses`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, profileJson("Updated")))
            server.enqueue(jsonResponse(200, userJson("Me Name")))
            server.enqueue(jsonResponse(200, """{"status":"password_changed"}"""))
            server.enqueue(
                jsonResponse(
                    200,
                    """{"preferences":[{"key":"onboarding.tour_completed","value":false,""" +
                        """"source":"default","kind":"bool","section":"onboarding",""" +
                        """"options":[],"hidden":true}]}"""
                )
            )
            server.enqueue(
                jsonResponse(
                    200,
                    """{"key":"onboarding.tour_completed","value":true,"source":"profile","applied":true}"""
                )
            )
            server.enqueue(
                jsonResponse(
                    200,
                    """{"key":"onboarding.tour_completed","value":false,"source":"default","applied":true}"""
                )
            )
            server.enqueue(
                jsonResponse(
                    200,
                    """[{"id":"device-1","user_id":"user-1","kind":"web","name":"Living Room",""" +
                        """"label":"Chrome on macOS","platform":"macOS","browser":"Chrome",""" +
                        """"first_seen_at":1704067200,"last_seen_at":1704067500,""" +
                        """"session_count":2,"active_session_count":1}]"""
                )
            )
            repeat(3) { server.enqueue(MockResponse.Builder().code(204).build()) }
            server.enqueue(
                jsonResponse(
                    200,
                    """[{"id":"session-1","user_id":"user-1","username":"alex",""" +
                        """"last_seen_at":1704067300,"created_at":1704067200,""" +
                        """"expires_at":1704153600,"is_current":true,"display_name":"Alex",""" +
                        """"device_id":"device-1","device_label":"Chrome on macOS"}]"""
                )
            )
            server.enqueue(MockResponse.Builder().code(204).build())
            server.enqueue(
                jsonResponse(
                    200,
                    """{"total_watched_seconds":5400,"total_completed_items":3,""" +
                        """"total_plays":4,"monthly":[{"month":"2026-12","watched_seconds":600}]}"""
                )
            )
            server.start()
            val sessionGateway = AccountFakeSessionGateway(
                accountSession(profileId = "profile-1"),
                client = client(server)
            )
            val gateway = SessionAccountGateway(sessionGateway)

            val updated = gateway.updateProfile("Updated", "12-1")
            assertEquals("Updated", updated.displayName)
            val me = gateway.me()
            assertEquals("Me Name", me.profile.displayName)
            assertEquals("password_changed", gateway.changePassword("current", "newpass12").status)
            val preferences = gateway.preferences()
            assertEquals(1, preferences.preferences.size)
            assertTrue(
                gateway.setPreference("onboarding.tour_completed", JsonPrimitive(true)).applied
            )
            assertEquals(
                "default",
                gateway.resetPreference("onboarding.tour_completed").source
            )
            val devices = gateway.ownDevices()
            assertEquals("Living Room", devices.single().name)
            gateway.renameOwnDevice("device-1", null)
            gateway.mergeOwnDevice("device-1", "device-2")
            gateway.revokeOwnDevice("device-1")
            val sessions = gateway.ownSessions()
            assertTrue(sessions.single().isCurrent)
            gateway.revokeOwnSession("session-1")
            val stats = gateway.ownStats()
            assertEquals(5400L, stats.totalWatchedSeconds)
            assertEquals(600L, stats.monthly.single().watchedSeconds)

            val profileRequest = server.takeRequest()
            assertEquals("PUT", profileRequest.method)
            assertEquals("/api/v1/me/profile", profileRequest.target)
            assertEquals("Bearer session-token", profileRequest.headers["Authorization"])
            assertEquals("device-token", profileRequest.headers["X-Mariner-Device"])
            val profileBody = json.parseToJsonElement(
                checkNotNull(profileRequest.body).utf8()
            ).jsonObject
            assertEquals("Updated", profileBody.getValue("display_name").jsonPrimitive.content)
            assertEquals("12-1", profileBody.getValue("avatar_key").jsonPrimitive.content)

            assertEquals("/api/v1/auth/me", server.takeRequest().target)
            val passwordRequest = server.takeRequest()
            assertEquals("PUT", passwordRequest.method)
            assertEquals("/api/v1/me/password", passwordRequest.target)
            assertFalse(passwordRequest.toString().contains("newpass12"))
            val passwordBody = json.parseToJsonElement(
                checkNotNull(passwordRequest.body).utf8()
            ).jsonObject
            assertEquals("current", passwordBody.getValue("current_password").jsonPrimitive.content)
            assertEquals("newpass12", passwordBody.getValue("new_password").jsonPrimitive.content)

            assertEquals("/api/v1/me/preferences", server.takeRequest().target)
            val setRequest = server.takeRequest()
            assertEquals("PUT", setRequest.method)
            assertEquals("/api/v1/me/preferences/onboarding.tour_completed", setRequest.target)
            assertEquals(
                true,
                json.parseToJsonElement(checkNotNull(setRequest.body).utf8())
                    .jsonObject.getValue("value").jsonPrimitive.content.toBoolean()
            )
            val resetRequest = server.takeRequest()
            assertEquals("DELETE", resetRequest.method)
            assertEquals("/api/v1/me/preferences/onboarding.tour_completed", resetRequest.target)

            assertEquals("/api/v1/me/devices", server.takeRequest().target)
            val renameRequest = server.takeRequest()
            assertEquals("PATCH", renameRequest.method)
            assertEquals("/api/v1/me/devices/device-1", renameRequest.target)
            assertFalse(
                json.parseToJsonElement(checkNotNull(renameRequest.body).utf8())
                    .jsonObject.containsKey("name")
            )
            val mergeRequest = server.takeRequest()
            assertEquals("POST", mergeRequest.method)
            assertEquals("/api/v1/me/devices/device-1/merge", mergeRequest.target)
            assertEquals(
                "device-2",
                json.parseToJsonElement(checkNotNull(mergeRequest.body).utf8())
                    .jsonObject.getValue("target_id").jsonPrimitive.content
            )
            val revokeDevice = server.takeRequest()
            assertEquals("POST", revokeDevice.method)
            assertEquals("/api/v1/me/devices/device-1/revoke", revokeDevice.target)
            assertEquals("/api/v1/me/sessions", server.takeRequest().target)
            val revokeSession = server.takeRequest()
            assertEquals("DELETE", revokeSession.method)
            assertEquals("/api/v1/me/sessions/session-1", revokeSession.target)
            assertEquals("/api/v1/me/stats", server.takeRequest().target)

            assertEquals(2, sessionGateway.applyProfileCalls.size)
            assertEquals("profile-1", sessionGateway.applyProfileCalls.first().second)
            assertEquals("Me Name", sessionGateway.session.value?.displayName)
            assertEquals("profile-1", sessionGateway.session.value?.profileId)
        }
    }

    @Test
    fun `profile edit through the session store updates home data and survives restart`() =
        runTest {
            MockWebServer().use { server ->
                server.enqueue(
                    jsonResponse(
                        200,
                        """{"token":"session-token","user":""" +
                            """{"id":"user-1","username":"alex","display_name":"Alex",""" +
                            """"is_admin":false,"profile":{"id":"profile-1",""" +
                            """"display_name":"Alex","kind":"standard","avatar_key":"12-1"}}}"""
                    )
                )
                server.enqueue(jsonResponse(200, profileJson("Renamed")))
                server.start()
                val persistence = InMemorySessionPersistence()
                val store = SessionStore(persistence, InMemoryServerAddressPreferences())
                val gateway = SessionAccountGateway(SessionStoreGateway(store))
                val address = server.url("/").toString().trimEnd('/')

                store.signIn(address, "alex", "secret")
                assertEquals("Alex", store.session.value?.displayName)

                val updated = gateway.updateProfile("Renamed", "12-1")

                assertEquals("Renamed", updated.displayName)
                assertEquals("Renamed", store.session.value?.displayName)
                assertEquals("Renamed", persistence.read()?.displayName)
                assertEquals("profile-1", persistence.read()?.profileId)
                assertEquals("12-1", persistence.read()?.avatarKey)

                server.enqueue(
                    jsonResponse(500, """{"code":"internal_error","message":"server busy"}""")
                )
                val restarted = SessionStore(persistence, InMemoryServerAddressPreferences())
                restarted.restore()
                assertEquals("Renamed", restarted.session.value?.displayName)
                assertEquals(persistence.read(), restarted.session.value)
            }
        }

    @Test
    fun `wrong current password 401 stays a form error while expired session maps unauthorized`() =
        runTest {
            MockWebServer().use { server ->
                server.enqueue(
                    jsonResponse(
                        401,
                        """{"code":"unauthorized","message":"invalid username or password"}"""
                    )
                )
                server.enqueue(jsonResponse(200, userJson("Alex")))
                server.enqueue(
                    jsonResponse(
                        401,
                        """{"code":"unauthorized","message":"authentication required"}"""
                    )
                )
                server.enqueue(
                    jsonResponse(
                        401,
                        """{"code":"unauthorized","message":"authentication required"}"""
                    )
                )
                server.start()
                val sessionGateway = AccountFakeSessionGateway(client = client(server))
                val gateway = SessionAccountGateway(sessionGateway)

                val wrong = runCatching {
                    gateway.changePassword("wrong", "newpass12")
                }.exceptionOrNull()
                assertTrue(wrong is MarinerError.Server)
                assertEquals(401, (wrong as MarinerError.Server).statusCode)
                assertEquals("unauthorized", wrong.code)
                assertEquals("invalid username or password", wrong.message)
                assertNotNull(sessionGateway.session.value)
                assertEquals(0, sessionGateway.unauthorizedCalls)

                val expired = runCatching {
                    gateway.changePassword("current", "newpass12")
                }.exceptionOrNull()
                assertTrue(expired is MarinerError.Unauthorized)
                assertNotNull(sessionGateway.session.value)
                assertEquals(0, sessionGateway.unauthorizedCalls)
                assertEquals("/api/v1/me/password", server.takeRequest().target)
                assertEquals("/api/v1/auth/me", server.takeRequest().target)
                assertEquals("/api/v1/me/password", server.takeRequest().target)
                assertEquals("/api/v1/auth/me", server.takeRequest().target)
            }
        }

    @Test
    fun `unexpected 401 wording with valid session stays a password form error`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                jsonResponse(
                    401,
                    """{"code":"unauthorized","message":"mot de passe incorrect"}"""
                )
            )
            server.enqueue(jsonResponse(200, userJson("Alex")))
            server.start()
            val sessionGateway = AccountFakeSessionGateway(client = client(server))
            val gateway = SessionAccountGateway(sessionGateway)

            val error = runCatching {
                gateway.changePassword("wrong", "newpass12")
            }.exceptionOrNull()

            assertTrue(error is MarinerError.Server)
            assertEquals(401, (error as MarinerError.Server).statusCode)
            assertEquals("mot de passe incorrect", error.message)
            assertNotNull(sessionGateway.session.value)
            assertEquals(0, sessionGateway.unauthorizedCalls)
        }
    }

    @Test
    fun `password probe network failure stays typed without sign out`() = runTest {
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
            val sessionGateway = AccountFakeSessionGateway(client = client(server, failingProbe))
            val gateway = SessionAccountGateway(sessionGateway)

            val error = runCatching {
                gateway.changePassword("wrong", "newpass12")
            }.exceptionOrNull()

            assertTrue("unexpected error: $error", error is MarinerError.Network)
            assertFalse(error is MarinerError.Unauthorized)
            assertNotNull(sessionGateway.session.value)
            assertEquals(0, sessionGateway.unauthorizedCalls)
        }
    }

    @Test
    fun `profile display name precedence survives edit restore and login`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                jsonResponse(
                    200,
                    """{"token":"session-token","user":""" +
                        userJson("Account Name", "Profile Name") + "}"
                )
            )
            server.enqueue(jsonResponse(200, profileJson("Renamed")))
            server.enqueue(jsonResponse(200, userJson("Account Name", "Renamed")))
            server.enqueue(
                jsonResponse(
                    200,
                    """{"token":"session-token","user":""" +
                        userJson("Account Name", "Renamed") + "}"
                )
            )
            server.start()
            val persistence = InMemorySessionPersistence()
            val store = SessionStore(persistence, InMemoryServerAddressPreferences())
            val gateway = SessionAccountGateway(SessionStoreGateway(store))
            val address = server.url("/").toString().trimEnd('/')

            store.signIn(address, "alex", "secret")
            assertEquals("Profile Name", store.session.value?.displayName)
            assertFalse(store.session.value?.displayName == "Account Name")

            val updated = gateway.updateProfile("Renamed", "12-1")
            assertEquals("Renamed", updated.displayName)
            assertEquals("Renamed", store.session.value?.displayName)
            assertEquals("Renamed", persistence.read()?.displayName)

            val restarted = SessionStore(persistence, InMemoryServerAddressPreferences())
            restarted.restore()
            assertEquals("Renamed", restarted.session.value?.displayName)
            assertEquals("Renamed", restarted.session.value?.effectiveDisplayName)
            assertEquals("Renamed", persistence.read()?.displayName)

            val loggedInAgain = SessionStore(
                InMemorySessionPersistence(),
                InMemoryServerAddressPreferences()
            )
            loggedInAgain.signIn(address, "alex", "secret")
            assertEquals("Renamed", loggedInAgain.session.value?.displayName)
        }
    }

    @Test
    fun `me applies profile display name over a different account display name`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, userJson("Account Name", "Profile Name")))
            server.start()
            val flowGateway = AccountFakeSessionGateway(
                accountSession(displayName = "Old", profileId = "profile-1"),
                client = client(server)
            )
            val gateway = SessionAccountGateway(flowGateway)

            val user = gateway.me()

            assertEquals("Profile Name", user.profile.displayName)
            assertEquals("Profile Name", flowGateway.session.value?.displayName)
            assertEquals("profile-1", flowGateway.applyProfileCalls.single().second)
        }
    }

    @Test
    fun `maps session 401 server statuses and decoding failures to typed errors`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                jsonResponse(401, """{"code":"unauthorized","message":"authentication required"}""")
            )
            server.enqueue(
                jsonResponse(422, """{"code":"unprocessable_entity","message":"bad value"}""")
            )
            server.enqueue(
                jsonResponse(404, """{"code":"not_found","message":"session not found"}""")
            )
            server.enqueue(jsonResponse(200, "not-json"))
            server.start()
            val gateway = SessionAccountGateway(
                AccountFakeSessionGateway(client = client(server))
            )

            assertTrue(
                runCatching {
                    gateway.ownStats()
                }.exceptionOrNull() is MarinerError.Unauthorized
            )
            val invalid = runCatching { gateway.ownDevices() }.exceptionOrNull()
            assertTrue(invalid is MarinerError.Server)
            assertEquals(422, (invalid as MarinerError.Server).statusCode)
            val missing = runCatching { gateway.ownSessions() }.exceptionOrNull()
            assertTrue(missing is MarinerError.Server)
            assertEquals(404, (missing as MarinerError.Server).statusCode)
            assertTrue(
                runCatching {
                    gateway.preferences()
                }.exceptionOrNull() is MarinerError.Decoding
            )
        }
    }

    @Test
    fun `late profile response after account switch is fenced and never applied`() = runTest {
        MockWebServer().use { server ->
            val arrived = CountDownLatch(1)
            val release = CountDownLatch(1)
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    arrived.countDown()
                    if (!release.await(5, TimeUnit.SECONDS)) {
                        return MockResponse.Builder().code(500).build()
                    }
                    return jsonResponse(200, profileJson("Stale"))
                }
            }
            server.start()
            val sessionGateway = AccountFakeSessionGateway(
                accountSession(userId = "user-1", profileId = "profile-1"),
                client = client(server)
            )
            val gateway = SessionAccountGateway(sessionGateway)
            val pending = async(Dispatchers.IO) {
                runCatching { gateway.updateProfile("Stale", "1") }
            }
            assertTrue(arrived.await(5, TimeUnit.SECONDS))
            sessionGateway.sessionState.value = accountSession(
                userId = "user-2",
                username = "other",
                displayName = "Other",
                profileId = "profile-2"
            )
            release.countDown()

            val error = pending.await().exceptionOrNull()
            assertTrue(error is MarinerError.Unauthorized)
            assertTrue(sessionGateway.applyProfileCalls.isEmpty())
            assertEquals("other", sessionGateway.session.value?.username)
            assertEquals("profile-2", sessionGateway.session.value?.profileId)
        }
    }

    @Test
    fun `profile apply rejection and missing client map to unauthorized`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, profileJson("Updated")))
            server.start()
            val rejected = AccountFakeSessionGateway(client = client(server)).apply {
                applyProfileResult = false
            }
            val gateway = SessionAccountGateway(rejected)

            val error = runCatching { gateway.updateProfile("Updated", "1") }.exceptionOrNull()
            assertTrue(error is MarinerError.Unauthorized)
            assertEquals(1, rejected.applyProfileCalls.size)

            val noSession = SessionAccountGateway(AccountFakeSessionGateway(initialSession = null))
            assertTrue(
                runCatching {
                    noSession.ownStats()
                }.exceptionOrNull() is MarinerError.Unauthorized
            )
            assertTrue(
                runCatching { noSession.changePassword("a", "b") }.exceptionOrNull()
                    is MarinerError.Unauthorized
            )
            val noClient = SessionAccountGateway(AccountFakeSessionGateway(client = null))
            assertTrue(
                runCatching { noClient.ownSessions() }.exceptionOrNull()
                    is MarinerError.Unauthorized
            )
        }
    }

    private fun client(
        server: MockWebServer,
        okHttpClient: OkHttpClient = OkHttpClient()
    ): MarinerApiClient = MarinerApiClient(
        baseUrl = server.url("/").toString().trimEnd('/'),
        credentials = AuthCredentialsProvider {
            AuthCredentials("session-token", "device-token")
        },
        okHttpClient = okHttpClient
    )

    private fun profileJson(displayName: String): String =
        """{"id":"profile-1","display_name":"$displayName","kind":"standard",""" +
            """"avatar_key":"12-1","max_content_rating":null,"theme_id":null,""" +
            """"created_at":1704067200,"updated_at":1704067300}"""

    private fun userJson(displayName: String, profileDisplayName: String = displayName): String =
        """{"id":"user-1","username":"alex","display_name":"$displayName",""" +
            """"is_admin":false,"profile":{"id":"profile-1",""" +
            """"display_name":"$profileDisplayName","kind":"standard",""" +
            """"avatar_key":"12-1","max_content_rating":null,"theme_id":null,""" +
            """"created_at":1704067200,"updated_at":1704067300}}"""

    private fun jsonResponse(code: Int, body: String): MockResponse = MockResponse.Builder()
        .code(code)
        .addHeader("Content-Type", "application/json")
        .body(body)
        .build()
}
