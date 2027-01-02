package blue.mariner.mariner.preferences

import blue.mariner.mariner.core.playback.PlaybackHomeOrdering
import blue.mariner.mariner.core.playback.PlaybackOnFinishBehaviour
import blue.mariner.mariner.core.playback.PlaybackPreferences
import blue.mariner.mariner.core.playback.PlaybackProfile
import blue.mariner.mariner.core.playback.PlaybackResumeBehaviour
import blue.mariner.mariner.core.playback.PlaybackSubtitlePreferenceMode

/**
 * Maps server preference records into typed effective playback preferences.
 * Missing keys keep defaults, malformed values keep defaults, out-of-range
 * numbers are clamped and unknown option tokens normalize to documented safe
 * values.
 */
object PlaybackPreferencesMapper {
    fun from(
        records: List<PreferenceRecord>,
        confirmed: List<PreferenceRecord> = records
    ): PlaybackPreferences {
        // An optimistic slider drag must never commit a premature finish to Room.
        val profile = PlaybackProfile.from { key -> confirmed.firstOrNull { it.key == key }?.value }
        var preferences = PlaybackPreferences(profile = profile)
        for (record in records) {
            when (record.key) {
                PreferenceKeys.AUTOPLAY_NEXT -> PreferenceJson.bool(record.value)?.let {
                    preferences = preferences.copy(autoplayNext = it)
                }
                PreferenceKeys.NEXT_UP_WAIT -> PreferenceJson.long(record.value)?.let {
                    preferences = preferences.copy(nextUpWait = it.toClampedInt())
                }
                PreferenceKeys.ON_FINISH -> PreferenceJson.string(record.value)?.let {
                    preferences = preferences.copy(
                        onFinish = PlaybackOnFinishBehaviour.fromWire(it)
                    )
                }
                PreferenceKeys.RESUME_BEHAVIOUR -> PreferenceJson.string(record.value)?.let {
                    preferences = preferences.copy(
                        resumeBehaviour = PlaybackResumeBehaviour.fromWire(it)
                    )
                }
                PreferenceKeys.DEFAULT_VOLUME -> PreferenceJson.long(record.value)?.let {
                    preferences = preferences.copy(defaultVolume = it.toClampedInt())
                }
                PreferenceKeys.SUBTITLE_DEFAULT_MODE -> PreferenceJson.string(record.value)?.let {
                    preferences = preferences.copy(
                        subtitleDefaultMode = PlaybackSubtitlePreferenceMode.fromWire(it)
                    )
                }
                PreferenceKeys.PREFERRED_SUBTITLE_LANGUAGE ->
                    PreferenceJson.string(record.value)?.let {
                        preferences = preferences.copy(preferredSubtitleLanguage = it)
                    }
                PreferenceKeys.PREFER_FORCED -> PreferenceJson.bool(record.value)?.let {
                    preferences = preferences.copy(preferForced = it)
                }
                PreferenceKeys.HOME_ORDERING -> PreferenceJson.string(record.value)?.let {
                    preferences = preferences.copy(homeOrdering = PlaybackHomeOrdering.fromWire(it))
                }
            }
        }
        return preferences.normalized()
    }

    private fun Long.toClampedInt(): Int = when {
        this > Int.MAX_VALUE.toLong() -> Int.MAX_VALUE
        this < Int.MIN_VALUE.toLong() -> Int.MIN_VALUE
        else -> toInt()
    }
}
