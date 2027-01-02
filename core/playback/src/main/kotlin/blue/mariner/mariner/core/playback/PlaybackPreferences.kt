package blue.mariner.mariner.core.playback

import java.util.Locale

/** Post-playback behaviour after the item ends and no next-up card is shown. */
enum class PlaybackOnFinishBehaviour(val wireValue: String) {
    Stay("stay"),
    Home("home"),
    Details("details");

    companion object {
        fun fromWire(value: String?): PlaybackOnFinishBehaviour = when (
            value?.trim()?.lowercase(Locale.ROOT)
        ) {
            "home" -> Home
            "details" -> Details
            else -> Stay
        }
    }
}

/** How a saved position is applied when playback opens. */
enum class PlaybackResumeBehaviour(val wireValue: String) {
    Ask("ask"),
    Resume("resume"),
    Restart("restart");

    companion object {
        fun fromWire(value: String?): PlaybackResumeBehaviour = when (
            value?.trim()?.lowercase(Locale.ROOT)
        ) {
            "resume" -> Resume
            "restart" -> Restart
            else -> Ask
        }
    }
}

/** Server-side home feed ordering; the client never re-ranks locally. */
enum class PlaybackHomeOrdering(val wireValue: String) {
    Smart("smart"),
    Recent("recent");

    companion object {
        fun fromWire(value: String?): PlaybackHomeOrdering = when (
            value?.trim()?.lowercase(Locale.ROOT)
        ) {
            "recent" -> Recent
            else -> Smart
        }
    }
}

/**
 * Typed effective playback, subtitle, finish and home preferences derived from
 * the server preference registry. Defaults mirror the server defaults and the
 * Apple/Web preference readers: unknown or malformed values fall back safely
 * and numeric bounds are clamped.
 */
data class PlaybackPreferences(
    val autoplayNext: Boolean = true,
    val nextUpWait: Int = 10,
    val onFinish: PlaybackOnFinishBehaviour = PlaybackOnFinishBehaviour.Stay,
    val resumeBehaviour: PlaybackResumeBehaviour = PlaybackResumeBehaviour.Ask,
    val defaultVolume: Int = 70,
    val subtitleDefaultMode: PlaybackSubtitlePreferenceMode =
        PlaybackSubtitlePreferenceMode.Always,
    val preferredSubtitleLanguage: String = "",
    val preferForced: Boolean = false,
    val homeOrdering: PlaybackHomeOrdering = PlaybackHomeOrdering.Smart,
    val profile: PlaybackProfile = PlaybackProfile()
) {
    /** Returns the documented safe bounds applied to numeric preferences. */
    fun normalized(): PlaybackPreferences = copy(
        nextUpWait = nextUpWait.coerceIn(MIN_NEXT_UP_WAIT_SECONDS, MAX_NEXT_UP_WAIT_SECONDS),
        defaultVolume = defaultVolume.coerceIn(MIN_VOLUME_PERCENT, MAX_VOLUME_PERCENT),
        preferredSubtitleLanguage = sanitizeLanguageCode(preferredSubtitleLanguage)
    )

    /** Engine volume in the 0..1 range derived from the clamped percent. */
    val volumeFraction: Float
        get() = defaultVolume.coerceIn(MIN_VOLUME_PERCENT, MAX_VOLUME_PERCENT) / 100f

    companion object {
        const val MIN_NEXT_UP_WAIT_SECONDS = 0
        const val MAX_NEXT_UP_WAIT_SECONDS = 30
        const val MIN_VOLUME_PERCENT = 0
        const val MAX_VOLUME_PERCENT = 100
        const val DEFAULT_NEXT_UP_WAIT_SECONDS = 10
        const val DEFAULT_VOLUME_PERCENT = 70

        fun sanitizeLanguageCode(value: String?): String {
            val trimmed = value?.trim()?.lowercase(Locale.ROOT).orEmpty()
            if (trimmed.isEmpty()) return ""
            return if (trimmed.length in 2..3 && trimmed.all { it in 'a'..'z' }) trimmed else ""
        }
    }
}
