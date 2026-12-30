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
    val destination: HomeCardDestination? = null,
    val canStartParty: Boolean = false,
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val overview: String? = null,
    val durationSeconds: Double? = null,
    val playable: Boolean = true,
    val positionSeconds: Double? = null
) {
    /** True when this card has a verified direct playback route. */
    val isPlayable: Boolean
        get() = playable && destination == HomeCardDestination.Item && id.isNotBlank()
}

/** One library available from the home feed with localized type and count labels. */
data class HomeLibraryUi(
    val id: String,
    val name: String,
    val type: String,
    val typeLabel: String,
    val itemCount: Int,
    val itemCountLabel: String,
    val coverPath: String? = null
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

    data class Error(
        val message: String,
        val connectivityFailure: Boolean = false,
        val offlineResumes: List<HomeCard> = emptyList()
    ) : HomeState
}

/** Source section for the Home watch-together invitation. */
enum class HomeTogetherSource {
    ContinueWatching,
    UpNext,
    Featured
}

/** Eligible Home card selected for starting a watch party. */
data class HomeTogetherInvite(
    val itemId: String,
    val title: String,
    val subtitle: String? = null,
    val source: HomeTogetherSource,
    val posterPath: String? = null
)

/** Immutable state for the Home screen, party spotlight, invitation and start flow. */
data class HomeUiState(
    val displayName: String = "",
    val state: HomeState = HomeState.Loading,
    val partySpotlight: PartySummary? = null,
    val partyInvite: HomeTogetherInvite? = null,
    val partyInviteBusy: Boolean = false,
    val partyInviteError: String? = null,
    val openPartyId: String? = null
)
