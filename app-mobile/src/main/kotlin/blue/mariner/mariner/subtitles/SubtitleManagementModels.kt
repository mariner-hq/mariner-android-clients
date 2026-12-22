package blue.mariner.mariner.subtitles

import blue.mariner.mariner.core.playback.PlaybackSubtitleKind
import blue.mariner.mariner.core.playback.PlaybackSubtitleTrack
import blue.mariner.mariner.playback.PlaybackSubtitleCandidate

/** How a server subtitle track can be used during playback. */
enum class SubtitleAvailabilityUi {
    Servable,
    BurnIn,
    Unsupported
}

/** Immutable server subtitle track row for the management screen. */
data class SubtitleTrackUi(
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
    val availability: SubtitleAvailabilityUi = SubtitleAvailabilityUi.Unsupported
)

internal fun PlaybackSubtitleTrack.toTrackUi(): SubtitleTrackUi = SubtitleTrackUi(
    id = id,
    label = label,
    language = language,
    format = format,
    source = source,
    forced = forced,
    hearingImpaired = hearingImpaired,
    isDefault = isDefault,
    servable = servable,
    burnable = burnable,
    downloaded = source.equals("downloaded", ignoreCase = true),
    availability = when {
        servable -> SubtitleAvailabilityUi.Servable
        burnable && kind == PlaybackSubtitleKind.Image -> SubtitleAvailabilityUi.BurnIn
        else -> SubtitleAvailabilityUi.Unsupported
    }
)

sealed interface SubtitleTracksState {
    data object Loading : SubtitleTracksState

    data class Loaded(val tracks: List<SubtitleTrackUi>) : SubtitleTracksState

    data class Error(val message: String) : SubtitleTracksState
}

sealed interface SubtitleSearchState {
    data object Idle : SubtitleSearchState

    data object Loading : SubtitleSearchState

    data class Loaded(val candidates: List<PlaybackSubtitleCandidate>) : SubtitleSearchState

    data object Empty : SubtitleSearchState

    data class Error(val message: String) : SubtitleSearchState
}

sealed interface SubtitlePreviewState {
    data object Closed : SubtitlePreviewState

    data class Loading(val candidateKey: String) : SubtitlePreviewState

    data class Loaded(val candidateKey: String, val text: String, val truncated: Boolean) :
        SubtitlePreviewState

    data class Error(val candidateKey: String, val message: String) : SubtitlePreviewState
}

/** Immutable state for subtitle management. */
data class SubtitleManagementUiState(
    val itemId: String = "",
    val title: String = "",
    val tracks: SubtitleTracksState = SubtitleTracksState.Loading,
    val search: SubtitleSearchState = SubtitleSearchState.Idle,
    val preview: SubtitlePreviewState = SubtitlePreviewState.Closed,
    val downloadingCandidateKey: String? = null,
    val downloadError: String? = null,
    val downloadSucceeded: Boolean = false,
    val pendingDeleteTrack: SubtitleTrackUi? = null,
    val deletingTrackId: String? = null,
    val deleteError: String? = null
)
