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

/** One horizontal home row; empty rows are omitted by the mapper. */
data class TvHomeRowUi(
    val key: String,
    val title: String,
    val cards: List<TvHomeCardUi>,
    val eyebrow: String? = null
)

/** Loaded home feed rows in display order. */
data class TvHomeContentUi(
    val rows: List<TvHomeRowUi> = emptyList(),
    val hasLibraries: Boolean = false
) {
    val isEmpty: Boolean
        get() = rows.isEmpty()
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
