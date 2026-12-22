package blue.mariner.mariner.people

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerLoading
import blue.mariner.mariner.core.design.MarinerMessage
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTopBar
import blue.mariner.mariner.discovery.DiscoveryFilterSheet
import blue.mariner.mariner.discovery.DiscoveryFilterSheetActions
import blue.mariner.mariner.discovery.DiscoveryLayout
import blue.mariner.mariner.discovery.DiscoveryQueryRecovery
import blue.mariner.mariner.discovery.DiscoverySortDraft
import blue.mariner.mariner.discovery.DiscoverySortSheet
import blue.mariner.mariner.discovery.rememberSmartPlaylistUiMapper
import blue.mariner.mariner.smartplaylists.SmartPlaylistConjunction
import blue.mariner.mariner.smartplaylists.SmartPlaylistFilterOperator
import blue.mariner.mariner.smartplaylists.SmartPlaylistRuleField

@Composable
fun PersonDetailRoute(
    personId: String,
    name: String,
    onBack: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    viewModel: PersonDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(personId, name) { viewModel.load(personId, name) }
    PersonDetailScreen(
        state = state,
        fallbackName = name,
        onBack = onBack,
        onRetryAll = {
            viewModel.retryPerson()
            viewModel.retryCredits()
        },
        onRetryPerson = viewModel::retryPerson,
        onRetryCredits = viewModel::retryCredits,
        onLoadMoreCredits = viewModel::loadMoreCredits,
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
fun PersonDetailScreen(
    state: PersonDetailUiState,
    fallbackName: String,
    onBack: () -> Unit,
    onRetryAll: () -> Unit,
    onRetryPerson: () -> Unit,
    onRetryCredits: () -> Unit,
    onLoadMoreCredits: () -> Unit,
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
    val displayName = state.displayName.ifBlank { fallbackName }.ifBlank {
        stringResource(R.string.detail_unknownPerson)
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        MarinerTopBar(
            title = displayName,
            backContentDescription = stringResource(R.string.common_back),
            onBack = onBack
        )
        when (state.presentation) {
            PersonDetailPresentation.Loading -> PersonDetailLoading(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            PersonDetailPresentation.Failed -> PersonDetailError(
                message = state.standaloneErrorMessage
                    ?: stringResource(R.string.people_detailPersonLoadFailed),
                onRetry = onRetryAll,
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
            PersonDetailPresentation.Content -> PersonDetailContent(
                state = state,
                displayName = displayName,
                mapper = mapper,
                onRetryPerson = onRetryPerson,
                onRetryCredits = onRetryCredits,
                onLoadMoreCredits = onLoadMoreCredits,
                onOpenItem = onOpenItem,
                onOpenShow = onOpenShow,
                onOpenFilters = onOpenFilters,
                onOpenSort = { showSort = true },
                onLayoutChange = onLayoutChange,
                onRemoveFilterChip = onRemoveFilterChip,
                onClearFilters = onClearFilters,
                onResetQuery = onResetQuery,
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

@Composable
private fun PersonDetailLoading(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(
            space = MarinerSpacing.md,
            alignment = Alignment.CenterVertically
        )
    ) {
        MarinerLoading(
            contentDescription = stringResource(R.string.people_detailLoadingAccessibility)
        )
        Text(
            text = stringResource(R.string.people_detailLoading),
            style = MaterialTheme.typography.bodyLarge,
            color = MarinerPalette.OnSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun PersonDetailError(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    header: (@Composable () -> Unit)? = null
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(
            space = MarinerSpacing.lg,
            alignment = Alignment.CenterVertically
        )
    ) {
        header?.invoke()
        MarinerMessage(
            title = stringResource(R.string.people_detailCouldNotLoad),
            message = message,
            actionText = stringResource(R.string.common_tryAgain),
            onAction = onRetry
        )
    }
}
