package blue.mariner.mariner.discovery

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
import blue.mariner.mariner.smartplaylists.SmartPlaylistConjunction
import blue.mariner.mariner.smartplaylists.SmartPlaylistFilterOperator
import blue.mariner.mariner.smartplaylists.SmartPlaylistRuleField

@Composable
fun BrowseRoute(
    libraryId: String,
    libraryName: String,
    libraryType: String,
    onBack: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    viewModel: BrowseViewModel = hiltViewModel()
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
        onOpenItem = onOpenItem,
        onOpenShow = onOpenShow,
        onOpenFilters = viewModel::openFilters,
        onCloseFilters = viewModel::closeFilters,
        onClearFilterSheet = viewModel::clearFilterSheet,
        onApplyFilter = viewModel::applyFilter,
        onClearFilters = viewModel::clearFilters,
        onResetQuery = viewModel::resetQuery,
        onRetryFilterLookups = viewModel::retryFilterLookups,
        onRemoveFilterChip = viewModel::removeFilterChip,
        onAddFilterClause = viewModel::addFilterClause,
        onAddFilterGroup = viewModel::addFilterGroup,
        onSetFilterConjunction = viewModel::setFilterConjunction,
        onRemoveFilterNode = viewModel::removeFilterNode,
        onUpdateFilterField = viewModel::updateFilterField,
        onUpdateFilterOperator = viewModel::updateFilterOperator,
        onFilterTextChange = viewModel::onFilterTextChange,
        onFilterNumberChange = viewModel::onFilterNumberChange,
        onFilterBoolChange = viewModel::onFilterBoolChange,
        onToggleFilterListValue = viewModel::toggleFilterListValue,
        onUpdateFilterProvider = viewModel::updateFilterProvider,
        onUpdateFilterMetric = viewModel::updateFilterMetric,
        onFilterThresholdChange = viewModel::onFilterThresholdChange,
        onPersonQueryChange = viewModel::onPersonQueryChange,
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
    onCloseFilters: () -> Unit = {},
    onClearFilterSheet: () -> Unit = {},
    onApplyFilter: () -> Unit = {},
    onClearFilters: () -> Unit = {},
    onResetQuery: () -> Unit = onClearFilters,
    onRetryFilterLookups: () -> Unit = {},
    onRemoveFilterChip: (String) -> Unit = {},
    onAddFilterClause: (String) -> Unit = {},
    onAddFilterGroup: (String) -> Unit = {},
    onSetFilterConjunction: (String, SmartPlaylistConjunction) -> Unit = { _, _ -> },
    onRemoveFilterNode: (String) -> Unit = {},
    onUpdateFilterField: (String, SmartPlaylistRuleField) -> Unit = { _, _ -> },
    onUpdateFilterOperator: (String, SmartPlaylistFilterOperator) -> Unit = { _, _ -> },
    onFilterTextChange: (String, String) -> Unit = { _, _ -> },
    onFilterNumberChange: (String, String) -> Unit = { _, _ -> },
    onFilterBoolChange: (String, Boolean) -> Unit = { _, _ -> },
    onToggleFilterListValue: (String, String) -> Unit = { _, _ -> },
    onUpdateFilterProvider: (String, String) -> Unit = { _, _ -> },
    onUpdateFilterMetric: (String, String) -> Unit = { _, _ -> },
    onFilterThresholdChange: (String, String) -> Unit = { _, _ -> },
    onPersonQueryChange: (String) -> Unit = {},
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
            title = state.libraryTitle.ifBlank {
                stringResource(R.string.common_unknownLibrary)
            },
            backContentDescription = stringResource(R.string.common_back),
            onBack = onBack
        )
        when (val contentState = state.state) {
            BrowseState.Loading -> DetailLoadingState(
                contentDescription = stringResource(R.string.browse_loadingAccessibility),
                message = stringResource(R.string.browse_loading),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is BrowseState.Error -> DetailErrorState(
                title = stringResource(R.string.browse_couldNotLoad),
                message = contentState.message,
                retryText = stringResource(R.string.common_tryAgain),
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
            is BrowseState.Loaded -> BrowseLoaded(
                state = state,
                content = contentState,
                mapper = mapper,
                onRefresh = onRefresh,
                onLoadMore = onLoadMore,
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
    state.query.filter.sheetDraft?.let { draft ->
        DiscoveryFilterSheet(
            draft = draft,
            issues = state.query.filter.sheetIssues,
            lookup = state.query.filter.lookup,
            mapper = mapper,
            actions = DiscoveryFilterSheetActions(
                onDismiss = onCloseFilters,
                onClear = onClearFilterSheet,
                onApply = onApplyFilter,
                onSetConjunction = onSetFilterConjunction,
                onAddClause = onAddFilterClause,
                onAddGroup = onAddFilterGroup,
                onRemoveNode = onRemoveFilterNode,
                onUpdateField = onUpdateFilterField,
                onUpdateOperator = onUpdateFilterOperator,
                onTextChange = onFilterTextChange,
                onNumberChange = onFilterNumberChange,
                onBoolChange = onFilterBoolChange,
                onToggleListValue = onToggleFilterListValue,
                onProviderChange = onUpdateFilterProvider,
                onMetricChange = onUpdateFilterMetric,
                onThresholdChange = onFilterThresholdChange,
                onPersonQueryChange = onPersonQueryChange,
                onRetryLookups = onRetryFilterLookups
            )
        )
    }
    if (showSort) {
        DiscoverySortSheet(
            sort = state.query.sort,
            mapper = mapper,
            onDismiss = { showSort = false },
            onApply = { updated ->
                showSort = false
                onApplySort(updated)
            }
        )
    }
}
