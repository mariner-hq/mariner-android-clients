package blue.mariner.mariner.playback

import androidx.compose.ui.graphics.ImageBitmap
import blue.mariner.mariner.core.api.SubtitleDownloadRequest
import blue.mariner.mariner.core.playback.PlaybackMarkerAnalysisState
import blue.mariner.mariner.core.playback.PlaybackMarkerKind

/** One provider subtitle candidate mapped from the server search response. */
data class PlaybackSubtitleCandidate(
    val provider: String,
    val providerFileId: String,
    val language: String? = null,
    val format: String? = null,
    val title: String? = null,
    val releaseName: String? = null,
    val hearingImpaired: Boolean = false,
    val forced: Boolean = false,
    val downloads: Long? = null,
    val fps: Double? = null,
    val uploader: String? = null,
    val year: Long? = null
) {
    val key: String get() = "$provider\u0000$providerFileId"

    fun toDownloadRequest(): SubtitleDownloadRequest = SubtitleDownloadRequest(
        provider = provider,
        providerFileId = providerFileId,
        language = language,
        title = title,
        releaseName = releaseName,
        forced = forced,
        hearingImpaired = hearingImpaired
    )
}

/** Why a subtitle track cannot be selected in the player right now. */
enum class PlaybackSubtitleUnavailableReason {
    BurnInRequiresHls,
    Unsupported
}

/** One subtitle choice shown in the player settings sheet. */
data class PlaybackSubtitleOptionUi(
    val id: String,
    val label: String,
    val language: String? = null,
    val format: String = "",
    val source: String = "",
    val forced: Boolean = false,
    val hearingImpaired: Boolean = false,
    val isDefault: Boolean = false,
    val servable: Boolean = false,
    val burnable: Boolean = false,
    val downloaded: Boolean = false,
    val selectable: Boolean = true,
    val unavailableReason: PlaybackSubtitleUnavailableReason? = null,
    val selected: Boolean = false
)

/** Loading, loaded or error state for the player subtitle choices. */
sealed interface PlaybackSubtitlesUi {
    data object Unavailable : PlaybackSubtitlesUi

    data object Loading : PlaybackSubtitlesUi

    data class Loaded(val options: List<PlaybackSubtitleOptionUi>) : PlaybackSubtitlesUi

    data class Error(val message: String) : PlaybackSubtitlesUi
}

/** One chapter entry derived from the core chapter rules. */
data class PlaybackChapterUi(val id: String, val title: String? = null, val startMs: Long)

/** Active intro or credits skip window transformed to playback milliseconds. */
data class PlaybackSkipUi(val kind: PlaybackMarkerKind, val title: String? = null, val endMs: Long)

/** Marker and chapter state shown by the player. */
sealed interface PlaybackChaptersUi {
    data object Unavailable : PlaybackChaptersUi

    data object Loading : PlaybackChaptersUi

    data class Loaded(
        val chapters: List<PlaybackChapterUi>,
        val analysis: PlaybackMarkerAnalysisState,
        val analysisPending: Boolean
    ) : PlaybackChaptersUi

    data class Failed(val message: String) : PlaybackChaptersUi
}

/** Trickplay seek preview state without retaining sprite URLs in UI state. */
sealed interface PlaybackTrickplayPreviewUi {
    val timestampMs: Long

    data class Loading(override val timestampMs: Long) : PlaybackTrickplayPreviewUi

    data class Ready(override val timestampMs: Long, val image: ImageBitmap) :
        PlaybackTrickplayPreviewUi

    data class Failed(override val timestampMs: Long) : PlaybackTrickplayPreviewUi
}

/**
 * Next episode card metadata offered after playback finishes. Artwork presence
 * and runtime/episode context come from the guarded next-up response and stay
 * null when the server did not provide them.
 */
data class PlaybackNextUpUi(
    val itemId: String,
    val title: String? = null,
    val hasArtwork: Boolean = false,
    val runtimeMinutes: Long? = null,
    val episodeNumber: Long? = null,
    val artworkPath: String? = null
)

/** Immutable player extras snapshot rendered by the playback screen. */
data class PlaybackExtrasUi(
    val available: Boolean = false,
    val subtitles: PlaybackSubtitlesUi = PlaybackSubtitlesUi.Unavailable,
    val selectedSubtitleId: String? = null,
    val effectiveSubtitleId: String? = null,
    val offSubtitleSelected: Boolean = true,
    val forcedSubtitleLabel: String? = null,
    val subtitleOverlayText: String? = null,
    val subtitleFileError: String? = null,
    val pendingSubtitleSelection: Boolean = false,
    val chapters: PlaybackChaptersUi = PlaybackChaptersUi.Unavailable,
    val currentChapterIndex: Int = -1,
    val activeSkipMarker: PlaybackSkipUi? = null,
    val trickplayAvailable: Boolean = false,
    val trickplayPreview: PlaybackTrickplayPreviewUi? = null,
    val nextUp: PlaybackNextUpUi? = null,
    val nextUpRemainingSeconds: Int? = null
)

/** Resolved subtitle action for one playback prepare call or overlay update. */
internal sealed interface PlaybackSubtitleRenderPlan {
    data object Off : PlaybackSubtitleRenderPlan

    /** Text subtitle rendered by the custom WebVTT overlay in content time. */
    data class Overlay(val trackId: String, val request: PlaybackScopedRequest) :
        PlaybackSubtitleRenderPlan

    /** Burn-in-only image track; HLS restarts with `subtitle_track_id`. */
    data class BurnIn(val trackId: String) : PlaybackSubtitleRenderPlan
}
