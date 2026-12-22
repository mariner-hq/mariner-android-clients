package blue.mariner.mariner.favorites

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import blue.mariner.mariner.R
import blue.mariner.mariner.artwork.ArtworkMediaCard
import blue.mariner.mariner.core.design.MarinerInlineError
import blue.mariner.mariner.core.design.MarinerMessage
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.discovery.DiscoveryActionRow
import blue.mariner.mariner.discovery.DiscoveryLayout
import blue.mariner.mariner.smartplaylists.SmartPlaylistUiMapper

@Composable
internal fun FavoritesLoadedContent(
    state: FavoritesUiState,
    loaded: FavoritesState.Loaded,
    mapper: SmartPlaylistUiMapper,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenItem: (String) -> Unit,
    onRemove: (String) -> Unit,
    onOpenFilters: () -> Unit,
    onOpenSort: () -> Unit,
    onLayoutChange: (DiscoveryLayout) -> Unit,
    onRemoveFilterChip: (String) -> Unit,
    onClearFilters: () -> Unit,
    modifier: Modifier = Modifier
) {
    val queryHeader: @Composable () -> Unit = {
        FavoritesQueryHeader(
            state = state,
            mapper = mapper,
            onOpenFilters = onOpenFilters,
            onOpenSort = onOpenSort,
            onLayoutChange = onLayoutChange,
            onRemoveFilterChip = onRemoveFilterChip,
            onClearFilters = onClearFilters,
            modifier = Modifier.padding(vertical = MarinerSpacing.sm)
        )
    }
    if (loaded.entries.isEmpty() && !loaded.isRefreshing && loaded.refreshError == null) {
        Column(
            modifier = modifier
                .verticalScroll(rememberScrollState())
                .padding(MarinerSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            queryHeader()
            if (state.hasActiveFilters) {
                MarinerMessage(
                    title = stringResource(R.string.favorites_noMatchesTitle),
                    message = stringResource(R.string.favorites_noMatchesMessage),
                    actionText = stringResource(R.string.browse_clearFilters),
                    onAction = onClearFilters,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(
                        space = MarinerSpacing.md,
                        alignment = Alignment.CenterVertically
                    )
                ) {
                    MarinerMessage(
                        title = stringResource(R.string.favorites_emptyTitle),
                        message = stringResource(R.string.favorites_emptyMessage)
                    )
                    FavoritesRefreshButton(
                        isRefreshing = loaded.isRefreshing,
                        onRefresh = onRefresh
                    )
                }
            }
        }
        return
    }
    if (state.query.layout == DiscoveryLayout.Grid) {
        FavoritesGridContent(
            loaded = loaded,
            busyItemIds = state.busyItemIds,
            itemErrors = state.itemErrors,
            headerContent = queryHeader,
            onRefresh = onRefresh,
            onLoadMore = onLoadMore,
            onOpenItem = onOpenItem,
            onRemove = onRemove,
            modifier = modifier
        )
    } else {
        FavoritesListContent(
            loaded = loaded,
            busyItemIds = state.busyItemIds,
            itemErrors = state.itemErrors,
            headerContent = queryHeader,
            onRefresh = onRefresh,
            onLoadMore = onLoadMore,
            onOpenItem = onOpenItem,
            onRemove = onRemove,
            modifier = modifier
        )
    }
}

@Composable
private fun FavoritesListContent(
    loaded: FavoritesState.Loaded,
    busyItemIds: Set<String>,
    itemErrors: Map<String, String>,
    headerContent: @Composable () -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenItem: (String) -> Unit,
    onRemove: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val separator = stringResource(R.string.common_listSeparator)
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(MarinerSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        item(key = "favorites-query") {
            headerContent()
        }
        item(key = "favorites-count") {
            FavoritesCountHeader(loaded = loaded, onRefresh = onRefresh)
        }
        if (loaded.isRefreshing) {
            item {
                val description = stringResource(R.string.favorites_loadingAccessibility)
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(MarinerSpacing.xs)
                        .semantics { contentDescription = description },
                    color = MarinerPalette.PortLight,
                    trackColor = MarinerPalette.SurfaceContainerHigh
                )
            }
        }
        loaded.refreshError?.let { message ->
            item {
                MarinerInlineError(
                    message = message,
                    retryText = stringResource(R.string.common_tryAgain),
                    onRetry = onRefresh
                )
            }
        }
        items(
            items = loaded.entries,
            key = { "favorite-${it.id}" }
        ) { entry ->
            val subtitle = listOfNotNull(entry.subtitle, entry.metadata)
                .joinToString(separator)
                .takeIf { it.isNotEmpty() }
            val isBusy = busyItemIds.contains(entry.id)
            val displayTitle = entry.title.ifBlank {
                stringResource(R.string.detail_untitled)
            }
            DiscoveryActionRow(
                title = displayTitle,
                subtitle = subtitle,
                hasArtwork = entry.hasArtwork,
                artworkPath = entry.artworkPath,
                openDescription = stringResource(
                    R.string.favorites_openDescription,
                    displayTitle
                ),
                onClick = { onOpenItem(entry.id) },
                actionText = stringResource(
                    if (isBusy) R.string.favorites_removing else R.string.favorites_remove
                ),
                actionDescription = stringResource(
                    R.string.favorites_removeDescription,
                    displayTitle
                ),
                actionEnabled = !isBusy,
                onAction = { onRemove(entry.id) },
                errorMessage = itemErrors[entry.id]
            )
        }
        item {
            FavoritesFooter(loaded = loaded, onLoadMore = onLoadMore)
        }
    }
}

