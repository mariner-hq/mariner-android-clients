package blue.mariner.mariner.discovery

import blue.mariner.mariner.smartplaylists.SmartPlaylistEditorLookups
import blue.mariner.mariner.smartplaylists.SmartPlaylistLookupNames

/** Presentation style for discovery listings; retained in each screen view model. */
enum class DiscoveryLayout {
    Grid,
    List
}

/** Read-only lookup state for the shared filter sheet and active chips. */
data class DiscoveryFilterLookupUi(
    val lookups: SmartPlaylistEditorLookups = SmartPlaylistEditorLookups(),
    val lookupNames: SmartPlaylistLookupNames = SmartPlaylistLookupNames(),
    val personQuery: String = "",
    val lookupsError: String? = null
)

/** Applied filter, draft sheet and lookup state shared by discovery screens. */
data class DiscoveryFilterUi(
    val applied: DiscoveryFilterDraft = DiscoveryFilterDraft.empty(),
    val chips: List<DiscoveryFilterChip> = emptyList(),
    val appliedCount: Int = 0,
    val sheetDraft: DiscoveryFilterDraft? = null,
    val sheetIssues: List<DiscoveryFilterValidationIssue> = emptyList(),
    val lookup: DiscoveryFilterLookupUi = DiscoveryFilterLookupUi()
) {
    val isSheetOpen: Boolean
        get() = sheetDraft != null
}

/** Immutable filter, sort and grid/list query state with the screen's sort default. */
data class DiscoveryQueryUi(
    val filter: DiscoveryFilterUi = DiscoveryFilterUi(),
    val sort: DiscoverySortDraft = DiscoverySortDraft.titleAsc(),
    val layout: DiscoveryLayout = DiscoveryLayout.Grid
) {
    val hasActiveFilters: Boolean
        get() = filter.appliedCount > 0

    val hasDefaultSort: Boolean
        get() = sort.tokens == DiscoverySortDraft.fromTokens(emptyList(), sort.defaultToken).tokens

    val hasNonDefaultSort: Boolean
        get() = !hasDefaultSort

    val needsQueryRecovery: Boolean
        get() = hasActiveFilters || hasNonDefaultSort
}
