package blue.mariner.mariner.discovery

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
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed as listItemsIndexed
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import blue.mariner.mariner.R
import blue.mariner.mariner.artwork.ArtworkMediaCard
import blue.mariner.mariner.core.design.MarinerInlineError
import blue.mariner.mariner.core.design.MarinerMessage
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.smartplaylists.SmartPlaylistUiMapper

@Composable
internal fun BrowseLoaded(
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
    val loadingDescription = stringResource(R.string.browse_loadingAccessibility)
    if (state.query.layout == DiscoveryLayout.List) {
        LazyColumn(
            modifier = modifier,
            contentPadding = PaddingValues(MarinerSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            item(key = "browse-header") {
                LibraryHeader(
                    typeLabel = state.typeLabel,
                    libraryType = state.libraryType,
                    itemCount = content.total,
                    isRefreshing = content.isRefreshing,
                    onRefresh = onRefresh
                )
            }
            item(key = "browse-query") {
                DiscoveryQueryBar(
                    filter = state.query.filter,
                    sort = state.query.sort,
                    layout = state.query.layout,
                    mapper = mapper,
                    onOpenFilters = onOpenFilters,
                    onOpenSort = onOpenSort,
                    onLayoutChange = onLayoutChange,
                    onRemoveFilterChip = onRemoveFilterChip,
                    onClearFilters = onClearFilters
                )
            }
            if (content.isRefreshing) {
                item(key = "browse-refreshing") {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(MarinerSpacing.xs)
                            .semantics { contentDescription = loadingDescription },
                        color = MarinerPalette.PortLight,
                        trackColor = MarinerPalette.SurfaceContainerHigh
                    )
                }
            }
            content.refreshError?.let { message ->
                item(key = "browse-refresh-error") {
                    MarinerInlineError(
                        message = message,
                        retryText = stringResource(R.string.common_tryAgain),
                        onRetry = onRefresh
                    )
                }
            }
            if (content.entries.isEmpty()) {
                item(key = "browse-empty") {
                    BrowseEmptyContent(
                        filtered = state.hasActiveFilters,
                        onClearFilters = onClearFilters
                    )
                }
            } else {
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
                item(key = "browse-footer") {
                    BrowseFooter(content = content, onLoadMore = onLoadMore)
                }
            }
        }
    } else {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = MarinerSpacing.minTouchTarget * 3),
            modifier = modifier,
            contentPadding = PaddingValues(MarinerSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            item(key = "browse-header", span = { GridItemSpan(maxLineSpan) }) {
                LibraryHeader(
                    typeLabel = state.typeLabel,
                    libraryType = state.libraryType,
                    itemCount = content.total,
                    isRefreshing = content.isRefreshing,
                    onRefresh = onRefresh
                )
            }
            item(key = "browse-query", span = { GridItemSpan(maxLineSpan) }) {
                DiscoveryQueryBar(
                    filter = state.query.filter,
                    sort = state.query.sort,
                    layout = state.query.layout,
                    mapper = mapper,
                    onOpenFilters = onOpenFilters,
                    onOpenSort = onOpenSort,
                    onLayoutChange = onLayoutChange,
                    onRemoveFilterChip = onRemoveFilterChip,
                    onClearFilters = onClearFilters
                )
            }
            if (content.isRefreshing) {
                item(key = "browse-refreshing", span = { GridItemSpan(maxLineSpan) }) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(MarinerSpacing.xs)
                            .semantics { contentDescription = loadingDescription },
                        color = MarinerPalette.PortLight,
                        trackColor = MarinerPalette.SurfaceContainerHigh
                    )
                }
            }
            content.refreshError?.let { message ->
                item(key = "browse-refresh-error", span = { GridItemSpan(maxLineSpan) }) {
                    MarinerInlineError(
                        message = message,
                        retryText = stringResource(R.string.common_tryAgain),
                        onRetry = onRefresh
                    )
                }
            }
            if (content.entries.isEmpty()) {
                item(key = "browse-empty", span = { GridItemSpan(maxLineSpan) }) {
                    BrowseEmptyContent(
                        filtered = state.hasActiveFilters,
                        onClearFilters = onClearFilters
                    )
                }
            } else {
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
                item(key = "browse-footer", span = { GridItemSpan(maxLineSpan) }) {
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
private fun BrowseEmptyContent(filtered: Boolean, onClearFilters: () -> Unit) {
    if (filtered) {
        MarinerMessage(
            title = stringResource(R.string.browse_noMatchesTitle),
            message = stringResource(R.string.browse_noMatchesMessage),
            actionText = stringResource(R.string.browse_clearFilters),
            onAction = onClearFilters,
            modifier = Modifier.fillMaxWidth()
        )
    } else {
        EmptyBrowse(modifier = Modifier.fillMaxWidth())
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
            .padding(vertical = MarinerSpacing.sm),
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
        modifier = modifier.padding(vertical = MarinerSpacing.lg),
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
    ArtworkMediaCard(
        title = entry.title,
        subtitle = subtitle,
        artworkContentDescription = artworkDescription,
        artworkPath = entry.artworkPath,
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
        artworkPath = entry.artworkPath,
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
