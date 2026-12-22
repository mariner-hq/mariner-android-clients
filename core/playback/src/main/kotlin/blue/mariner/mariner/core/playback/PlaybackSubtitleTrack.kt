package blue.mariner.mariner.core.playback

import java.util.Locale

/** How a discovered subtitle track can be presented by the player. */
enum class PlaybackSubtitleKind {
    /** Text track that can be served as WebVTT and side-loaded into Media3. */
    Text,

    /** Bitmap track (PGS/DVD) that is image-only and can only be burned in. */
    Image,

    /** Format the server can neither serve as WebVTT nor burn in. */
    Unsupported
}

/**
 * One discoverable subtitle track from `GET /api/v1/items/{id}/subtitles`.
 *
 * This model is independent of `core:api` DTOs. Map the server
 * `SubtitleResponse` fields as follows:
 *
 * - `id` -> [id]
 * - `media_item_id` -> [mediaItemId]
 * - `language` -> [language]
 * - `title` -> [title]
 * - `format` -> [format]
 * - `source` -> [source]
 * - `servable` -> [servable]
 * - `burnable` -> [burnable]
 * - `forced` -> [forced]
 * - `hearing_impaired` -> [hearingImpaired]
 * - `is_default` -> [isDefault]
 * - `track_index` -> [trackIndex]
 *
 * `created_at` and `updated_at` are server bookkeeping and are not needed by
 * playback rules. Do not map `SubtitleTrackResponse` from technical info into
 * this model: it has no track id, media item id, `servable` or `burnable`.
 * Only `SubtitleResponse` carries the fields required for side-load and
 * burn-in decisions.
 */
data class PlaybackSubtitleTrack(
    val id: String,
    val mediaItemId: String,
    val format: String,
    val servable: Boolean,
    val source: String = "embedded",
    val burnable: Boolean = false,
    val forced: Boolean = false,
    val isDefault: Boolean = false,
    val hearingImpaired: Boolean = false,
    val language: String? = null,
    val title: String? = null,
    val trackIndex: Long? = null
) {
    init {
        require(id.isNotBlank()) { "subtitle track id must not be blank" }
        require(format.isNotBlank()) { "subtitle track format must not be blank" }
    }

    /** True only when the server can serve this track as WebVTT. */
    val canSideLoad: Boolean
        get() = servable

    /**
     * True only when a burnable image track must be requested through HLS
     * burn-in (`subtitle_track_id`) instead of side-loaded.
     */
    fun requiresBurnIn(itemId: String): Boolean =
        PlaybackSubtitleSelection.isVerifiedBurnableImageTrack(this, itemId)

    /** User-facing track category mirroring the Apple client. */
    val kind: PlaybackSubtitleKind
        get() {
            if (servable) return PlaybackSubtitleKind.Text
            val normalized = format.trim().lowercase(Locale.ROOT)
            return if (burnable || normalized in BITMAP_FORMATS) {
                PlaybackSubtitleKind.Image
            } else {
                PlaybackSubtitleKind.Unsupported
            }
        }

    /** Display label preferring title, then language, then format. */
    val label: String
        get() {
            val trimmedTitle = title?.trim().orEmpty()
            if (trimmedTitle.isNotEmpty()) return trimmedTitle
            val trimmedLanguage = language?.trim().orEmpty()
            if (trimmedLanguage.isNotEmpty()) return trimmedLanguage.uppercase(Locale.ROOT)
            return format.trim().uppercase(Locale.ROOT)
        }

    companion object {
        /** Bitmap codec names used by the server for non-servable image tracks. */
        val BITMAP_FORMATS: Set<String> = setOf(
            "hdmv_pgs_subtitle",
            "dvd_subtitle"
        )
    }
}

/**
 * Outcome of resolving a subtitle choice for Media3 playback.
 *
 * [SideLoad] carries a WebVTT configuration that can be attached to a
 * [PlaybackMediaRequest]. [BurnInOnly] means the track is a verified burnable
 * image track and cannot be side-loaded; start an HLS session with the
 * server's `subtitle_track_id` query parameter instead.
 */
sealed interface PlaybackSubtitlePlan {
    data class SideLoad(val configuration: PlaybackSubtitleConfiguration) : PlaybackSubtitlePlan
    data class BurnInOnly(val trackId: String) : PlaybackSubtitlePlan
    data class Unsupported(val trackId: String, val reason: PlaybackSubtitleRejection) :
        PlaybackSubtitlePlan

    /** Subtitles are off and no forced track is active. */
    data object Off : PlaybackSubtitlePlan
}

/** Why a subtitle track cannot be attached or burned in. */
enum class PlaybackSubtitleRejection {
    NotServable,
    MissingSubtitleUrl,
    NotForCurrentItem
}
