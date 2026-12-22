package blue.mariner.mariner.home

import blue.mariner.mariner.core.playback.party.PartySummary

/** Destination opened when a home card has a verified detail target. */
enum class HomeCardDestination {
    Item,
    Show
}

/** Read-only home card content derived from the server home feed. */
data class HomeCard(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val progress: Float? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val episodeCount: Int? = null,
    val hasArtwork: Boolean = false,
    val destination: HomeCardDestination? = null
)

/** One library available from the home feed with localized type and count labels. */
data class HomeLibraryUi(
    val id: String,
    val name: String,
    val type: String,
    val typeLabel: String,
    val itemCount: Int,
    val itemCountLabel: String
)

/** One library's recently added row with its localized type label. */
data class HomeLibraryRowUi(
    val libraryId: String,
    val title: String,
    val typeLabel: String,
    val entries: List<HomeCard>
)

/** Home feed sections that carry content; empty sections are omitted by the screen. */
data class HomeContent(
    val hasLibraries: Boolean = false,
    val libraries: List<HomeLibraryUi> = emptyList(),
    val featured: List<HomeCard> = emptyList(),
    val continueWatching: List<HomeCard> = emptyList(),
    val upNext: List<HomeCard> = emptyList(),
    val favorites: List<HomeCard> = emptyList(),
    val recentlyAdded: List<HomeLibraryRowUi> = emptyList()
) {
    val isEmpty: Boolean
        get() = featured.isEmpty() &&
            continueWatching.isEmpty() &&
            upNext.isEmpty() &&
            favorites.isEmpty() &&
            recentlyAdded.all { it.entries.isEmpty() }
}

/** Loading, loaded or error state for the home feed. */
sealed interface HomeState {
    data object Loading : HomeState

    data class Loaded(
        val content: HomeContent,
        val isRefreshing: Boolean = false,
        val refreshError: String? = null
    ) : HomeState

    data class Error(val message: String) : HomeState
}

/** Immutable state for the Home screen, including the optional active room spotlight. */
data class HomeUiState(
    val displayName: String = "",
    val state: HomeState = HomeState.Loading,
    val partySpotlight: PartySummary? = null
)
