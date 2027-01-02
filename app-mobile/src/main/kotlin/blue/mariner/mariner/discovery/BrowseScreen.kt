package blue.mariner.mariner.discovery

import androidx.compose.foundation.background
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
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerTopBar
import blue.mariner.mariner.core.playback.MusicQueue

@Composable
fun BrowseRoute(
    libraryId: String,
    libraryName: String,
    libraryType: String,
    onBack: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    viewModel: BrowseViewModel = hiltViewModel(),
    onPlayMusic: ((MusicQueue) -> Unit)? = null
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(libraryId, libraryName, libraryType) {
        viewModel.load(libraryId, libraryName, libraryType)
    }
    BrowseScreen(
        state = state,
        onBack = onBack,
        onRetry = viewModel::retry,
        onRefresh = viewModel::refresh,
        onLoadMore = viewModel::loadMore,
        onPlayMusic = onPlayMusic,
        onOpenItem = onOpenItem,
        onOpenShow = onOpenShow,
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
fun BrowseScreen(
    state: BrowseUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenFilters: () -> Unit = {},
    filterActions: DiscoveryFilterSheetActions = DiscoveryFilterSheetActions(),
    onClearFilters: () -> Unit = {},
    onResetQuery: () -> Unit = onClearFilters,
    onRemoveFilterChip: (String) -> Unit = {},
    onApplySort: (DiscoverySortDraft) -> Unit = {},
    onLayoutChange: (DiscoveryLayout) -> Unit = {},
    onPlayMusic: ((MusicQueue) -> Unit)? = null
) {
    val mapper = rememberSmartPlaylistUiMapper()
    var showSort by remember { mutableStateOf(false) }
    val libraryTitle = state.libraryTitle.ifBlank {
        stringResource(R.string.common_unknownLibrary)
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MarinerPalette.Background)
            .safeDrawingPadding()
    ) {
        when (val contentState = state.state) {
            BrowseState.Loading -> {
                MarinerTopBar(
                    title = libraryTitle,
                    backContentDescription = stringResource(R.string.common_back),
                    onBack = onBack
                )
                DetailLoadingState(
                    contentDescription = stringResource(R.string.browse_loadingAccessibility),
                    message = stringResource(R.string.browse_loading),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
            }
            is BrowseState.Error -> {
                MarinerTopBar(
                    title = libraryTitle,
                    backContentDescription = stringResource(R.string.common_back),
                    onBack = onBack
                )
                DetailErrorState(
                    title = stringResource(R.string.browse_couldNotLoad),
                    message = contentState.message,
                    retryText = stringResource(R.string.common_tryAgain),
                    onRetry = onRetry,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    header = {
                        BrowseQueryRecovery(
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
            }
            is BrowseState.Loaded -> BrowseLoaded(
                state = state,
                content = contentState,
                mapper = mapper,
                libraryTitle = libraryTitle,
                onBack = onBack,
                onRefresh = onRefresh,
                onLoadMore = onLoadMore,
                onPlayMusic = onPlayMusic,
                onOpenItem = onOpenItem,
                onOpenShow = onOpenShow,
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
