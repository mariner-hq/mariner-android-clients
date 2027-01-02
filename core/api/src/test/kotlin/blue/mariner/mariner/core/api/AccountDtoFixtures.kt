package blue.mariner.mariner.core.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue

internal val accountDtoFixtures = listOf(
    DtoFixture("ActivityFeedEntryDto", ActivityFeedEntryDto.serializer()) { decoded ->
        assertEquals("entry-1", decoded.id)
        assertEquals("stream.started", decoded.eventName)
        assertEquals(1_704_067_200L, decoded.createdAt)
    },
    DtoFixture("ActivityFeedResponse", ActivityFeedResponse.serializer()) { decoded ->
        assertEquals(21L, decoded.total)
        assertEquals("entry-1", decoded.items.single().id)
    },
    DtoFixture("DeviceStartResponse", DeviceStartResponse.serializer()) { decoded ->
        assertEquals("ABCD-2345", decoded.userCode)
        assertEquals("/connect", decoded.verificationUri)
        assertEquals(300L, decoded.expiresIn)
        assertEquals(5L, decoded.interval)
        assertFalse(decoded.toString().contains(decoded.deviceCode))
    },
    DtoFixture("DevicePoll", DevicePoll.serializer()) { decoded ->
        assertEquals("private-fixture", decoded.deviceCode)
        assertFalse(decoded.toString().contains(decoded.deviceCode))
    },
    DtoFixture("DeviceDecision", DeviceDecision.serializer()) { decoded ->
        assertTrue(decoded.approve)
        assertEquals("user-1", decoded.expectedUserId)
        assertEquals("ABCD-2345", decoded.userCode)
    },
    DtoFixture("AuthResponse", AuthResponse.serializer()) { decoded ->
        assertEquals("session-token", decoded.token)
        assertEquals("alex", decoded.user.username)
        assertEquals("Alex", decoded.user.profile.displayName)
    },
    DtoFixture("ErrorBody", ErrorBody.serializer()) { decoded ->
        assertEquals("internal_error", decoded.code)
        assertEquals("The request could not be completed.", decoded.message)
    },
    DtoFixture("LoginRequest", LoginRequest.serializer()) { decoded ->
        assertEquals("alex", decoded.username)
        assertEquals("correct horse battery staple", decoded.password)
    },
    DtoFixture("User", User.serializer()) { decoded ->
        assertEquals("user-1", decoded.id)
        assertEquals("alex", decoded.username)
        assertEquals("Alex", decoded.displayName)
        assertTrue(decoded.isAdmin)
        assertEquals("standard", decoded.profile.kind)
        assertEquals(1_704_067_200L, decoded.createdAt)
        assertEquals(1_704_067_300L, decoded.updatedAt)
        assertEquals(1_704_067_200L, decoded.profile.createdAt)
        assertEquals(1_704_067_300L, decoded.profile.updatedAt)
    },
    DtoFixture("UserProfile", UserProfile.serializer()) { decoded ->
        assertEquals("profile-1", decoded.id)
        assertEquals("Alex", decoded.displayName)
        assertEquals("standard", decoded.kind)
        assertEquals("1", decoded.avatarKey)
        assertEquals("PG-13", decoded.maxContentRating)
        assertEquals("mariner-dark", decoded.themeId)
        assertEquals(1_704_067_200L, decoded.createdAt)
        assertEquals(1_704_067_300L, decoded.updatedAt)
    },
    DtoFixture("ChangePasswordRequest", ChangePasswordRequest.serializer()) { decoded ->
        assertEquals("correct horse battery staple", decoded.currentPassword)
        assertEquals("new correct horse battery staple", decoded.newPassword)
    },
    DtoFixture("ChangePasswordResponse", ChangePasswordResponse.serializer()) { decoded ->
        assertEquals("password_changed", decoded.status)
    },
    DtoFixture("DeviceResponse", DeviceResponse.serializer()) { decoded ->
        assertEquals("device-1", decoded.id)
        assertEquals("user-1", decoded.userId)
        assertEquals("web", decoded.kind)
        assertEquals("Living Room TV", decoded.name)
        assertEquals("Chrome on macOS", decoded.label)
        assertEquals(1_704_067_200L, decoded.firstSeenAt)
        assertEquals(1_704_067_500L, decoded.lastSeenAt)
        assertEquals(2L, decoded.sessionCount)
        assertEquals(1L, decoded.activeSessionCount)
        assertNull(decoded.username)
        assertNull(decoded.displayName)
    },
    DtoFixture("MergeDeviceRequest", MergeDeviceRequest.serializer()) { decoded ->
        assertEquals("device-2", decoded.targetId)
    },
    DtoFixture("MonthlyStatResponse", MonthlyStatResponse.serializer()) { decoded ->
        assertEquals("2026-12", decoded.month)
        assertEquals(7200L, decoded.watchedSeconds)
    },
    DtoFixture("PreferenceAppliedResponse", PreferenceAppliedResponse.serializer()) { decoded ->
        assertEquals("playback.default_volume", decoded.key)
        assertEquals("70", decoded.value.toString())
        assertEquals("profile", decoded.source)
        assertTrue(decoded.applied)
    },
    DtoFixture("PreferencesResponse", PreferencesResponse.serializer()) { decoded ->
        assertEquals(1, decoded.preferences.size)
        val preference = decoded.preferences.single()
        assertEquals("playback.default_volume", preference.key)
        assertEquals("70", preference.value.toString())
        assertEquals("int", preference.kind)
        assertEquals("playback", preference.section)
        assertEquals(0L, preference.min)
        assertEquals(100L, preference.max)
        assertFalse(preference.hidden)
    },
    DtoFixture("PreferenceValueResponse", PreferenceValueResponse.serializer()) { decoded ->
        assertEquals("playback.default_volume", decoded.key)
        assertEquals("70", decoded.value.toString())
        assertEquals("default", decoded.source)
        assertEquals("int", decoded.kind)
        assertEquals("playback", decoded.section)
        assertTrue(decoded.options.isEmpty())
        assertEquals(0L, decoded.min)
        assertEquals(100L, decoded.max)
        assertFalse(decoded.hidden)
    },
    DtoFixture("RenameDeviceRequest", RenameDeviceRequest.serializer()) { decoded ->
        assertEquals("Living Room TV", decoded.name)
    },
    DtoFixture("SessionPage", SessionPage.serializer()) { decoded ->
        assertEquals("session-1", decoded.items.single().id)
        assertEquals(0L, decoded.offset)
        assertEquals(20L, decoded.limit)
        assertFalse(decoded.hasMore)
    },
    DtoFixture("SessionResponse", SessionResponse.serializer()) { decoded ->
        assertEquals("session-1", decoded.id)
        assertEquals("user-1", decoded.userId)
        assertEquals("alex", decoded.username)
        assertEquals("device-1", decoded.deviceId)
        assertEquals("Living Room TV", decoded.deviceName)
        assertEquals("Chrome on macOS", decoded.deviceLabel)
        assertEquals(1_704_067_200L, decoded.createdAt)
        assertEquals(1_704_067_500L, decoded.lastSeenAt)
        assertEquals(1_704_326_400L, decoded.expiresAt)
        assertTrue(decoded.isCurrent)
    },
    DtoFixture("UpdatePreferenceRequest", UpdatePreferenceRequest.serializer()) { decoded ->
        assertEquals("70", decoded.value.toString())
    },
    DtoFixture("UpdateProfileRequest", UpdateProfileRequest.serializer()) { decoded ->
        assertEquals("Alex", decoded.displayName)
        assertEquals("4", decoded.avatarKey)
    },
    DtoFixture("UpdateThemeRequest", UpdateThemeRequest.serializer()) { decoded ->
        assertEquals("mariner-light", decoded.themeId)
        val cleared = MarinerJson.decodeFromString<UpdateThemeRequest>(
            """{"theme_id":null}"""
        )
        assertNull(cleared.themeId)
    },
    DtoFixture("ThemeSummaryResponse", ThemeSummaryResponse.serializer()) { decoded ->
        assertEquals("mariner-dark", decoded.id)
        assertEquals("Mariner Dark", decoded.name)
        assertEquals("The default dark-first Mariner appearance.", decoded.description)
        assertEquals("builtin", decoded.source)
        assertTrue(decoded.active)
    },
    DtoFixture("ThemeCapabilities", ThemeCapabilities.serializer()) { decoded ->
        assertTrue(decoded.showRatingText)
    },
    DtoFixture("ThemeLayout", ThemeLayout.serializer()) { decoded ->
        assertEquals("top", decoded.nav)
        assertEquals("full", decoded.navSet)
        assertEquals("standard", decoded.targets)
        assertEquals("comfortable", decoded.density)
        assertEquals("wide", decoded.content)
        assertEquals("cinema", decoded.hero)
        assertEquals("poster", decoded.cards)
        assertEquals("full", decoded.motion)
        assertEquals("glass", decoded.chrome)
        assertEquals("subtle", decoded.focus)
        assertEquals("standard", decoded.typeScale)
    },
    DtoFixture("ResolvedTheme", ResolvedTheme.serializer()) { decoded ->
        assertEquals(1, decoded.schema)
        assertEquals("mariner-dark", decoded.id)
        assertEquals("Mariner Dark", decoded.name)
        assertEquals("The default dark-first Mariner appearance.", decoded.description)
        assertEquals("#131314", decoded.tokens["background"])
        assertEquals("top", decoded.layout.nav)
        assertTrue(decoded.capabilities.showRatingText)
    },
    DtoFixture("UserStatsResponse", UserStatsResponse.serializer()) { decoded ->
        assertEquals(7200L, decoded.totalWatchedSeconds)
        assertEquals(3L, decoded.totalCompletedItems)
        assertEquals(4L, decoded.totalPlays)
        assertEquals("2026-12", decoded.monthly.single().month)
        assertEquals(7200L, decoded.monthly.single().watchedSeconds)
    }
)
