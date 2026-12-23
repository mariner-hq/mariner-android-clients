package blue.mariner.mariner.tv.home

import blue.mariner.mariner.tv.discovery.TvEntryKind

/** One focusable card in a TV home row. */
data class TvHomeCardUi(
    val id: String,
    val title: String,
    val kind: TvEntryKind,
    val subtitle: String? = null,
    val metadata: String? = null,
    val progress: Float? = null,
    val hasArtwork: Boolean = false,
    val posterPath: String? = null,
    val backdropPath: String? = null
) {
    val artworkPath: String?
        get() = posterPath?.trim()?.takeIf(String::isNotEmpty)
            ?: backdropPath?.trim()?.takeIf(String::isNotEmpty)
}

/** Source section that supplied the cinematic TV Home hero. */
enum class TvHomeSpotlightSource {
    ContinueWatching,
    UpNext,
    Featured
}

/** Lead hero promoted from the existing `/home` feed into the TV stage. */
data class TvHomeSpotlightUi(
    val id: String,
    val title: String,
    val kind: TvEntryKind,
    val source: TvHomeSpotlightSource,
    val metadata: String? = null,
    val progress: Float? = null,
    val remainingMinutes: Int? = null,
    val playable: Boolean = false,
    val hasArtwork: Boolean = false,
    val posterPath: String? = null,
    val backdropPath: String? = null
) {
    val artworkPath: String?
        get() = backdropPath?.trim()?.takeIf(String::isNotEmpty)
            ?: posterPath?.trim()?.takeIf(String::isNotEmpty)

    val usesBackdropRendition: Boolean
        get() = !backdropPath.isNullOrBlank()
}

/** One horizontal home row; empty rows are omitted by the mapper. */
data class TvHomeRowUi(
    val key: String,
    val title: String,
    val cards: List<TvHomeCardUi>,
    val eyebrow: String? = null
)

/** Loaded home feed hero and rows in display order. */
data class TvHomeContentUi(
    val spotlight: TvHomeSpotlightUi? = null,
    val rows: List<TvHomeRowUi> = emptyList(),
    val hasLibraries: Boolean = false
) {
    val isEmpty: Boolean
        get() = rows.isEmpty() && spotlight == null
}

/** Loading, loaded, refreshing or error state for the TV home feed. */
sealed interface TvHomeState {
    data object Loading : TvHomeState

    data class Loaded(
        val content: TvHomeContentUi,
        val isRefreshing: Boolean = false,
        val refreshError: String? = null
    ) : TvHomeState

    data class Error(val message: String) : TvHomeState
}

/** Immutable TV home screen state. */
data class TvHomeUiState(val displayName: String = "", val state: TvHomeState = TvHomeState.Loading)
