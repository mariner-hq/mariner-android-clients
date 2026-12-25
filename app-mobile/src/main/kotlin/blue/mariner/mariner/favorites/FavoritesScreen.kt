package blue.mariner.mariner.favorites

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerTopBar
import blue.mariner.mariner.discovery.BrowseState
import blue.mariner.mariner.discovery.DiscoveryFilterSheetActions
import blue.mariner.mariner.discovery.DiscoveryLayout
import blue.mariner.mariner.discovery.DiscoveryQueryBar
import blue.mariner.mariner.discovery.DiscoveryQueryRecovery
import blue.mariner.mariner.discovery.DiscoveryQuerySheets
import blue.mariner.mariner.discovery.DiscoverySortDraft
import blue.mariner.mariner.discovery.ListingError
import blue.mariner.mariner.discovery.ListingLoading
import blue.mariner.mariner.discovery.rememberSmartPlaylistUiMapper

@Composable
fun FavoritesRoute(
    onBack: () -> Unit,
    onOpenItem: (String) -> Unit,
    viewModel: FavoritesViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.load() }
    FavoritesScreen(
        state = state,
        onBack = onBack,
        onRetry = viewModel::retry,
        onRefresh = viewModel::refresh,
        onLoadMore = viewModel::loadMore,
        onOpenItem = onOpenItem,
        onRemove = viewModel::removeFavorite,
        onOpenFilters = viewModel::openFilters,
        filterActions = viewModel.filterActions,
        onClearFilters = viewModel::clearFilters,
        onResetQuery = viewModel::resetQuery,
        onRemoveFilterChip = viewModel::removeFilterChip,
        onApplySort = viewModel::applySort,
        onLayoutChange = viewModel::setLayout
    )
}

@Composable
fun FavoritesScreen(
    state: FavoritesUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenItem: (String) -> Unit,
    onRemove: (String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenFilters: () -> Unit = {},
    filterActions: DiscoveryFilterSheetActions = DiscoveryFilterSheetActions(),
    onClearFilters: () -> Unit = {},
    onResetQuery: () -> Unit = onClearFilters,
    onRemoveFilterChip: (String) -> Unit = {},
    onApplySort: (DiscoverySortDraft) -> Unit = {},
    onLayoutChange: (DiscoveryLayout) -> Unit = {}
) {
    val mapper = rememberSmartPlaylistUiMapper()
    var showSort by remember { mutableStateOf(false) }
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        MarinerTopBar(
            title = stringResource(R.string.favorites_title),
            backContentDescription = stringResource(R.string.common_back),
            onBack = onBack
        )
        when (val content = state.state) {
            BrowseState.Loading -> ListingLoading(
                label = stringResource(R.string.favorites_loading),
                description = stringResource(R.string.favorites_loadingAccessibility),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is BrowseState.Error -> ListingError(
                title = stringResource(R.string.favorites_couldNotLoad),
                message = content.message,
                onRetry = onRetry,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                header = {
                    DiscoveryQueryRecovery(
                        query = state.query,
                        mapper = mapper,
                        onOpenFilters = onOpenFilters,
                        onOpenSort = { showSort = true },
                        onLayoutChange = onLayoutChange,
                        onRemoveFilterChip = onRemoveFilterChip,
                        onClearFilters = onClearFilters,
                        onResetQuery = onResetQuery
                    )
                }
            )
            is BrowseState.Loaded -> FavoritesLoadedContent(
                state = state,
                loaded = content,
                mapper = mapper,
                onRefresh = onRefresh,
                onLoadMore = onLoadMore,
                onOpenItem = onOpenItem,
                onRemove = onRemove,
                onOpenFilters = onOpenFilters,
                onOpenSort = { showSort = true },
                onLayoutChange = onLayoutChange,
                onRemoveFilterChip = onRemoveFilterChip,
                onClearFilters = onClearFilters,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
    DiscoveryQuerySheets(
        query = state.query,
        mapper = mapper,
        filterActions = filterActions,
        showSort = showSort,
        onDismissSort = { showSort = false },
        onApplySort = onApplySort
    )
}

@Composable
internal fun FavoritesQueryHeader(
    state: FavoritesUiState,
    mapper: blue.mariner.mariner.smartplaylists.SmartPlaylistUiMapper,
    onOpenFilters: () -> Unit,
    onOpenSort: () -> Unit,
    onLayoutChange: (DiscoveryLayout) -> Unit,
    onRemoveFilterChip: (String) -> Unit,
    onClearFilters: () -> Unit,
    modifier: Modifier = Modifier
) {
    DiscoveryQueryBar(
        filter = state.query.filter,
        sort = state.query.sort,
        layout = state.query.layout,
        mapper = mapper,
        onOpenFilters = onOpenFilters,
        onOpenSort = onOpenSort,
        onLayoutChange = onLayoutChange,
        onRemoveFilterChip = onRemoveFilterChip,
        onClearFilters = onClearFilters,
        modifier = modifier
    )
}
