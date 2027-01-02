package blue.mariner.mariner.core.api

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountApiClientTest {
    @Test
    fun `activity uses scoped pagination and ignores private event data`() = apiTest {
        server.enqueue(jsonResponse(200, fixture("ActivityFeedResponse")))
        val result = client.activityFeed(1)
        val request = server.expectRequest("GET", "/api/v1/activity-feed?page=1&per_page=20")
        request.assertAuthenticated()
        assertEquals("stream.started", result.items.single().eventName)
        assertFalse(result.toString().contains("stream.started"))
    }

    @Test
    fun `update profile sends name and nullable avatar and decodes the profile`() = apiTest {
        server.enqueue(jsonResponse(200, fixture("UserProfile")))
        server.enqueue(jsonResponse(200, fixture("UserProfile")))
        server.enqueue(jsonResponse(200, fixture("UserProfile")))

        val withAvatar = client.updateProfile("Alex", "4")
        val cleared = client.updateProfile("Alex", null)
        val fromRequest = client.updateProfile(UpdateProfileRequest(displayName = "Alex"))

        val first = server.expectRequest("PUT", "/api/v1/me/profile")
        assertEquals("Bearer session-token", first.headers["Authorization"])
        val firstBody = first.jsonBody()
        assertEquals("Alex", firstBody.getValue("display_name").jsonPrimitive.content)
        assertEquals("4", firstBody.getValue("avatar_key").jsonPrimitive.content)

        val secondBody = server.takeRequest().jsonBody()
        assertEquals("Alex", secondBody.getValue("display_name").jsonPrimitive.content)
        assertNull(secondBody["avatar_key"])

        val thirdBody = server.takeRequest().jsonBody()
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

    @Test
    fun `preferences decode registry metadata and set round trips JSON values`() = apiTest {
        val roundTrip = buildJsonObject {
            put("enabled", JsonPrimitive(true))
            put("level", JsonPrimitive(33))
        }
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

        val preferences = client.preferences()
        val set = client.setPreference("playback.default_volume", JsonPrimitive(33))
        val nested = client.setPreference("playback.default_volume", roundTrip)
        val reset = client.resetPreference("playback.default_volume")

        server.expectRequest("GET", "/api/v1/me/preferences")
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

        val setRequest = server.expectRequest(
            "PUT",
            "/api/v1/me/preferences/playback.default_volume"
        )
        val setBody = setRequest.jsonBody()
        assertEquals(JsonPrimitive(33), setBody.getValue("value"))
        assertEquals("33", set.value.toString())
        assertEquals("profile", set.source)
        assertTrue(set.applied)

        val nestedRequest = server.takeRequest()
        assertEquals("PUT", nestedRequest.method)
        val nestedBody = nestedRequest.jsonBody()
        assertEquals(roundTrip, nestedBody.getValue("value"))
        assertEquals(roundTrip, nested.value)

        server.expectRequest("DELETE", "/api/v1/me/preferences/playback.default_volume")
        assertEquals("70", reset.value.toString())
        assertEquals("profile", reset.source)
        assertTrue(reset.applied)
    }

    @Test
    fun `preference keys escape path segments and map unknown keys to 422`() = apiTest {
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
        server.expectRequest("DELETE", "/api/v1/me/preferences/onboarding.tour_completed")
        server.expectRequest("DELETE", "/api/v1/me/preferences/nope.key")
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
        val invalidBody = invalidRequest.jsonBody()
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

    @Test
    fun `own devices decode null owner fields and mutations use 204 paths`() = apiTest {
        server.enqueue(jsonResponse(200, "[${fixture("DeviceResponse")}]"))
        repeat(5) { server.enqueue(MockResponse.Builder().code(204).build()) }

        val devices = client.ownDevices()
        client.renameOwnDevice("device/1?raw", "Living Room TV")
        client.renameOwnDevice("device-2", null)
        client.mergeOwnDevice("device-3", "device/4")
        client.revokeOwnDevice("device-5")

        server.expectRequest("GET", "/api/v1/me/devices")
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

        val rename = server.expectRequest("PATCH", "/api/v1/me/devices/device%2F1%3Fraw")
        val renameBody = rename.jsonBody()
        assertEquals("Living Room TV", renameBody.getValue("name").jsonPrimitive.content)

        val clear = server.expectRequest("PATCH", "/api/v1/me/devices/device-2")
        val clearBody = clear.jsonBody()
        assertFalse(clearBody.containsKey("name"))

        val merge = server.expectRequest("POST", "/api/v1/me/devices/device-3/merge")
        val mergeBody = merge.jsonBody()
        assertEquals("device/4", mergeBody.getValue("target_id").jsonPrimitive.content)

        val revoke = server.expectRequest("POST", "/api/v1/me/devices/device-5/revoke")
        assertEquals(0, revoke.body?.size ?: 0)
    }

    @Test
    fun `own sessions decode opaque ids and revoke escapes the session id`() = apiTest {
        server.enqueue(jsonResponse(200, "[${fixture("SessionResponse")}]"))
        server.enqueue(MockResponse.Builder().code(204).build())

        val sessions = client.ownSessions()
        client.revokeOwnSession("session/1?raw")

        server.expectRequest("GET", "/api/v1/me/sessions")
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

        val revoke = server.expectRequest("DELETE", "/api/v1/me/sessions/session%2F1%3Fraw")
        assertEquals(0, revoke.body?.size ?: 0)
    }

    @Test
    fun `own stats decode totals and monthly series`() = apiTest {
        server.enqueue(jsonResponse(200, fixture("UserStatsResponse")))

        val stats = client.ownStats()

        server.expectRequest("GET", "/api/v1/me/stats")
        assertEquals(7200L, stats.totalWatchedSeconds)
        assertEquals(3L, stats.totalCompletedItems)
        assertEquals(4L, stats.totalPlays)
        assertEquals(1, stats.monthly.size)
        assertEquals("2026-12", stats.monthly.single().month)
        assertEquals(7200L, stats.monthly.single().watchedSeconds)
    }

    @Test
    fun `device session and preference errors map typed 404 and 422 responses`() = apiTest {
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

    @Test
    fun `all account endpoints map session 401 responses to Unauthorized`() = apiTest {
        repeat(14) {
            server.enqueue(unauthorizedResponse())
        }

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

    @Test
    fun `account calls reject unsafe path parameters before sending requests`() = apiTest {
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
