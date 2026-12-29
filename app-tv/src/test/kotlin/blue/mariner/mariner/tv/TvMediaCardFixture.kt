package blue.mariner.mariner.tv

import blue.mariner.mariner.tv.browse.TvBrowseUiState
import blue.mariner.mariner.tv.browse.TvEntriesState
import blue.mariner.mariner.tv.browse.TvLibrariesState
import blue.mariner.mariner.tv.browse.TvLibraryUi
import blue.mariner.mariner.tv.discovery.TvEntryUi
import blue.mariner.mariner.tv.home.TvHomeCardUi
import blue.mariner.mariner.tv.home.TvHomeContentUi
import blue.mariner.mariner.tv.home.TvHomeRowUi
import blue.mariner.mariner.tv.home.TvHomeState
import blue.mariner.mariner.tv.home.TvHomeUiState

internal const val LONG_CARD_TITLE =
    "Arrival at the Harbor Lantern Arrival at the Harbor Lantern " +
        "Arrival at the Harbor Lantern Arrival at the Harbor Lantern"

internal fun cardShelf(cards: List<TvHomeCardUi>, rtl: Boolean = false) = TvHomeUiState(
    displayName = if (rtl) "أليكس" else "Alex",
    state = TvHomeState.Loaded(
        TvHomeContentUi(
            rows = listOf(TvHomeRowUi("featured", if (rtl) "مميز" else "Featured", cards)),
            hasLibraries = true
        )
    )
)

internal fun cardGrid(
    entries: List<TvEntryUi>,
    libraryName: String = "Movies",
    countLabel: String = "Items: 13"
) = TvBrowseUiState(
    libraries = TvLibrariesState.Loaded(emptyList()),
    selectedLibrary = TvLibraryUi("lib-1", libraryName, "movie", libraryName, countLabel),
    entries = TvEntriesState.Loaded(
        entries = entries,
        total = entries.size.toLong(),
        nextOffset = entries.size.toLong(),
        hasMore = false
    )
)
