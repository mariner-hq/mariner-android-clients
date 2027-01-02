package blue.mariner.mariner.core.playback

import blue.mariner.mariner.core.api.PreferencesResponse
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/** Viewer settings shared by both players. Invalid entries fall back independently. */
data class PlaybackProfile(
    val savePercent: Int = DEFAULT_SAVE,
    val completionPercent: Int = DEFAULT_COMPLETION,
    val preferredAudioLanguage: String = ""
) {
    init {
        require(savePercent in SAVE_RANGE && completionPercent in COMPLETION_RANGE)
    }

    companion object {
        const val SAVE = "playback.save_percent"
        const val COMPLETION = "playback.completion_percent"
        const val AUDIO = "playback.preferred_audio_language"
        const val DEFAULT_SAVE = 5
        const val DEFAULT_COMPLETION = 95
        val SAVE_RANGE = 0..25
        val COMPLETION_RANGE = 75..99

        fun from(response: PreferencesResponse): PlaybackProfile = from { key ->
            response.preferences.firstOrNull { it.key == key }?.value
        }

        fun from(value: (String) -> JsonElement?): PlaybackProfile {
            fun percent(key: String, range: IntRange): Int? =
                (value(key) as? JsonPrimitive)?.takeUnless { it.isString }
                    ?.intOrNull?.takeIf { it in range }

            val language = (value(AUDIO) as? JsonPrimitive)?.takeIf { it.isString }?.content
            return PlaybackProfile(
                percent(SAVE, SAVE_RANGE) ?: DEFAULT_SAVE,
                percent(COMPLETION, COMPLETION_RANGE) ?: DEFAULT_COMPLETION,
                PlaybackPreferences.sanitizeLanguageCode(language)
            )
        }
    }
}
