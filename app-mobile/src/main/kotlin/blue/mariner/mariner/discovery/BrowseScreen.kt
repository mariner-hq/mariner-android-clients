package blue.mariner.mariner.discovery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed as listItemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerInlineError
import blue.mariner.mariner.core.design.MarinerMediaCard
import blue.mariner.mariner.core.design.MarinerMessage
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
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
                    .weight(1f)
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
                onPersonQueryChange = onPersonQueryChange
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
private fun BrowseLoaded(
    state: BrowseUiState,
    content: BrowseState.Loaded,
    mapper: blue.mariner.mariner.smartplaylists.SmartPlaylistUiMapper,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    onOpenFilters: () -> Unit,
    onOpenSort: () -> Unit,
    onLayoutChange: (DiscoveryLayout) -> Unit,
    onRemoveFilterChip: (String) -> Unit,
    onClearFilters: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        LibraryHeader(
            typeLabel = state.typeLabel,
            libraryType = state.libraryType,
            itemCount = content.total,
            isRefreshing = content.isRefreshing,
            onRefresh = onRefresh
        )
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
            modifier = Modifier.padding(horizontal = MarinerSpacing.lg)
        )
        if (content.isRefreshing) {
            val loadingDescription = stringResource(R.string.browse_loadingAccessibility)
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(MarinerSpacing.xs)
                    .semantics { contentDescription = loadingDescription },
                color = MarinerPalette.PortLight,
                trackColor = MarinerPalette.SurfaceContainerHigh
            )
        }
        content.refreshError?.let { message ->
            MarinerInlineError(
                message = message,
                retryText = stringResource(R.string.common_tryAgain),
                onRetry = onRefresh,
                modifier = Modifier.padding(horizontal = MarinerSpacing.lg)
            )
        }
        if (content.entries.isEmpty()) {
            if (state.hasActiveFilters) {
                MarinerMessage(
                    title = stringResource(R.string.browse_noMatchesTitle),
                    message = stringResource(R.string.browse_noMatchesMessage),
                    actionText = stringResource(R.string.browse_clearFilters),
                    onAction = onClearFilters,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                )
            } else {
                EmptyBrowse(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
            }
        } else if (state.query.layout == DiscoveryLayout.List) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(MarinerSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
            ) {
                listItemsIndexed(
                    items = content.entries,
                    key = { index, entry -> "${entry.dedupeKey}-$index" }
                ) { _, entry ->
                    BrowseEntryRow(
                        entry = entry,
                        onOpenItem = onOpenItem,
                        onOpenShow = onOpenShow
                    )
                }
                item {
                    BrowseFooter(content = content, onLoadMore = onLoadMore)
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = MarinerSpacing.minTouchTarget * 3),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(MarinerSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
            ) {
                itemsIndexed(
                    items = content.entries,
                    key = { index, entry -> "${entry.dedupeKey}-$index" }
                ) { _, entry ->
                    BrowseEntryCard(
                        entry = entry,
                        onOpenItem = onOpenItem,
                        onOpenShow = onOpenShow
                    )
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    BrowseFooter(
                        content = content,
                        onLoadMore = onLoadMore
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryHeader(
    typeLabel: String,
    libraryType: String,
    itemCount: Long,
    isRefreshing: Boolean,
    onRefresh: () -> Unit
) {
    val refreshDescription = stringResource(R.string.browse_refreshDescription)
    val normalizedType = libraryType.trim().lowercase()
    val isTv = normalizedType == "tv" || normalizedType == "show" || normalizedType == "series"
    val countLabel = stringResource(
        if (isTv) R.string.browse_showCount else R.string.common_itemCount,
        itemCount
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MarinerSpacing.lg, vertical = MarinerSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
        ) {
            if (typeLabel.isNotBlank()) {
                Text(
                    text = typeLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = MarinerPalette.PortLight
                )
            }
            Text(
                text = countLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MarinerPalette.OnSurfaceVariant
            )
        }
        MarinerSecondaryButton(
            text = stringResource(R.string.browse_refresh),
            onClick = onRefresh,
            modifier = Modifier.semantics { contentDescription = refreshDescription },
            enabled = !isRefreshing
        )
    }
}

@Composable
private fun EmptyBrowse(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        MarinerMessage(
            title = stringResource(R.string.browse_emptyTitle),
            message = stringResource(R.string.browse_emptyMessage)
        )
    }
}

@Composable
private fun BrowseEntryCard(
    entry: DiscoveryEntryUi,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit
) {
    val separator = stringResource(R.string.common_listSeparator)
    val noArtworkDescription = stringResource(R.string.home_noPosterDescription)
    val subtitle = listOfNotNull(entry.subtitle, entry.metadata)
        .joinToString(separator)
        .takeIf { it.isNotEmpty() }
    val artworkDescription = if (entry.hasArtwork) null else noArtworkDescription
    MarinerMediaCard(
        title = entry.title,
        subtitle = subtitle,
        artworkContentDescription = artworkDescription,
        onClick = {
            when (entry.kind) {
                DiscoveryEntryKind.Show -> onOpenShow(entry.id)
                DiscoveryEntryKind.Item -> onOpenItem(entry.id)
            }
        }
    )
}

@Composable
private fun BrowseEntryRow(
    entry: DiscoveryEntryUi,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit
) {
    val title = entry.title.ifBlank { stringResource(R.string.detail_untitled) }
    DiscoveryActionRow(
        title = title,
        subtitle = entry.subtitle,
        metadata = entry.metadata,
        hasArtwork = entry.hasArtwork,
        openDescription = stringResource(R.string.browse_openDescription, title),
        onClick = {
            when (entry.kind) {
                DiscoveryEntryKind.Show -> onOpenShow(entry.id)
                DiscoveryEntryKind.Item -> onOpenItem(entry.id)
            }
        }
    )
}

@Composable
private fun BrowseFooter(content: BrowseState.Loaded, onLoadMore: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = MarinerSpacing.md),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        when {
            content.loadMoreError != null -> MarinerInlineError(
                message = content.loadMoreError,
                retryText = stringResource(R.string.common_tryAgain),
                onRetry = onLoadMore
            )
            content.hasMore -> MarinerSecondaryButton(
                text = stringResource(
                    if (content.isLoadingMore) {
                        R.string.common_loadingMore
                    } else {
                        R.string.common_loadMore
                    }
                ),
                onClick = onLoadMore,
                modifier = Modifier.fillMaxWidth(),
                enabled = !content.isLoadingMore
            )
            else -> Text(
                text = stringResource(R.string.browse_endOfLibrary),
                style = MaterialTheme.typography.bodySmall,
                color = MarinerPalette.OnSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}
