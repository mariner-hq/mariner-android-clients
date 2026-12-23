package blue.mariner.mariner.core.playback

import androidx.media3.common.C

/**
 * Pure side-loaded subtitle configuration for Media3.
 *
 * The playback boundary converts this model into a
 * `MediaItem.SubtitleConfiguration` using the same scoped transport as the
 * main media source. The server endpoint `GET /api/v1/items/{id}/subtitles/
 * {track_id}` serves WebVTT (`text/vtt`); resolve its URL through the
 * `core:api` scoped media request helper before passing it here.
 *
 * [selectionFlags] preserves the server default/forced metadata
 * ([isServerDefault], [isServerForced]). [explicitlySelected] records that
 * the app resolved this as the active track; the boundary then uses
 * [effectiveSelectionFlags] (adding `SELECTION_FLAG_DEFAULT` and
 * `SELECTION_FLAG_AUTOSELECT`) so Media3 selects and renders it even when the
 * server did not mark it `is_default` or `forced`. A track with
 * [explicitlySelected] false keeps only its server metadata flags and is not
 * explicitly selected by the boundary.
 *
 * [roleFlags] is annotated with Media3 `C.RoleFlags` and preserves role
 * combinations, including `ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND` for
 * hearing-impaired tracks alongside `ROLE_FLAG_SUBTITLE`, through the
 * boundary into Media3 subtitle configuration and format metadata.
 *
 * Only servable text tracks may be side-loaded. Verified burnable image
 * tracks return null from [fromTrack] and must use [PlaybackSubtitlePlan.BurnInOnly]
 * to request HLS burn-in instead.
 */
data class PlaybackSubtitleConfiguration(
    val id: String,
    val uri: String,
    val language: String? = null,
    val label: String? = null,
    val mimeType: String = MIME_TYPE_WEBVTT,
    val selectionFlags: Int = 0,
    @get:C.RoleFlags
    @param:C.RoleFlags
    val roleFlags: Int = C.ROLE_FLAG_SUBTITLE,
    val explicitlySelected: Boolean = true
) {
    init {
        require(id.isNotBlank()) { "subtitle configuration id must not be blank" }
        require(uri.isNotBlank()) { "subtitle configuration uri must not be blank" }
        require(!uri.contains('\r') && !uri.contains('\n')) {
            "subtitle configuration uri must be single line"
        }
        require(mimeType.isNotBlank()) { "subtitle configuration mime type must not be blank" }
        require(selectionFlags >= 0) { "selection flags must be non-negative" }
        require(roleFlags >= 0) { "role flags must be non-negative" }
    }

    /** Server metadata: `is_default` was set on the source track. */
    val isServerDefault: Boolean
        get() = (selectionFlags and SELECTION_FLAG_DEFAULT) != 0

    /** Server metadata: `forced` was set on the source track. */
    val isServerForced: Boolean
        get() = (selectionFlags and SELECTION_FLAG_FORCED) != 0

    /**
     * Flags used when building Media3 subtitle configuration and format
     * metadata. Server default/forced bits are retained; an explicitly
     * selected track additionally gets DEFAULT and AUTOSELECT so Media3's
     * DefaultTrackSelector treats it as eligible and active even without a
     * matching preferred subtitle language.
     */
    val effectiveSelectionFlags: Int
        get() {
            var flags = selectionFlags
            if (explicitlySelected) {
                flags = flags or SELECTION_FLAG_DEFAULT or SELECTION_FLAG_AUTOSELECT
            }
            return flags
        }

    companion object {
        const val MIME_TYPE_WEBVTT: String = "text/vtt"

        /** Media3 `C.SELECTION_FLAG_DEFAULT`. */
        const val SELECTION_FLAG_DEFAULT: Int = 1

        /** Media3 `C.SELECTION_FLAG_FORCED`. */
        const val SELECTION_FLAG_FORCED: Int = 2

        /** Media3 `C.SELECTION_FLAG_AUTOSELECT`. */
        const val SELECTION_FLAG_AUTOSELECT: Int = 4

        /** Media3 `C.ROLE_FLAG_SUBTITLE`. */
        const val ROLE_FLAG_SUBTITLE: Int = 128

        /** Media3 `C.ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND`. */
        const val ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND: Int = 1024

        /**
         * Builds a Media3-ready WebVTT configuration for a servable track.
         * Returns null for non-servable tracks (including burn-in-only image
         * tracks) or blank URLs so callers cannot accidentally side-load a
         * bitmap track.
         *
         * [explicitlySelected] defaults to true because [fromTrack] is used
         * for the app-resolved selected subtitle. Pass false when attaching a
         * track whose server default/forced flags should be the only Media3
         * selection metadata.
         */
        fun fromTrack(
            track: PlaybackSubtitleTrack,
            uri: String,
            explicitlySelected: Boolean = true
        ): PlaybackSubtitleConfiguration? {
            if (!track.servable || track.id.isBlank() || uri.isBlank()) return null
            var selectionFlags = 0
            if (track.isDefault) selectionFlags = selectionFlags or SELECTION_FLAG_DEFAULT
            if (track.forced) selectionFlags = selectionFlags or SELECTION_FLAG_FORCED
            var roleFlags = C.ROLE_FLAG_SUBTITLE
            if (track.hearingImpaired) {
                roleFlags = roleFlags or C.ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND
            }
            return PlaybackSubtitleConfiguration(
                id = track.id,
                uri = uri.trim(),
                language = track.language?.trim()?.takeIf { it.isNotEmpty() },
                label = track.label,
                mimeType = MIME_TYPE_WEBVTT,
                selectionFlags = selectionFlags,
                roleFlags = roleFlags,
                explicitlySelected = explicitlySelected
            )
        }
    }
}
