package blue.mariner.mariner.core.playback

import java.util.Locale
import java.util.MissingResourceException

/** Profile subtitle auto-selection mode, matching the server `off`, `always` and `foreign_audio`. */
enum class PlaybackSubtitlePreferenceMode(val wireValue: String) {
    Off("off"),
    Always("always"),
    ForeignAudio("foreign_audio");

    companion object {
        /** Maps the wire value additively; unknown values fall back to [Always]. */
        fun fromWire(value: String?): PlaybackSubtitlePreferenceMode = when (
            value?.trim()?.lowercase(Locale.ROOT)
        ) {
            "off" -> Off
            "foreign_audio" -> ForeignAudio
            else -> Always
        }
    }
}

/**
 * Inputs for automatic subtitle selection.
 *
 * [preferredLanguage] mirrors the profile preference (ISO 639-1 or ISO 639-2
 * language code). [deviceLanguages] is a compatibility-only optional secondary
 * preference list for callers that explicitly choose a device-language
 * fallback; production clients leave it empty to match the Apple/WebUI
 * resolver, which only uses the profile language, forced preference and
 * container default.
 */
data class PlaybackSubtitleSelectionPreference(
    val mode: PlaybackSubtitlePreferenceMode = PlaybackSubtitlePreferenceMode.Always,
    val preferredLanguage: String = "",
    val preferForced: Boolean = false,
    val audioLanguage: String? = null,
    val deviceLanguages: List<String> = emptyList()
) {
    companion object {
        /** Lowercased ISO 639-1 and ISO 639-2 language codes for [locale]. */
        fun deviceLanguages(locale: Locale): List<String> = listOf(
            locale.language,
            locale.isO3Language
        ).map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotEmpty() && it != "und" }
            .distinct()
    }
}

/**
 * Pure subtitle selection and burn-in rules mirroring the Apple
 * `SubtitleSelection` and the WebUI resolver.
 *
 * Only servable text tracks participate in side-loaded selection and
 * automatic selection. A verified burnable image track is selectable only
 * when [allowImageBurnIn] is enabled, belongs to the current item, and the
 * server marked it `burnable`; it is never side-loaded and requires the HLS
 * burn-in request instead.
 */
object PlaybackSubtitleSelection {
    /**
     * Resolves the automatic track: profile language preference, optional
     * device-language preference, optional forced preference, then the
     * container default. Language comparisons canonicalize ISO 639-1 and
     * ISO 639-2 codes through the JVM Locale ISO language mapping, so `en`
     * matches probed `eng` and `fr` matches `fra` or bibliographic `fre`.
     * Unknown track language codes never match a known preference and fall
     * back safely to forced or container-default selection.
     */
    fun selectTrack(
        tracks: List<PlaybackSubtitleTrack>,
        preference: PlaybackSubtitleSelectionPreference
    ): PlaybackSubtitleTrack? {
        if (preference.mode == PlaybackSubtitlePreferenceMode.Off) return null

        val servable = tracks.filter { it.servable }
        if (servable.isEmpty()) return null

        val preferred = normalizeLanguage(preference.preferredLanguage)
        val audio = normalizeLanguage(preference.audioLanguage)
        val hasPreferred = preferred != null
        val needsSubtitles = preference.mode != PlaybackSubtitlePreferenceMode.ForeignAudio ||
            (hasPreferred && preferred != audio)
        if (!needsSubtitles) {
            return servable.firstOrNull { it.isDefault }
        }

        if (preferred != null) {
            val matches = servable.filter { normalizeLanguage(it.language) == preferred }
            if (matches.isNotEmpty()) return pickLanguageMatch(matches, preference.preferForced)
        }

        val deviceLanguages = preference.deviceLanguages.mapNotNull(::normalizeLanguage).toSet()
        if (deviceLanguages.isNotEmpty()) {
            val matches = servable.filter {
                normalizeLanguage(it.language)?.let { code -> code in deviceLanguages } == true
            }
            if (matches.isNotEmpty()) return pickLanguageMatch(matches, preference.preferForced)
        }

        if (preference.preferForced) {
            val forced = servable.firstOrNull { it.forced }
            if (forced != null) return forced
        }

        return servable.firstOrNull { it.isDefault }
    }

    /**
     * Effective manual selection. A manual choice wins while it points at a
     * servable track. Explicit Off (`null`) still shows the first servable
     * forced track, matching the WebUI subtitle layer. A selected non-servable
     * track displays nothing.
     */
    fun effectiveTrack(
        selectedId: String?,
        tracks: List<PlaybackSubtitleTrack>
    ): PlaybackSubtitleTrack? {
        if (selectedId != null) {
            return tracks.firstOrNull { it.id == selectedId && it.servable }
        }
        return tracks.firstOrNull { it.servable && it.forced }
    }

