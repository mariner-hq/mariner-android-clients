package blue.mariner.mariner.core.playback

/**
 * Pure side-loaded subtitle configuration for Media3.
 *
 * The playback boundary converts this model into a
 * `MediaItem.SubtitleConfiguration` using the same scoped transport as the
 * main media source. The server endpoint `GET /api/v1/items/{id}/subtitles/
 * {track_id}` serves WebVTT (`text/vtt`); resolve its URL through the
 * `core:api` scoped media request helper before passing it here.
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
    val roleFlags: Int = ROLE_FLAG_SUBTITLE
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
         */
        fun fromTrack(track: PlaybackSubtitleTrack, uri: String): PlaybackSubtitleConfiguration? {
            if (!track.servable || track.id.isBlank() || uri.isBlank()) return null
            var selectionFlags = 0
            if (track.isDefault) selectionFlags = selectionFlags or SELECTION_FLAG_DEFAULT
            if (track.forced) selectionFlags = selectionFlags or SELECTION_FLAG_FORCED
            var roleFlags = ROLE_FLAG_SUBTITLE
            if (track.hearingImpaired) {
                roleFlags = roleFlags or ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND
            }
            return PlaybackSubtitleConfiguration(
                id = track.id,
                uri = uri.trim(),
                language = track.language?.trim()?.takeIf { it.isNotEmpty() },
                label = track.label,
                mimeType = MIME_TYPE_WEBVTT,
                selectionFlags = selectionFlags,
                roleFlags = roleFlags
            )
        }
    }
}