@Composable
private fun FavoritesGridContent(
    loaded: FavoritesState.Loaded,
    busyItemIds: Set<String>,
    itemErrors: Map<String, String>,
    headerContent: @Composable () -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenItem: (String) -> Unit,
    onRemove: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val separator = stringResource(R.string.common_listSeparator)
    val noArtworkDescription = stringResource(R.string.home_noPosterDescription)
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = MarinerSpacing.minTouchTarget * 3),
        modifier = modifier,
        contentPadding = PaddingValues(MarinerSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        item(key = "favorites-query", span = { GridItemSpan(maxLineSpan) }) {
            headerContent()
        }
        item(key = "favorites-count", span = { GridItemSpan(maxLineSpan) }) {
            FavoritesCountHeader(loaded = loaded, onRefresh = onRefresh)
        }
        if (loaded.isRefreshing) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                val description = stringResource(R.string.favorites_loadingAccessibility)
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(MarinerSpacing.xs)
                        .semantics { contentDescription = description },
                    color = MarinerPalette.PortLight,
                    trackColor = MarinerPalette.SurfaceContainerHigh
                )
            }
        }
        loaded.refreshError?.let { message ->
            item(span = { GridItemSpan(maxLineSpan) }) {
                MarinerInlineError(
                    message = message,
                    retryText = stringResource(R.string.common_tryAgain),
                    onRetry = onRefresh
                )
            }
        }
        items(
            items = loaded.entries,
            key = { "favorite-grid-${it.id}" }
        ) { entry ->
            val subtitle = listOfNotNull(entry.subtitle, entry.metadata)
                .joinToString(separator)
                .takeIf { it.isNotEmpty() }
            val isBusy = busyItemIds.contains(entry.id)
            val displayTitle = entry.title.ifBlank {
                stringResource(R.string.detail_untitled)
            }
            val artworkDescription = if (entry.hasArtwork) null else noArtworkDescription
            val removeDescription = stringResource(
                R.string.favorites_removeDescription,
                displayTitle
            )
            Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)) {
                ArtworkMediaCard(
                    title = displayTitle,
                    subtitle = subtitle,
                    artworkContentDescription = artworkDescription,
                    artworkPath = entry.artworkPath,
                    onClick = { onOpenItem(entry.id) }
                )
                MarinerSecondaryButton(
                    text = stringResource(
                        if (isBusy) R.string.favorites_removing else R.string.favorites_remove
                    ),
                    onClick = { onRemove(entry.id) },
                    enabled = !isBusy,
                    destructive = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            contentDescription = removeDescription
                        }
                )
                itemErrors[entry.id]?.let { message ->
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MarinerPalette.Error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            FavoritesFooter(loaded = loaded, onLoadMore = onLoadMore)
        }
    }
}

@Composable
private fun FavoritesCountHeader(loaded: FavoritesState.Loaded, onRefresh: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        Text(
            text = stringResource(R.string.common_itemCount, loaded.total),
            style = MaterialTheme.typography.bodySmall,
            color = MarinerPalette.OnSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        FavoritesRefreshButton(
            isRefreshing = loaded.isRefreshing,
            onRefresh = onRefresh
        )
    }
}

@Composable
private fun FavoritesRefreshButton(isRefreshing: Boolean, onRefresh: () -> Unit) {
    val description = stringResource(R.string.favorites_refreshDescription)
    MarinerSecondaryButton(
        text = stringResource(R.string.favorites_refresh),
        onClick = onRefresh,
        enabled = !isRefreshing,
        modifier = Modifier.semantics { contentDescription = description }
    )
}

@Composable
private fun FavoritesFooter(loaded: FavoritesState.Loaded, onLoadMore: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = MarinerSpacing.md),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        when {
            loaded.loadMoreError != null -> MarinerInlineError(
                message = loaded.loadMoreError,
                retryText = stringResource(R.string.common_tryAgain),
                onRetry = onLoadMore
            )
            loaded.hasMore -> MarinerSecondaryButton(
                text = stringResource(
                    if (loaded.isLoadingMore) {
                        R.string.common_loadingMore
                    } else {
                        R.string.common_loadMore
                    }
                ),
                onClick = onLoadMore,
                modifier = Modifier.fillMaxWidth(),
                enabled = !loaded.isLoadingMore
            )
            else -> Text(
                text = stringResource(R.string.favorites_endOfList),
                style = MaterialTheme.typography.bodySmall,
                color = MarinerPalette.OnSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}