    /**
     * A track may be sent as the server's HLS `subtitle_track_id` only when
     * the server marked it burnable, it is a non-servable image track for the
     * current item, and it has a usable identifier. Text tracks always use
     * the WebVTT endpoint and are never burned in.
     */
    fun isVerifiedBurnableImageTrack(track: PlaybackSubtitleTrack, itemId: String): Boolean {
        if (itemId.isBlank() || track.mediaItemId != itemId) return false
        return track.burnable &&
            track.kind == PlaybackSubtitleKind.Image &&
            !track.servable
    }

    /** Verified burn track id for an explicit selection, or null when Off/text/not burnable. */
    fun verifiedBurnTrackId(
        selectedId: String?,
        tracks: List<PlaybackSubtitleTrack>,
        itemId: String
    ): String? {
        if (selectedId == null) return null
        val track = tracks.firstOrNull { it.id == selectedId } ?: return null
        return if (isVerifiedBurnableImageTrack(track, itemId)) track.id else null
    }

    /** Whether a track row can be selected in the player settings UI. */
    fun canSelectTrack(
        track: PlaybackSubtitleTrack,
        itemId: String,
        allowImageBurnIn: Boolean
    ): Boolean {
        if (track.servable) return true
        return allowImageBurnIn && isVerifiedBurnableImageTrack(track, itemId)
    }

    /**
     * Resolves one selected track to an attachable Media3 WebVTT configuration,
     * an HLS burn-in requirement, or an explicit rejection.
     */
    fun planSideLoad(
        track: PlaybackSubtitleTrack?,
        itemId: String,
        subtitleUrl: String?
    ): PlaybackSubtitlePlan {
        if (track == null) return PlaybackSubtitlePlan.Off
        if (track.servable) {
            val url = subtitleUrl?.trim().orEmpty()
            if (url.isEmpty()) {
                return PlaybackSubtitlePlan.Unsupported(
                    track.id,
                    PlaybackSubtitleRejection.MissingSubtitleUrl
                )
            }
            val configuration = PlaybackSubtitleConfiguration.fromTrack(track, url)
            return if (configuration != null) {
                PlaybackSubtitlePlan.SideLoad(configuration)
            } else {
                PlaybackSubtitlePlan.Unsupported(
                    track.id,
                    PlaybackSubtitleRejection.NotServable
                )
            }
        }
        if (isVerifiedBurnableImageTrack(track, itemId)) {
            return PlaybackSubtitlePlan.BurnInOnly(track.id)
        }
        if (track.burnable) {
            return PlaybackSubtitlePlan.Unsupported(
                track.id,
                PlaybackSubtitleRejection.NotForCurrentItem
            )
        }
        return PlaybackSubtitlePlan.Unsupported(
            track.id,
            PlaybackSubtitleRejection.NotServable
        )
    }

    private fun pickLanguageMatch(
        matches: List<PlaybackSubtitleTrack>,
        preferForced: Boolean
    ): PlaybackSubtitleTrack {
        if (preferForced) {
            matches.firstOrNull { it.forced }?.let { return it }
        }
        return matches.first()
    }

    private fun normalizeLanguage(value: String?): String? = canonicalLanguage(value)

    private val iso1ByIso3: Map<String, String> by lazy {
        Locale.getISOLanguages().mapNotNull { language ->
            val code = language.lowercase(Locale.ROOT)
            if (code.length != 2) return@mapNotNull null
            val iso3 = try {
                Locale.Builder().setLanguage(code).build().getISO3Language()
                    .lowercase(Locale.ROOT)
            } catch (_: MissingResourceException) {
                return@mapNotNull null
            }
            iso3 to code
        }.toMap()
    }

    private val iso3ByIso1: Map<String, String> by lazy {
        iso1ByIso3.entries.associate { (iso3, iso1) -> iso1 to iso3 }
    }

    private val bibliographicToBasic: Map<String, String> = mapOf(
        "alb" to "sqi",
        "arm" to "hye",
        "baq" to "eus",
        "bur" to "mya",
        "chi" to "zho",
        "cze" to "ces",
        "dut" to "nld",
        "fre" to "fra",
        "geo" to "kat",
        "ger" to "deu",
        "gre" to "ell",
        "ice" to "isl",
        "mac" to "mkd",
        "mao" to "mri",
        "may" to "msa",
        "per" to "fas",
        "rum" to "ron",
        "slo" to "slk",
        "tib" to "bod",
        "wel" to "cym"
    )

    private fun canonicalLanguage(value: String?): String? {
        val raw = value
            ?.trim()
            ?.lowercase(Locale.ROOT)
            ?.substringBefore('-')
            ?.substringBefore('_')
            ?: return null
        if (raw.isEmpty() || raw == "und" || raw.any { it !in 'a'..'z' }) return null
        if (raw.length == 2) return iso3ByIso1[raw]
        if (raw.length != 3) return null
        val basic = bibliographicToBasic[raw] ?: raw
        return basic.takeIf { it in iso1ByIso3 }
    }
}
