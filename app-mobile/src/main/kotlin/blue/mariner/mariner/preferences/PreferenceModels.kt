package blue.mariner.mariner.preferences

import blue.mariner.mariner.core.api.PreferenceValueResponse
import blue.mariner.mariner.core.playback.PlaybackPreferences
import blue.mariner.mariner.core.playback.PlaybackProfile
import blue.mariner.mariner.core.session.SessionSignOutFence
import kotlinx.serialization.json.JsonElement

/** Confirmed or optimistically displayed profile preference with registry metadata. */
data class PreferenceRecord(
    val key: String,
    val value: JsonElement,
    val source: String,
    val kind: String,
    val section: String,
    val options: List<String> = emptyList(),
    val min: Long? = null,
    val max: Long? = null,
    val hidden: Boolean = false
) {
    val isProfileSourced: Boolean
        get() = source.trim().lowercase() == SOURCE_PROFILE

    fun withValue(value: JsonElement, source: String): PreferenceRecord =
        copy(value = value, source = source)

    companion object {
        const val SOURCE_DEFAULT = "default"
        const val SOURCE_PROFILE = "profile"

        fun from(response: PreferenceValueResponse): PreferenceRecord = PreferenceRecord(
            key = response.key,
            value = response.value,
            source = response.source,
            kind = response.kind,
            section = response.section,
            options = response.options,
            min = response.min,
            max = response.max,
            hidden = response.hidden
        )
    }
}

/** Immutable preference repository state rendered by the preferences screen and playback. */
data class PreferencesState(
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val error: String? = null,
    val preferences: List<PreferenceRecord> = emptyList(),
    val savingKeys: Set<String> = emptySet(),
    val optimisticValues: Map<String, JsonElement> = emptyMap(),
    val rowErrors: Map<String, String> = emptyMap(),
    val authExpired: Boolean = false
) {
    /** Confirmed values overlaid with in-flight optimistic writes. */
    val displayedPreferences: List<PreferenceRecord>
        get() = preferences.map { record ->
            optimisticValues[record.key]?.let { value ->
                record.withValue(value, PreferenceRecord.SOURCE_PROFILE)
            } ?: record
        }

    /** Visible rows in server registry order, never rendering hidden or onboarding state. */
    val visiblePreferences: List<PreferenceRecord>
        get() = displayedPreferences.filter { !it.hidden && it.section != SECTION_ONBOARDING }

    val effectivePlayback: PlaybackPreferences
        get() = PlaybackPreferencesMapper.from(displayedPreferences, preferences)

    companion object {
        const val SECTION_ONBOARDING = "onboarding"
    }
}

/** App-wide preference source consumed by playback, language and home refresh wiring. */
interface PlaybackPreferencesSource {
    val playbackPreferences: kotlinx.coroutines.flow.StateFlow<PlaybackPreferences>

    fun forViewer(viewer: SessionSignOutFence?): PlaybackPreferences = playbackPreferences.value
}

/** App-wide preference repository seam; screens and tests depend on this interface. */
interface PreferencesStore : PlaybackPreferencesSource {
    val state: kotlinx.coroutines.flow.StateFlow<PreferencesState>

    fun onForeground()

    fun onBackground()

    fun ensureLoaded()

    fun refresh()

    fun submit(key: String, value: JsonElement)

    fun reset(key: String)
}

/** Shared preference keys whose behavior is wired in the Android client. */
object PreferenceKeys {
    const val INTERFACE_LANGUAGE = "interface.language"
    const val AUTOPLAY_NEXT = "playback.autoplay_next"
    const val NEXT_UP_WAIT = "playback.next_up_wait"
    const val ON_FINISH = "playback.on_finish"
    const val RESUME_BEHAVIOUR = "playback.resume_behaviour"
    const val SAVE_PERCENT = PlaybackProfile.SAVE
    const val COMPLETION_PERCENT = PlaybackProfile.COMPLETION
    const val PREFERRED_AUDIO_LANGUAGE = PlaybackProfile.AUDIO
    const val DEFAULT_VOLUME = "playback.default_volume"
    const val SUBTITLE_DEFAULT_MODE = "subtitles.default_mode"
    const val PREFERRED_SUBTITLE_LANGUAGE = "subtitles.preferred_language"
    const val PREFER_FORCED = "subtitles.prefer_forced"
    const val HOME_ORDERING = "home.ordering"
}
