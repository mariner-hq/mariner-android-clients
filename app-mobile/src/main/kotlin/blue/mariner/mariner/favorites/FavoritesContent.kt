package blue.mariner.mariner.favorites

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerInlineError
import blue.mariner.mariner.core.design.MarinerMessage
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.discovery.BrowseAccessibleCard
import blue.mariner.mariner.discovery.BrowseLayoutMetrics
import blue.mariner.mariner.discovery.BrowsePosterCard
import blue.mariner.mariner.discovery.BrowseState
import blue.mariner.mariner.discovery.DiscoveryLayout
import blue.mariner.mariner.discovery.DiscoveryMediaRow
import blue.mariner.mariner.discovery.ListingFooter
import blue.mariner.mariner.discovery.ListingPagination
import blue.mariner.mariner.discovery.canAutoAppend
import blue.mariner.mariner.discovery.entryTitle
import blue.mariner.mariner.discovery.footerAnchor
import blue.mariner.mariner.discovery.mediaColumns
import blue.mariner.mariner.smartplaylists.SmartPlaylistUiMapper

@Composable
internal fun FavoritesLoadedContent(
    state: FavoritesUiState,
    loaded: BrowseState.Loaded,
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
            onClearFilters = onClearFilters
        )
    }
    if (loaded.entries.isEmpty() &&
        !loaded.hasMore &&
        !loaded.isRefreshing &&
        loaded.refreshError == null
    ) {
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
    // Keep the selected grid preference while giving enlarged titles a full row.
    val layout = state.query.layout
    val largeText = BrowseLayoutMetrics.usesAccessibleLayout(LocalDensity.current.fontScale)
    val columns = if (largeText) DiscoveryLayout.List.mediaColumns() else layout.mediaColumns()
    val grid = rememberLazyGridState()
    ListingPagination(loaded.canAutoAppend, loaded.nextOffset, onLoadMore, grid::footerAnchor)
    LazyVerticalGrid(
        state = grid,
        columns = columns,
        modifier = modifier,
        contentPadding = PaddingValues(
            horizontal = MarinerSpacing.lg,
            vertical = MarinerSpacing.sm
        ),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        item(key = "favorites-query", span = { GridItemSpan(maxLineSpan) }) {
            queryHeader()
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
            key = { "favorite-${it.id}" }
        ) { entry ->
            val remove: @Composable () -> Unit = {
                FavoriteRemoval(
                    title = entryTitle(entry),
                    busy = entry.id in state.busyItemIds,
                    onRemove = { onRemove(entry.id) }
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)) {
                when {
                    layout == DiscoveryLayout.List && !largeText -> Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DiscoveryMediaRow(
                            entry,
                            R.string.favorites_openDescription,
                            modifier = Modifier.weight(1f)
                        ) { onOpenItem(entry.id) }
                        remove()
                    }
                    layout == DiscoveryLayout.List -> DiscoveryMediaRow(
                        entry,
                        R.string.favorites_openDescription
                    ) { onOpenItem(entry.id) }
                    largeText -> BrowseAccessibleCard(
                        entry,
                        BrowseLayoutMetrics.POSTER_ASPECT_RATIO,
                        onOpenItem = onOpenItem,
                        onOpenShow = onOpenItem
                    )
                    else -> BrowsePosterCard(
                        entry,
                        BrowseLayoutMetrics.POSTER_ASPECT_RATIO,
                        onOpenItem = onOpenItem,
                        onOpenShow = onOpenItem
                    )
                }
                if (largeText || layout == DiscoveryLayout.Grid) remove()
                state.itemErrors[entry.id]?.takeIf(String::isNotBlank)?.let { message ->
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MarinerPalette.Error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            ListingFooter(
                hasMore = loaded.hasMore,
                isLoadingMore = loaded.isLoadingMore,
                isRefreshing = loaded.isRefreshing,
                loadMoreError = loaded.loadMoreError,
                endLabel = stringResource(R.string.favorites_endOfList),
                onLoadMore = onLoadMore
            )
        }
    }
}

@Composable
private fun FavoriteRemoval(title: String, busy: Boolean, onRemove: () -> Unit) {
    val description = stringResource(R.string.favorites_removeDescription, title)
    val label = stringResource(if (busy) R.string.favorites_removing else R.string.favorites_remove)
    TextButton(
        onClick = onRemove,
        enabled = !busy,
        modifier = Modifier
            .heightIn(min = MarinerSpacing.minTouchTarget)
            .semantics {
                contentDescription = description
                if (busy) stateDescription = label
            }
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (busy) MarinerPalette.TextMuted else MarinerPalette.Error
        )
    }
}

@Composable
private fun FavoritesCountHeader(loaded: BrowseState.Loaded, onRefresh: () -> Unit) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = stringResource(R.string.common_itemCount, loaded.total),
            style = MaterialTheme.typography.bodyMedium,
            color = MarinerPalette.OnSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterVertically)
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
