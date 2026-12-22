package blue.mariner.mariner.preferences

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PreferencesUiMapperTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val mapper = PreferencesUiMapper(context)

    @Test
    fun `maps visible registry sections in canonical order with localized labels and hints`() {
        val state = fullPreferencesState()
        val ui = mapper.map(state)
        assertEquals(
            listOf("interface", "playback", "subtitles", "discovery"),
            ui.sections.map { it.section }
        )
        assertEquals(
            context.getString(R.string.preferences_sections_interface),
            ui.sections.first().title
        )
        val rows = ui.sections.flatMap { it.rows }
        assertTrue(rows.none { it.key == "onboarding.tour_completed" })
        assertTrue(rows.none { it.key == "playback.future_option" })

        val interfaceRow = rows.first { it.key == "interface.language" }
        assertEquals(preferenceLabel(context, "interface.language"), interfaceRow.label)
        assertEquals(
            context.getString(R.string.preferences_hints_interfaceLanguage),
            interfaceRow.hint
        )
        assertEquals(
            context.getString(R.string.preferences_sourceDefault),
            interfaceRow.sourceLabel
        )
        assertEquals(context.getString(R.string.preferences_matchDevice), interfaceRow.displayValue)
        assertTrue(interfaceRow.options.map { it.label }.containsAll(listOf("English", "Français")))
        assertEquals("", interfaceRow.options.first().value)

        val volume = rows.first { it.key == "playback.default_volume" }
        assertEquals(0L, volume.min)
        assertEquals(100L, volume.max)
        assertEquals(70L, volume.intValue)
        assertEquals(context.getString(R.string.preferences_sourceProfile), volume.sourceLabel)
        assertEquals(
            context.getString(R.string.preferences_resetNamedFormat, volume.label),
            volume.resetDescription
        )

        val finish = rows.first { it.key == "playback.on_finish" }
        assertEquals(
            listOf("Do nothing", "Go to home", "Go to details"),
            finish.options.map { it.label }
        )
    }

    @Test
    fun `next up wait is disabled when optimistic autoplay is off without altering its value`() {
        val state = fullPreferencesState(autoplay = false, waitSeconds = 20L)
        val ui = mapper.map(state)
        val rows = ui.sections.flatMap { it.rows }
        val autoplay = rows.first { it.key == "playback.autoplay_next" }
        val wait = rows.first { it.key == "playback.next_up_wait" }
        assertEquals(false, autoplay.boolValue)
        assertFalse(autoplay.isDisabled)
        assertTrue(wait.isDisabled)
        assertEquals(20L, wait.intValue)

        val optimisticOff = state.copy(
            optimisticValues = mapOf("playback.autoplay_next" to JsonPrimitive(false))
        )
        val optimisticRows = mapper.map(optimisticOff).sections.flatMap { it.rows }
        assertTrue(optimisticRows.first { it.key == "playback.next_up_wait" }.isDisabled)
        assertEquals(
            20L,
            optimisticOff.preferences.first { it.key == "playback.next_up_wait" }
                .let { PreferenceJson.long(it.value) }
        )
    }

    @Test
    fun `subtitle language options use verified codes with localized labels and raw fallback`() {
        val ui = mapper.map(fullPreferencesState(subtitleLanguage = "zz"))
        val row = ui.sections.flatMap { it.rows }
            .first { it.key == "subtitles.preferred_language" }
        assertEquals(
            context.getString(R.string.preferences_languageNone),
            row.options.first().label
        )
        assertEquals("", row.options.first().value)
        assertEquals(16, row.options.size)
        assertTrue(row.options.any { it.value == "ja" && it.label == "Japanese" })
        assertEquals("zz", row.displayValue)
    }

    @Test
    fun `unknown future keys keep key identity in localized fallback and reset`() {
        val state = fullPreferencesState(includeUnknown = true).copy(
            preferences = buildList {
                addAll(fullPreferencesState().preferences)
                add(
                    preferenceRecord(
                        key = "playback.future_option",
                        value = JsonPrimitive("new-value"),
                        source = "profile",
                        kind = "oneof",
                        section = "playback"
                    )
                )
                add(
                    preferenceRecord(
                        key = "subtitles.future_other",
                        value = JsonPrimitive(true),
                        source = "profile",
                        kind = "bool",
                        section = "subtitles"
                    )
                )
                add(
                    preferenceRecord(
                        key = "playback.on_finish",
                        value = JsonPrimitive("stay"),
                        source = "profile",
                        kind = "unknown_kind"
                    )
                )
            }
        )
        val ui = mapper.map(state)
        val rows = ui.sections.flatMap { it.rows }
        val row = rows.first { it.key == "playback.future_option" }
        assertFalse(row.isKnown)
        assertEquals(
            context.getString(R.string.preferences_unknownSettingFormat, "playback.future_option"),
            row.label
        )
        assertEquals(
            context.getString(R.string.preferences_unknownHintFormat, "playback.future_option"),
            row.hint
        )
        assertEquals("new-value", row.displayValue)
        assertTrue(row.options.isEmpty())
        assertTrue(row.resetDescription.contains("playback.future_option"))

        val other = rows.first { it.key == "subtitles.future_other" }
        assertNotEquals(row.label, other.label)
        assertNotEquals(row.hint, other.hint)

        val unknownKind = rows.first {
            it.key == "playback.on_finish" && it.kind == "unknown_kind"
        }
        assertTrue(unknownKind.isKnown)
        assertFalse(unknownKind.isDisabled)
    }

    @Test
    fun `malformed values fall back to documented defaults in controls`() {
        val state = PreferencesState(
            loaded = true,
            preferences = listOf(
                preferenceRecord(
                    key = "playback.autoplay_next",
                    value = JsonPrimitive("not-bool"),
                    kind = "bool"
                ),
                preferenceRecord(
                    key = "playback.next_up_wait",
                    value = JsonPrimitive(999),
                    kind = "int",
                    section = "playback",
                    min = 5L,
                    max = 15L
                ),
                preferenceRecord(
                    key = "playback.default_volume",
                    value = JsonPrimitive(-5),
                    kind = "percent"
                )
            )
        )
        val rows = mapper.map(state).sections.flatMap { it.rows }
        assertEquals(true, rows.first { it.key == "playback.autoplay_next" }.boolValue)
        val wait = rows.first { it.key == "playback.next_up_wait" }
        assertEquals(5L, wait.min)
        assertEquals(15L, wait.max)
        assertEquals(15L, wait.intValue)
        assertEquals(0L, rows.first { it.key == "playback.default_volume" }.intValue)
    }

    @Test
    fun `presentation preserves stale error with populated rows and reports loading and empty`() {
        val loaded = mapper.map(fullPreferencesState())
        assertTrue(loaded.hasPreferences)
        assertNull(loaded.staleError)

        val stale = mapper.map(
            fullPreferencesState().copy(
                loading = true,
                error = context.getString(R.string.preferences_loadError)
            )
        )
        assertTrue(stale.hasPreferences)
        assertNotNull(stale.staleError)

        val failed = mapper.map(
            PreferencesState(loading = false, loaded = false, error = "Offline")
        )
        assertFalse(failed.hasPreferences)
        assertNull(failed.staleError)
        assertEquals("Offline", failed.error)

        val loading = mapper.map(PreferencesState(loading = true))
        assertTrue(loading.loading)
        assertFalse(loading.hasPreferences)

        val empty = mapper.map(PreferencesState(loaded = true))
        assertTrue(empty.isEmpty)
    }
}
