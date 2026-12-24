package blue.mariner.mariner.discovery

import androidx.compose.runtime.Composable
import blue.mariner.mariner.smartplaylists.SmartPlaylistUiMapper

@Composable
internal fun DiscoveryQuerySheets(
    query: DiscoveryQueryUi,
    mapper: SmartPlaylistUiMapper,
    filterActions: DiscoveryFilterSheetActions,
    showSort: Boolean,
    onDismissSort: () -> Unit,
    onApplySort: (DiscoverySortDraft) -> Unit
) {
    query.filter.sheetDraft?.let { draft ->
        DiscoveryFilterSheet(
            draft = draft,
            issues = query.filter.sheetIssues,
            lookup = query.filter.lookup,
            mapper = mapper,
            actions = filterActions
        )
    }
    if (showSort) {
        DiscoverySortSheet(
            sort = query.sort,
            mapper = mapper,
            onDismiss = onDismissSort,
            onApply = { updated ->
                onDismissSort()
                onApplySort(updated)
            }
        )
    }
}
