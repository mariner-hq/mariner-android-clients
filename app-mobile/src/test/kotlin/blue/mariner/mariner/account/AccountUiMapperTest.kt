package blue.mariner.mariner.account

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MonthlyStatResponse
import blue.mariner.mariner.core.api.PreferenceAppliedResponse
import blue.mariner.mariner.core.api.PreferenceValueResponse
import blue.mariner.mariner.core.api.PreferencesResponse
import java.text.DateFormat
import java.util.Date
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class AccountUiMapperTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val mapper = AccountUiMapper(context)

    @Test
    fun `maps profile initials localized persona content limit and role`() {
        val profile = mapper.mapProfile(
            accountSession(
                username = "ada",
                displayName = "Ada Lovelace",
                isAdmin = true,
                profileKind = "kid",
                profileId = "profile-9",
                avatarKey = "12-1",
                maxContentRating = null,
                serverUrl = "https://media.example.com"
            )
        )

        assertEquals("profile-9", profile.profileId)
        assertEquals("Ada Lovelace", profile.displayName)
        assertEquals("AL", profile.initials)
        assertEquals("12-1", profile.avatarKey)
        assertEquals("https://media.example.com", profile.serverUrl)
        assertEquals(context.getString(R.string.account_kindKid), profile.personaLabel)
        assertEquals(context.getString(R.string.account_noLimit), profile.contentLimitLabel)
        assertEquals(context.getString(R.string.account_administrator), profile.roleLabel)
        assertTrue(profile.isAdmin)

        val viewer = mapper.mapProfile(
            accountSession(
                username = "sam",
                displayName = null,
                isAdmin = false,
                profileKind = "",
                maxContentRating = "PG-13"
            )
        )
        assertEquals("sam", viewer.displayName)
        assertEquals("S", viewer.initials)
        assertEquals(context.getString(R.string.account_kindStandard), viewer.personaLabel)
        assertEquals("PG-13", viewer.contentLimitLabel)
        assertEquals(context.getString(R.string.account_viewer), viewer.roleLabel)

        val updated = mapper.applyProfile(
            profile,
            sampleProfile(
                id = "profile-9",
                displayName = "Renamed",
                kind = "grandparent",
                avatarKey = null,
                maxContentRating = "R"
            )
        )
        assertEquals("Renamed", updated.displayName)
        assertEquals("R", updated.initials)
        assertNull(updated.avatarKey)
        assertEquals(context.getString(R.string.account_kindGrandparent), updated.personaLabel)
        assertEquals("R", updated.contentLimitLabel)
        assertTrue(updated.isAdmin)
        assertEquals("profile-9", updated.profileId)
    }

    @Test
    fun `maps stats with six month window localized duration and accessible labels`() {
        val monthly = listOf(
            MonthlyStatResponse("2026-06", 600L),
            MonthlyStatResponse("2026-07", 600L),
            MonthlyStatResponse("2026-08", 1200L),
            MonthlyStatResponse("2026-09", 0L),
            MonthlyStatResponse("2026-10", 3600L),
            MonthlyStatResponse("2026-11", 7200L),
            MonthlyStatResponse("2026-12", 1800L)
        )
        val stats = mapper.mapStats(
            sampleStats(watchedSeconds = 5400L, completed = 3L, plays = 4L, monthly = monthly)
        )

        assertEquals("3", stats.completedItems)
        assertEquals("4", stats.plays)
        assertEquals("1.5 h", stats.watchedTime)
        assertFalse(stats.isEmpty)
        assertEquals(
            listOf("2026-07", "2026-08", "2026-09", "2026-10", "2026-11", "2026-12"),
            stats.monthly.map { it.monthKey }
        )
        val first = stats.monthly.first()
        assertEquals("Jul", first.monthLabel)
        assertEquals("10 min", first.durationLabel)
        assertTrue(first.accessibilityLabel.contains("July 2026"))
        assertTrue(first.accessibilityLabel.contains("10 min"))
        assertEquals(1f / 12f, stats.monthly[0].fraction, 0.001f)
        assertEquals(0f, stats.monthly[2].fraction, 0.001f)
        assertEquals(0.25f, stats.monthly[5].fraction, 0.001f)

        val empty = mapper.mapStats(sampleStats(watchedSeconds = 0L, completed = 0L, plays = 8L))
        assertTrue(empty.isEmpty)
        assertEquals("0 h", empty.watchedTime)

        val guarded = mapper.mapStats(
            sampleStats(
                watchedSeconds = -10L,
                completed = -2L,
                plays = -1L,
                monthly = listOf(MonthlyStatResponse("not-a-month", -50L))
            )
        )
        assertTrue(guarded.isEmpty)
        assertEquals("0", guarded.completedItems)
        assertEquals("0", guarded.plays)
        assertEquals("0 h", guarded.watchedTime)
        assertEquals("not-a-month", guarded.monthly.single().monthLabel)
        assertEquals("0 h", guarded.monthly.single().durationLabel)
        assertEquals(0f, guarded.monthly.single().fraction, 0.001f)

        val longWatch = mapper.mapStats(sampleStats(watchedSeconds = 36000L, completed = 1L))
        assertEquals("10 h", longWatch.watchedTime)

        val shortCases = listOf(
            1L to "1 s",
            50L to "50 s",
            59L to "59 s",
            60L to "1 min",
            90L to "1 min 30 s",
            120L to "2 min",
            179L to "2 min 59 s"
        )
        shortCases.forEach { (seconds, expected) ->
            val mapped = mapper.mapStats(sampleStats(watchedSeconds = seconds, completed = 1L))
            assertEquals("unexpected duration for $seconds", expected, mapped.watchedTime)
            assertTrue(mapped.watchedTime != "0 h")
        }
    }

    @Test
    fun `maps device display name precedence active window and guarded timestamps`() {
        val nowSeconds = 1_800_000_000L
        val nowMillis = nowSeconds * 1000L
        val devices = mapper.mapDevices(
            listOf(
                sampleDevice(
                    id = "named",
                    name = "Living Room",
                    label = "Chrome on macOS",
                    platform = "macOS",
                    browser = "Chrome",
                    lastSeenAt = nowSeconds - 89L,
                    activeSessionCount = 2L
                ),
                sampleDevice(
                    id = "label",
                    name = "  ",
                    label = "Fire TV",
                    platform = "Android",
                    browser = "Silk",
                    lastSeenAt = nowSeconds - 90L
                ),
                sampleDevice(
                    id = "platform",
                    label = null,
                    platform = "Android",
                    lastSeenAt = 0L
                ),
                sampleDevice(
                    id = "kind",
                    name = null,
                    label = null,
                    platform = null,
                    browser = null,
                    kind = "web",
                    lastSeenAt = 1_704_067_200L
                )
            ),
            nowMillis = nowMillis
        )

        val named = devices[0]
        assertEquals("Living Room", named.displayName)
        assertEquals("macOS, Chrome", named.platformBrowserLabel)
        assertTrue(named.isActiveNow)
        assertEquals(context.getString(R.string.account_deviceActiveNow), named.lastActiveLabel)
        assertEquals(
            context.getString(R.string.account_deviceActiveSessions, "2"),
            named.activeSessionsLabel
        )

        val label = devices[1]
        assertEquals("Fire TV", label.displayName)
        assertEquals(nowSeconds - 90L, label.lastSeenAt)
        assertFalse(label.isActiveNow)
        assertEquals(
            context.getString(R.string.account_deviceLastActive, "1 minute ago"),
            label.lastActiveLabel
        )

        val platform = devices[2]
        assertEquals("Android", platform.displayName)
        assertEquals(
            context.getString(
                R.string.account_deviceLastActive,
                context.getString(R.string.account_unknownTime)
            ),
            platform.lastActiveLabel
        )
        assertNull(platform.platformBrowserLabel)

        assertEquals("Web", devices[3].displayName)
        assertNull(devices[3].platformBrowserLabel)
        assertFalse(devices[3].isActiveNow)
    }

    @Test
    fun `device active label transitions after the ninety second window`() {
        val seenSeconds = 1_800_000_000L
        val device = sampleDevice(id = "device-1", name = "Phone", lastSeenAt = seenSeconds)
        val active = mapper.mapDevices(listOf(device), nowMillis = (seenSeconds + 89L) * 1000L)
        assertTrue(active.single().isActiveNow)
        assertEquals(
            context.getString(R.string.account_deviceActiveNow),
            active.single().lastActiveLabel
        )

        val stale = mapper.mapDevices(listOf(device), nowMillis = (seenSeconds + 91L) * 1000L)
        assertFalse(stale.single().isActiveNow)
        assertEquals(
            context.getString(R.string.account_deviceLastActive, "1 minute ago"),
            stale.single().lastActiveLabel
        )
    }

    @Test
    fun `formatting follows configuration locale changes for a retained mapper`() {
        val resources = context.resources
        val original = android.content.res.Configuration(resources.configuration)
        try {
            val englishStats = mapper.mapStats(
                sampleStats(monthly = listOf(MonthlyStatResponse("2026-07", 3600L)))
            )
            val englishMonth = englishStats.monthly.single().monthLabel

            val french = android.content.res.Configuration(resources.configuration)
            french.setLocale(java.util.Locale.FRENCH)
            resources.updateConfiguration(french, resources.displayMetrics)
            val frenchStats = mapper.mapStats(
                sampleStats(monthly = listOf(MonthlyStatResponse("2026-07", 3600L)))
            )
            val frenchMonth = frenchStats.monthly.single().monthLabel
            val expectedFrench = java.text.DateFormatSymbols(java.util.Locale.FRENCH)
                .getShortMonths()[6]
                .trim()
            assertEquals(expectedFrench, frenchMonth)
            assertTrue(englishMonth != frenchMonth)
        } finally {
            resources.updateConfiguration(original, resources.displayMetrics)
        }
    }

    @Test
    fun `maps sessions with current badge device metadata and revoke eligibility`() {
        val sessions = mapper.mapSessions(
            listOf(
                sampleSession(
                    id = "current",
                    isCurrent = true,
                    deviceName = "Living Room",
                    deviceLabel = "Android on Pixel",
                    platform = "Android",
                    browser = "Mariner",
                    displayName = "Alex",
                    username = "alex"
                ),
                sampleSession(
                    id = "other",
                    isCurrent = false,
                    deviceName = null,
                    deviceLabel = "Chrome on macOS",
                    platform = "macOS",
                    browser = "Chrome",
                    displayName = null,
                    username = "alex",
                    createdAt = 0L
                )
            )
        )

        val current = sessions[0]
        assertEquals("current", current.id)
        assertEquals("Living Room", current.title)
        assertEquals("Android on Pixel, Android, Mariner", current.metadataLabel)
        assertEquals("Alex (@alex)", current.accountLabel)
        assertTrue(current.isCurrent)
        assertEquals(context.getString(R.string.account_sessionCurrent), current.currentLabel)
        assertEquals(
            context.getString(
                R.string.account_sessionExpires,
                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                    .format(Date(1_704_153_600L * 1000L))
            ),
            current.expiresLabel
        )
        assertFalse(current.canRevoke)

        val other = sessions[1]
        assertEquals("Chrome on macOS", other.title)
        assertNull(other.currentLabel)
        assertEquals("@alex", other.accountLabel)
        assertTrue(other.canRevoke)
        assertEquals(
            context.getString(
                R.string.account_sessionCreated,
                context.getString(R.string.account_unknownTime)
            ),
            other.createdLabel
        )
    }

    @Test
    fun `maps preferences and applied responses into typed localized models`() {
        val preferences = mapper.mapPreferences(
            PreferencesResponse(
                listOf(
                    PreferenceValueResponse(
                        key = "playback.autoplay_next",
                        value = JsonPrimitive(true),
                        source = "profile",
                        kind = "bool",
                        section = "playback",
                        hidden = false
                    ),
                    PreferenceValueResponse(
                        key = "playback.next_up_wait",
                        value = JsonPrimitive(10),
                        source = "default",
                        kind = "int",
                        section = "playback",
                        min = 0L,
                        max = 30L,
                        hidden = false
                    ),
                    PreferenceValueResponse(
                        key = "subtitles.default_mode",
                        value = JsonPrimitive("always"),
                        source = "default",
                        kind = "oneof",
                        section = "subtitles",
                        options = listOf("off", "always"),
                        hidden = false
                    ),
                    PreferenceValueResponse(
                        key = "future.preference",
                        value = JsonArray(listOf(JsonPrimitive(1))),
                        source = "default",
                        kind = "other",
                        section = "future",
                        hidden = true
                    )
                )
            )
        )

        assertEquals(4, preferences.size)
        val bool = preferences[0]
        assertEquals(true, bool.boolValue)
        assertNull(bool.intValue)
        assertNull(bool.stringValue)
        assertTrue(bool.isProfileSourced)
        assertEquals(context.getString(R.string.account_preferenceSourceProfile), bool.sourceLabel)
        assertEquals(
            context.getString(R.string.account_preferenceSectionPlayback),
            bool.sectionLabel
        )
        assertFalse(bool.hidden)

        val integer = preferences[1]
        assertEquals(10L, integer.intValue)
        assertEquals(0L, integer.min)
        assertEquals(30L, integer.max)
        assertEquals(
            context.getString(R.string.account_preferenceSourceDefault),
            integer.sourceLabel
        )

        val string = preferences[2]
        assertEquals("always", string.stringValue)
        assertEquals(listOf("off", "always"), string.options)
        assertEquals(
            context.getString(R.string.account_preferenceSectionSubtitles),
            string.sectionLabel
        )

        val guarded = preferences[3]
        assertNull(guarded.boolValue)
        assertNull(guarded.intValue)
        assertNull(guarded.stringValue)
        assertTrue(guarded.hidden)
        assertEquals(context.getString(R.string.account_preferenceUnknown), guarded.sectionLabel)

        val applied = mapper.mapPreferenceApplied(
            PreferenceAppliedResponse(
                key = "onboarding.tour_completed",
                value = JsonPrimitive(true),
                source = "profile",
                applied = true
            )
        )
        assertEquals("onboarding.tour_completed", applied.key)
        assertEquals(true, applied.applied)
        assertEquals(true, applied.boolValue)
        assertTrue(applied.isProfileSourced)
        assertEquals(
            context.getString(R.string.account_preferenceSourceProfile),
            applied.sourceLabel
        )
    }

    @Test
    @Config(qualifiers = "ar")
    fun `maps account labels in Arabic`() {
        val arabicContext: Context = ApplicationProvider.getApplicationContext()
        val arabicMapper = AccountUiMapper(arabicContext)
        val profile = arabicMapper.mapProfile(
            accountSession(displayName = "Alex", profileKind = "kid", isAdmin = false)
        )
        assertEquals(arabicContext.getString(R.string.account_kindKid), profile.personaLabel)
        assertEquals("أطفال", profile.personaLabel)
        assertEquals("بلا حد", profile.contentLimitLabel)
        assertEquals("مشاهد", profile.roleLabel)
        val stats = arabicMapper.mapStats(sampleStats(watchedSeconds = 5400L))
        assertTrue(stats.watchedTime.endsWith("س"))
    }
}
