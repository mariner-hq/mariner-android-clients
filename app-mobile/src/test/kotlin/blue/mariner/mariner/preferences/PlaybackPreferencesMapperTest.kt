package blue.mariner.mariner.preferences

import blue.mariner.mariner.core.playback.PlaybackHomeOrdering
import blue.mariner.mariner.core.playback.PlaybackOnFinishBehaviour
import blue.mariner.mariner.core.playback.PlaybackPreferences
import blue.mariner.mariner.core.playback.PlaybackProfile
import blue.mariner.mariner.core.playback.PlaybackResumeBehaviour
import blue.mariner.mariner.core.playback.PlaybackSubtitlePreferenceMode
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackPreferencesMapperTest {
    private fun record(key: String, value: kotlinx.serialization.json.JsonElement) =
        PreferenceRecord(
            key = key,
            value = value,
            source = "profile",
            kind = "bool",
            section = "playback"
        )

    @Test
    fun `profile rules match integer bounds and reject malformed fields independently`() {
        fun profile(save: JsonPrimitive, completion: JsonPrimitive) =
            PlaybackPreferencesMapper.from(
                listOf(
                    record("playback.save_percent", save),
                    record("playback.completion_percent", completion),
                    record("playback.preferred_audio_language", JsonPrimitive("fra"))
                )
            ).profile
        assertEquals(PlaybackProfile(0, 99, "fra"), profile(JsonPrimitive(0), JsonPrimitive(99)))
        assertEquals(PlaybackProfile(25, 75, "fra"), profile(JsonPrimitive(25), JsonPrimitive(75)))
        assertEquals(PlaybackProfile(5, 95, "fra"), profile(JsonPrimitive(26), JsonPrimitive(74)))
        assertEquals(PlaybackProfile(5, 95, "fra"), profile(JsonPrimitive(-1), JsonPrimitive(100)))
        assertEquals(PlaybackProfile(5, 85, "fra"), profile(JsonPrimitive("0"), JsonPrimitive(85)))
        assertEquals(PlaybackProfile(8, 95, "fra"), profile(JsonPrimitive(8), JsonPrimitive(80.5)))
    }

    @Test
    fun `missing preferences use documented safe defaults`() {
        val preferences = PlaybackPreferencesMapper.from(emptyList())
        assertEquals(
            PlaybackPreferences(
                autoplayNext = true,
                nextUpWait = 10,
                onFinish = PlaybackOnFinishBehaviour.Stay,
                resumeBehaviour = PlaybackResumeBehaviour.Ask,
                defaultVolume = 70,
                subtitleDefaultMode = PlaybackSubtitlePreferenceMode.Always,
                preferredSubtitleLanguage = "",
                preferForced = false,
                homeOrdering = PlaybackHomeOrdering.Smart
            ),
            preferences
        )
        assertEquals(0.7f, preferences.volumeFraction, 0f)
    }

    @Test
    fun `valid values map to typed playback preferences`() {
        val preferences = PlaybackPreferencesMapper.from(
            listOf(
                record("playback.autoplay_next", JsonPrimitive(false)),
                record("playback.next_up_wait", JsonPrimitive(25)),
                record("playback.on_finish", JsonPrimitive("details")),
                record("playback.resume_behaviour", JsonPrimitive("restart")),
                record("playback.default_volume", JsonPrimitive(0)),
                record("subtitles.default_mode", JsonPrimitive("foreign_audio")),
                record("subtitles.preferred_language", JsonPrimitive("FR")),
                record("subtitles.prefer_forced", JsonPrimitive(true)),
                record("home.ordering", JsonPrimitive("recent"))
            )
        )
        assertEquals(false, preferences.autoplayNext)
        assertEquals(25, preferences.nextUpWait)
        assertEquals(PlaybackOnFinishBehaviour.Details, preferences.onFinish)
        assertEquals(PlaybackResumeBehaviour.Restart, preferences.resumeBehaviour)
        assertEquals(0, preferences.defaultVolume)
        assertEquals(PlaybackSubtitlePreferenceMode.ForeignAudio, preferences.subtitleDefaultMode)
        assertEquals("fr", preferences.preferredSubtitleLanguage)
        assertEquals(true, preferences.preferForced)
        assertEquals(PlaybackHomeOrdering.Recent, preferences.homeOrdering)
        assertEquals(0f, preferences.volumeFraction, 0f)
    }

    @Test
    fun `numeric bounds clamp and malformed values fall back to defaults`() {
        val clampedHigh = PlaybackPreferencesMapper.from(
            listOf(
                record("playback.next_up_wait", JsonPrimitive(999)),
                record("playback.default_volume", JsonPrimitive(250))
            )
        )
        assertEquals(30, clampedHigh.nextUpWait)
        assertEquals(100, clampedHigh.defaultVolume)
        assertEquals(1f, clampedHigh.volumeFraction, 0f)

        val clampedLow = PlaybackPreferencesMapper.from(
            listOf(
                record("playback.next_up_wait", JsonPrimitive(-5)),
                record("playback.default_volume", JsonPrimitive(-20))
            )
        )
        assertEquals(0, clampedLow.nextUpWait)
        assertEquals(0, clampedLow.defaultVolume)

        val malformed = PlaybackPreferencesMapper.from(
            listOf(
                record("playback.autoplay_next", JsonPrimitive("false")),
                record("playback.next_up_wait", JsonPrimitive("15")),
                record("playback.on_finish", JsonPrimitive("unknown")),
                record("playback.resume_behaviour", JsonPrimitive("never")),
                record("playback.default_volume", JsonPrimitive(70.5)),
                record("subtitles.default_mode", JsonPrimitive("sometimes")),
                record("subtitles.preferred_language", JsonPrimitive("english")),
                record("subtitles.prefer_forced", JsonArray(emptyList())),
                record("home.ordering", JsonPrimitive(""))
            )
        )
        assertEquals(true, malformed.autoplayNext)
        assertEquals(10, malformed.nextUpWait)
        assertEquals(PlaybackOnFinishBehaviour.Stay, malformed.onFinish)
        assertEquals(PlaybackResumeBehaviour.Ask, malformed.resumeBehaviour)
        assertEquals(70, malformed.defaultVolume)
        assertEquals(PlaybackSubtitlePreferenceMode.Always, malformed.subtitleDefaultMode)
        assertEquals("", malformed.preferredSubtitleLanguage)
        assertEquals(false, malformed.preferForced)
        assertEquals(PlaybackHomeOrdering.Smart, malformed.homeOrdering)
    }

    @Test
    fun `preference json decodes guarded primitives`() {
        assertEquals(true, PreferenceJson.bool(JsonPrimitive(true)))
        assertEquals(null, PreferenceJson.bool(JsonPrimitive("true")))
        assertEquals(42L, PreferenceJson.long(JsonPrimitive(42)))
        assertEquals(42L, PreferenceJson.long(JsonPrimitive(42.0)))
        assertEquals(null, PreferenceJson.long(JsonPrimitive(42.5)))
        assertEquals(null, PreferenceJson.long(JsonPrimitive("42")))
        assertEquals("fr", PreferenceJson.string(JsonPrimitive("fr")))
        assertEquals(null, PreferenceJson.string(JsonPrimitive(4)))
        assertEquals(
            true,
            PreferenceJson.equivalent(JsonPrimitive(10), JsonPrimitive(10.0))
        )
    }
}
