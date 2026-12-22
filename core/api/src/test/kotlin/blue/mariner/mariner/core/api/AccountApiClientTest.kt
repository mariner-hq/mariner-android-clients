package blue.mariner.mariner.core.api

import java.io.IOException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountApiClientTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `update profile sends name and nullable avatar and decodes the profile`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, fixture("UserProfile")))
            server.enqueue(jsonResponse(200, fixture("UserProfile")))
            server.enqueue(jsonResponse(200, fixture("UserProfile")))
            server.start()
            val client = client(server)

            val withAvatar = client.updateProfile("Alex", "4")
            val cleared = client.updateProfile("Alex", null)
            val fromRequest = client.updateProfile(UpdateProfileRequest(displayName = "Alex"))

            val first = server.takeRequest()
            assertEquals("PUT", first.method)
            assertEquals("/api/v1/me/profile", first.target)
            assertEquals("Bearer session-token", first.headers["Authorization"])
            val firstBody = json.parseToJsonElement(checkNotNull(first.body).utf8()).jsonObject
            assertEquals("Alex", firstBody.getValue("display_name").jsonPrimitive.content)
            assertEquals("4", firstBody.getValue("avatar_key").jsonPrimitive.content)

            val secondBody = json.parseToJsonElement(
                checkNotNull(server.takeRequest().body).utf8()
            ).jsonObject
            assertEquals("Alex", secondBody.getValue("display_name").jsonPrimitive.content)
            assertNull(secondBody["avatar_key"])

            val thirdBody = json.parseToJsonElement(
                checkNotNull(server.takeRequest().body).utf8()
            ).jsonObject
            assertEquals("Alex", thirdBody.getValue("display_name").jsonPrimitive.content)
            assertFalse(thirdBody.containsKey("avatar_key"))

            listOf(withAvatar, cleared, fromRequest).forEach { profile ->
                assertEquals("profile-1", profile.id)
                assertEquals("Alex", profile.displayName)
                assertEquals("standard", profile.kind)
                assertEquals("1", profile.avatarKey)
                assertEquals(1_704_067_200L, profile.createdAt)
                assertEquals(1_704_067_300L, profile.updatedAt)
            }
        }
    }

    @Test
    fun `change password sends both passwords and decodes the status`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, fixture("ChangePasswordResponse")))
            server.enqueue(jsonResponse(200, fixture("ChangePasswordResponse")))
            server.start()
            val client = client(server)

            val result = client.changePassword("current-secret", "new-secret")
            val fromRequest = client.changePassword(
                ChangePasswordRequest("current-secret", "new-secret")
            )

            val request = server.takeRequest()
            assertEquals("PUT", request.method)
            assertEquals("/api/v1/me/password", request.target)
            assertEquals("Bearer session-token", request.headers["Authorization"])
            val body = json.parseToJsonElement(checkNotNull(request.body).utf8()).jsonObject
            assertEquals("current-secret", body.getValue("current_password").jsonPrimitive.content)
            assertEquals("new-secret", body.getValue("new_password").jsonPrimitive.content)
            val secondBody = json.parseToJsonElement(
                checkNotNull(server.takeRequest().body).utf8()
            ).jsonObject
            assertEquals(
                "current-secret",
                secondBody.getValue("current_password").jsonPrimitive.content
            )
            assertEquals("password_changed", result.status)
            assertEquals("password_changed", fromRequest.status)
            assertFalse(result.toString().contains("current-secret"))
        }
    }

    @Test
    fun `change password distinguishes wrong current password from expired session`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                jsonResponse(
                    401,
                    """{"code":"unauthorized","message":"invalid username or password"}"""
                )
            )
            server.enqueue(jsonResponse(200, fixture("User")))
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
            server.start()
            val client = client(server)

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
            val wrongProbe = server.takeRequest()
            assertEquals("GET", wrongProbe.method)
            assertEquals("/api/v1/auth/me", wrongProbe.target)
            assertEquals("Bearer session-token", wrongProbe.headers["Authorization"])
            assertEquals("device-token", wrongProbe.headers["X-Mariner-Device"])
            assertEquals("/api/v1/me/password", server.takeRequest().target)
            assertEquals("/api/v1/auth/me", server.takeRequest().target)
            assertEquals("/api/v1/me/password", server.takeRequest().target)
            assertEquals("/api/v1/me/password", server.takeRequest().target)
        }
    }

    @Test
    fun `change password probes auth me for unexpected 401 wording with a valid session`() =
        runTest {
            MockWebServer().use { server ->
                server.enqueue(
                    jsonResponse(
                        401,
                        """{"code":"unauthorized","message":"mot de passe actuel incorrect"}"""
                    )
                )
                server.enqueue(jsonResponse(200, fixture("User")))
                server.start()
                val client = client(server)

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
            val client = client(server, failingProbe)

            val error = runCatching {
                client.changePassword("wrong", "newpass12")
            }.exceptionOrNull()

            assertTrue("unexpected error: $error", error is MarinerError.Network)
            assertFalse(error is MarinerError.Unauthorized)
            assertFalse(error is MarinerError.Server)
            assertEquals(1, server.requestCount)
        }
    }

    @Test
    fun `preferences decode registry metadata and set round trips JSON values`() = runTest {
        val roundTrip = buildJsonObject {
            put("enabled", JsonPrimitive(true))
            put("level", JsonPrimitive(33))
        }
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, fixture("PreferencesResponse")))
            server.enqueue(
                jsonResponse(
                    200,
                    """{"key":"playback.default_volume","value":33,"source":"profile",""" +
                        """"applied":true}"""
                )
            )
            server.enqueue(
                jsonResponse(
                    200,
                    """{"key":"playback.default_volume","value":{"enabled":true,""" +
                        """"level":33},"source":"profile","applied":true}"""
                )
            )
            server.enqueue(jsonResponse(200, fixture("PreferenceAppliedResponse")))
            server.start()
            val client = client(server)

            val preferences = client.preferences()
            val set = client.setPreference("playback.default_volume", JsonPrimitive(33))
            val nested = client.setPreference("playback.default_volume", roundTrip)
            val reset = client.resetPreference("playback.default_volume")

            val listRequest = server.takeRequest()
            assertEquals("GET", listRequest.method)
            assertEquals("/api/v1/me/preferences", listRequest.target)
            assertEquals(1, preferences.preferences.size)
            val preference = preferences.preferences.single()
            assertEquals("playback.default_volume", preference.key)
            assertEquals("70", preference.value.toString())
            assertEquals("default", preference.source)
            assertEquals("int", preference.kind)
            assertEquals("playback", preference.section)
            assertTrue(preference.options.isEmpty())
            assertEquals(0L, preference.min)
            assertEquals(100L, preference.max)
            assertFalse(preference.hidden)

            val setRequest = server.takeRequest()
            assertEquals("PUT", setRequest.method)
            assertEquals("/api/v1/me/preferences/playback.default_volume", setRequest.target)
            val setBody = json.parseToJsonElement(checkNotNull(setRequest.body).utf8()).jsonObject
            assertEquals(JsonPrimitive(33), setBody.getValue("value"))
            assertEquals("33", set.value.toString())
            assertEquals("profile", set.source)
            assertTrue(set.applied)

            val nestedRequest = server.takeRequest()
            assertEquals("PUT", nestedRequest.method)
            val nestedBody = json.parseToJsonElement(
                checkNotNull(nestedRequest.body).utf8()
            ).jsonObject
            assertEquals(roundTrip, nestedBody.getValue("value"))
            assertEquals(roundTrip, nested.value)

            val resetRequest = server.takeRequest()
            assertEquals("DELETE", resetRequest.method)
            assertEquals("/api/v1/me/preferences/playback.default_volume", resetRequest.target)
            assertEquals("70", reset.value.toString())
            assertEquals("profile", reset.source)
            assertTrue(reset.applied)
        }
    }

    @Test
    fun `preference keys escape path segments and map unknown keys to 422`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, fixture("PreferenceAppliedResponse")))
            server.enqueue(jsonResponse(200, fixture("PreferenceAppliedResponse")))
            server.enqueue(
                jsonResponse(
                    422,
                    """{"code":"unprocessable_entity","message":"unknown preference: nope.key"}"""
                )
            )
            server.enqueue(
                jsonResponse(
                    422,
                    """{"code":"unprocessable_entity","message":"invalid preference value"}"""
                )
            )
            server.start()
            val client = client(server)

            client.setPreference("playback/default volume", JsonPrimitive(true))
            client.resetPreference("onboarding.tour_completed")
            val unknown = runCatching { client.resetPreference("nope.key") }.exceptionOrNull()
            val invalidValue = runCatching {
                client.setPreference("playback.default_volume", JsonPrimitive(101))
            }.exceptionOrNull()

            val escaped = server.takeRequest()
            assertEquals("PUT", escaped.method)
            assertEquals(
                "/api/v1/me/preferences/playback%2Fdefault%20volume",
                escaped.target
            )
            val reset = server.takeRequest()
            assertEquals("DELETE", reset.method)
            assertEquals("/api/v1/me/preferences/onboarding.tour_completed", reset.target)
            val unknownRequest = server.takeRequest()
            assertEquals("DELETE", unknownRequest.method)
            assertEquals("/api/v1/me/preferences/nope.key", unknownRequest.target)
            assertEquals(
                MarinerError.Server(
                    422,
                    "unknown preference: nope.key",
                    "unprocessable_entity"
                ),
                unknown
            )
            val invalidRequest = server.takeRequest()
            assertEquals("PUT", invalidRequest.method)
            assertEquals(
                "/api/v1/me/preferences/playback.default_volume",
                invalidRequest.target
            )
            val invalidBody = json.parseToJsonElement(
                checkNotNull(invalidRequest.body).utf8()
            ).jsonObject
            assertEquals(JsonPrimitive(101), invalidBody.getValue("value"))
            assertEquals(
                MarinerError.Server(
                    422,
                    "invalid preference value",
                    "unprocessable_entity"
                ),
                invalidValue
            )
        }
    }

    @Test
    fun `own devices decode null owner fields and mutations use 204 paths`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, "[${fixture("DeviceResponse")}]"))
            repeat(5) { server.enqueue(MockResponse.Builder().code(204).build()) }
            server.start()
            val client = client(server)

            val devices = client.ownDevices()
            client.renameOwnDevice("device/1?raw", "Living Room TV")
            client.renameOwnDevice("device-2", null)
            client.mergeOwnDevice("device-3", "device/4")
            client.revokeOwnDevice("device-5")

            val devicesRequest = server.takeRequest()
            assertEquals("GET", devicesRequest.method)
            assertEquals("/api/v1/me/devices", devicesRequest.target)
            val device = devices.single()
            assertEquals("device-1", device.id)
            assertEquals("user-1", device.userId)
            assertEquals("web", device.kind)
            assertEquals("Living Room TV", device.name)
            assertEquals("Chrome on macOS", device.label)
            assertEquals("macOS", device.platform)
            assertEquals("Chrome", device.browser)
            assertEquals(1_704_067_200L, device.firstSeenAt)
            assertEquals(1_704_067_500L, device.lastSeenAt)
            assertEquals(2L, device.sessionCount)
            assertEquals(1L, device.activeSessionCount)
            assertNull(device.username)
            assertNull(device.displayName)
            assertNull(device.model)

            val rename = server.takeRequest()
            assertEquals("PATCH", rename.method)
            assertEquals("/api/v1/me/devices/device%2F1%3Fraw", rename.target)
            val renameBody = json.parseToJsonElement(checkNotNull(rename.body).utf8()).jsonObject
            assertEquals("Living Room TV", renameBody.getValue("name").jsonPrimitive.content)

            val clear = server.takeRequest()
            assertEquals("PATCH", clear.method)
            assertEquals("/api/v1/me/devices/device-2", clear.target)
            val clearBody = json.parseToJsonElement(checkNotNull(clear.body).utf8()).jsonObject
            assertFalse(clearBody.containsKey("name"))

            val merge = server.takeRequest()
            assertEquals("POST", merge.method)
            assertEquals("/api/v1/me/devices/device-3/merge", merge.target)
            val mergeBody = json.parseToJsonElement(checkNotNull(merge.body).utf8()).jsonObject
            assertEquals("device/4", mergeBody.getValue("target_id").jsonPrimitive.content)

            val revoke = server.takeRequest()
            assertEquals("POST", revoke.method)
            assertEquals("/api/v1/me/devices/device-5/revoke", revoke.target)
            assertEquals(0, revoke.body?.size ?: 0)
        }
    }

    @Test
    fun `own sessions decode opaque ids and revoke escapes the session id`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, "[${fixture("SessionResponse")}]"))
            server.enqueue(MockResponse.Builder().code(204).build())
            server.start()
            val client = client(server)

            val sessions = client.ownSessions()
            client.revokeOwnSession("session/1?raw")

            val listRequest = server.takeRequest()
            assertEquals("GET", listRequest.method)
            assertEquals("/api/v1/me/sessions", listRequest.target)
            val session = sessions.single()
            assertEquals("session-1", session.id)
            assertEquals("user-1", session.userId)
            assertEquals("alex", session.username)
            assertEquals("device-1", session.deviceId)
            assertEquals("Living Room TV", session.deviceName)
            assertEquals("Chrome on macOS", session.deviceLabel)
            assertEquals(1_704_067_200L, session.createdAt)
            assertEquals(1_704_067_500L, session.lastSeenAt)
            assertEquals(1_704_326_400L, session.expiresAt)
            assertTrue(session.isCurrent)

            val revoke = server.takeRequest()
            assertEquals("DELETE", revoke.method)
            assertEquals("/api/v1/me/sessions/session%2F1%3Fraw", revoke.target)
            assertEquals(0, revoke.body?.size ?: 0)
        }
    }

    @Test
    fun `own stats decode totals and monthly series`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, fixture("UserStatsResponse")))
            server.start()
            val client = client(server)

            val stats = client.ownStats()

            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/api/v1/me/stats", request.target)
            assertEquals(7200L, stats.totalWatchedSeconds)
            assertEquals(3L, stats.totalCompletedItems)
            assertEquals(4L, stats.totalPlays)
            assertEquals(1, stats.monthly.size)
            assertEquals("2026-12", stats.monthly.single().month)
            assertEquals(7200L, stats.monthly.single().watchedSeconds)
        }
    }

    @Test
    fun `device session and preference errors map typed 404 and 422 responses`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                jsonResponse(404, """{"code":"not_found","message":"device not found: d1"}""")
            )
            server.enqueue(
                jsonResponse(404, """{"code":"not_found","message":"device not found: d2"}""")
            )
            server.enqueue(
                jsonResponse(404, """{"code":"not_found","message":"device not found: d3"}""")
            )
            server.enqueue(
                jsonResponse(404, """{"code":"not_found","message":"session not found: s1"}""")
            )
            server.enqueue(
                jsonResponse(
                    422,
                    """{"code":"unprocessable_entity","message":"invalid avatar key"}"""
                )
            )
            server.start()
            val client = client(server)

            val rename = runCatching { client.renameOwnDevice("d1", "Name") }.exceptionOrNull()
            val merge = runCatching { client.mergeOwnDevice("d2", "d3") }.exceptionOrNull()
            val revoke = runCatching { client.revokeOwnDevice("d3") }.exceptionOrNull()
            val session = runCatching { client.revokeOwnSession("s1") }.exceptionOrNull()
            val profile = runCatching { client.updateProfile("Alex", "../etc") }.exceptionOrNull()

            assertEquals(
                MarinerError.Server(404, "device not found: d1", "not_found"),
                rename
            )
            assertEquals(
                MarinerError.Server(404, "device not found: d2", "not_found"),
                merge
            )
            assertEquals(
                MarinerError.Server(404, "device not found: d3", "not_found"),
                revoke
            )
            assertEquals(
                MarinerError.Server(404, "session not found: s1", "not_found"),
                session
            )
            assertEquals(
                MarinerError.Server(422, "invalid avatar key", "unprocessable_entity"),
                profile
            )
        }
    }

    @Test
    fun `all account endpoints map session 401 responses to Unauthorized`() = runTest {
        MockWebServer().use { server ->
            repeat(14) {
                server.enqueue(
                    jsonResponse(
                        401,
                        """{"code":"unauthorized","message":"authentication required"}"""
                    )
                )
            }
            server.start()
            val client = client(server)

            assertUnauthorized { client.updateProfile("Alex", "1") }
            assertUnauthorized { client.changePassword("current", "newpass12") }
            assertUnauthorized { client.preferences() }
            assertUnauthorized { client.setPreference("playback.default_volume", JsonPrimitive(1)) }
            assertUnauthorized { client.resetPreference("playback.default_volume") }
            assertUnauthorized { client.ownDevices() }
            assertUnauthorized { client.renameOwnDevice("device-1", "Name") }
            assertUnauthorized { client.mergeOwnDevice("device-1", "device-2") }
            assertUnauthorized { client.revokeOwnDevice("device-1") }
            assertUnauthorized { client.ownSessions() }
            assertUnauthorized { client.revokeOwnSession("session-1") }
            assertUnauthorized { client.ownStats() }
            assertUnauthorized { client.updateProfile(UpdateProfileRequest("Alex")) }
            assertEquals(14, server.requestCount)
        }
    }

    @Test
    fun `account calls reject unsafe path parameters before sending requests`() = runTest {
        MockWebServer().use { server ->
            server.start()
            val client = client(server)

            listOf("", ".", "..", "../secret", "a\\b", "a%2Fb", "a\u0000b").forEach { unsafe ->
                assertRejected { client.setPreference(unsafe, JsonPrimitive(1)) }
                assertRejected { client.resetPreference(unsafe) }
                assertRejected { client.renameOwnDevice(unsafe, "Name") }
                assertRejected { client.mergeOwnDevice(unsafe, "device-2") }
                assertRejected { client.revokeOwnDevice(unsafe) }
                assertRejected { client.revokeOwnSession(unsafe) }
            }
            assertEquals(0, server.requestCount)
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

    private fun client(
        server: MockWebServer,
        okHttpClient: OkHttpClient = OkHttpClient()
    ): MarinerApiClient = MarinerApiClient(
        server.url("/").toString(),
        credentials = AuthCredentialsProvider {
            AuthCredentials(sessionToken = "session-token", deviceToken = "device-token")
        },
        okHttpClient = okHttpClient,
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
