package blue.mariner.mariner.preferences

import android.content.Context
import blue.mariner.mariner.R
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

internal fun preferenceRecord(
    key: String,
    value: JsonElement = JsonPrimitive(""),
    source: String = "default",
    kind: String = "bool",
    section: String = "playback",
    options: List<String> = emptyList(),
    min: Long? = null,
    max: Long? = null,
    hidden: Boolean = false
): PreferenceRecord = PreferenceRecord(
    key = key,
    value = value,
    source = source,
    kind = kind,
    section = section,
    options = options,
    min = min,
    max = max,
    hidden = hidden
)

internal fun fullPreferencesState(
    autoplay: Boolean = true,
    volume: Int = 70,
    waitSeconds: Long = 10,
    interfaceLanguage: String = "",
    subtitleLanguage: String = "",
    includeUnknown: Boolean = false
): PreferencesState = PreferencesState(
    loaded = true,
    preferences = buildList {
        add(
            preferenceRecord(
                key = "interface.language",
                value = JsonPrimitive(interfaceLanguage),
                source = if (interfaceLanguage.isEmpty()) "default" else "profile",
                kind = "language",
                section = "interface"
            )
        )
        add(
            preferenceRecord(
                key = "playback.autoplay_next",
                value = JsonPrimitive(autoplay),
                source = "profile",
                kind = "bool"
            )
        )
        add(
            preferenceRecord(
                key = "playback.next_up_wait",
                value = JsonPrimitive(waitSeconds),
                source = "profile",
                kind = "int",
                min = 0L,
                max = 30L
            )
        )
        add(
            preferenceRecord(
                key = "playback.on_finish",
                value = JsonPrimitive("home"),
                source = "profile",
                kind = "oneof",
                options = listOf("stay", "home", "details")
            )
        )
        add(
            preferenceRecord(
                key = "playback.resume_behaviour",
                value = JsonPrimitive("ask"),
                source = "default",
                kind = "oneof",
                options = listOf("ask", "resume", "restart")
            )
        )
        add(
            preferenceRecord(
                key = "playback.default_volume",
                value = JsonPrimitive(volume),
                source = "profile",
                kind = "percent"
            )
        )
        add(
            preferenceRecord(
                key = "subtitles.default_mode",
                value = JsonPrimitive("always"),
                source = "default",
                kind = "oneof",
                section = "subtitles",
                options = listOf("off", "always", "foreign_audio")
            )
        )
        add(
            preferenceRecord(
                key = "subtitles.preferred_language",
                value = JsonPrimitive(subtitleLanguage),
                source = "default",
                kind = "language",
                section = "subtitles"
            )
        )
        add(
            preferenceRecord(
                key = "subtitles.prefer_forced",
                value = JsonPrimitive(false),
                source = "default",
                kind = "bool",
                section = "subtitles"
            )
        )
        add(
            preferenceRecord(
                key = "home.ordering",
                value = JsonPrimitive("smart"),
                source = "default",
                kind = "oneof",
                section = "discovery",
                options = listOf("smart", "recent")
            )
        )
        add(
            preferenceRecord(
                key = "onboarding.tour_completed",
                value = JsonPrimitive(true),
                source = "profile",
                kind = "bool",
                section = "onboarding",
                hidden = true
            )
        )
        if (includeUnknown) {
            add(
                preferenceRecord(
                    key = "playback.future_option",
                    value = JsonPrimitive("new-value"),
                    source = "profile",
                    kind = "oneof",
                    options = listOf("new-value", "another"),
                    section = "playback"
                )
            )
        }
    }
)

internal fun mappedPreferences(context: Context, state: PreferencesState): PreferencesUiState =
    PreferencesUiMapper(context).map(state)

internal fun preferenceLabel(context: Context, key: String): String = when (key) {
    "interface.language" -> context.getString(R.string.preferences_labels_interfaceLanguage)
    "playback.autoplay_next" -> context.getString(R.string.preferences_labels_playbackAutoplayNext)
    "playback.next_up_wait" -> context.getString(R.string.preferences_labels_playbackNextUpWait)
    "playback.on_finish" -> context.getString(R.string.preferences_labels_playbackOnFinish)
    "playback.resume_behaviour" -> context.getString(
        R.string.preferences_labels_playbackResumeBehaviour
    )
    "playback.default_volume" -> context.getString(
        R.string.preferences_labels_playbackDefaultVolume
    )
    "subtitles.default_mode" -> context.getString(
        R.string.preferences_labels_subtitlesDefaultMode
    )
    "subtitles.preferred_language" -> context.getString(
        R.string.preferences_labels_subtitlesPreferredLanguage
    )
    "subtitles.prefer_forced" -> context.getString(
        R.string.preferences_labels_subtitlesPreferForced
    )
    "home.ordering" -> context.getString(R.string.preferences_labels_homeOrdering)
    else -> context.getString(R.string.preferences_unknownSettingFormat, key)
}

class PreferencesTestFixturesTest {
    @Test
    fun `full fixture includes hidden onboarding and optional unknown entries`() {
        val state = fullPreferencesState(includeUnknown = true)
        assertEquals(true, state.preferences.any { it.hidden })
        assertEquals(true, state.preferences.any { it.key == "playback.future_option" })
    }
}
