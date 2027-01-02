package blue.mariner.mariner.discovery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed as listItemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.zIndex
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerMessage
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.playback.MusicQueue
import blue.mariner.mariner.smartplaylists.SmartPlaylistUiMapper

@Composable
internal fun BrowseLoaded(
    state: BrowseUiState,
    content: BrowseState.Loaded,
    mapper: SmartPlaylistUiMapper,
    libraryTitle: String,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    onOpenFilters: () -> Unit,
    onOpenSort: () -> Unit,
    onLayoutChange: (DiscoveryLayout) -> Unit,
    onRemoveFilterChip: (String) -> Unit,
    onClearFilters: () -> Unit,
    modifier: Modifier = Modifier,
    onPlayMusic: ((MusicQueue) -> Unit)? = null
) {
    val loadingDescription = stringResource(R.string.browse_loadingAccessibility)
    val normalizedType = state.libraryType.trim().lowercase()
    val isTv = normalizedType == "tv" || normalizedType == "show" || normalizedType == "series"
    val countLabel = stringResource(
        if (isTv) R.string.browse_showCount else R.string.common_itemCount,
        content.total
    )
    val aspectRatio = BrowseLayoutMetrics.posterAspectRatio(state.libraryType)
    val gridState = rememberLazyGridState()
    val listState = rememberLazyListState()
    ListingPagination(content.canAutoAppend, content.nextOffset, onLoadMore) {
        if (state.query.layout == DiscoveryLayout.List) {
            listState.footerAnchor()
        } else {
            gridState.footerAnchor()
        }
    }
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val fontScale = LocalDensity.current.fontScale
        val horizontalPadding = BrowseLayoutMetrics.horizontalPadding(maxWidth)
        val gap = BrowseLayoutMetrics.gridGap(maxWidth)
        val columns = BrowseLayoutMetrics.posterColumns(
            viewportWidth = maxWidth,
            horizontalPadding = horizontalPadding,
            gap = gap,
            fontScale = fontScale
        )
        val accessibleCards = BrowseLayoutMetrics.usesAccessibleLayout(fontScale)
        val contentPadding = PaddingValues(
            start = horizontalPadding,
            end = horizontalPadding,
            top = MarinerSpacing.xs,
            bottom = MarinerSpacing.xxl
        )
        Column(modifier = Modifier.fillMaxSize()) {
            BrowseHeader(
                title = libraryTitle,
                typeLabel = state.typeLabel,
                countLabel = countLabel,
                isRefreshing = content.isRefreshing,
                onBack = onBack,
                onRefresh = onRefresh,
                query = state.query,
                mapper = mapper,
                onOpenFilters = onOpenFilters,
                onOpenSort = onOpenSort,
                onLayoutChange = onLayoutChange,
                onRemoveFilterChip = onRemoveFilterChip,
                onClearFilters = onClearFilters,
                horizontalPadding = horizontalPadding,
                modifier = Modifier.fillMaxWidth()
            )
            if (content.isRefreshing || content.refreshError != null) {
                BrowseRefreshFeedback(
                    isRefreshing = content.isRefreshing,
                    refreshError = content.refreshError,
                    onRefresh = onRefresh,
                    loadingDescription = loadingDescription,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = horizontalPadding,
                            end = horizontalPadding,
                            top = MarinerSpacing.xs / 2f,
                            bottom = MarinerSpacing.xs / 2f
                        )
                )
            }
            // Android subtracts overlapping card touch bounds from lower siblings
            // even when the lazy viewport clips the artwork. Keep pinned controls
            // above the scroll region in the accessibility hit-test order.
            Box(modifier = Modifier.fillMaxWidth().weight(1f).zIndex(-1f)) {
                if (state.query.layout == DiscoveryLayout.List) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("browse-list"),
                        contentPadding = contentPadding,
                        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
                    ) {
                        if (onPlayMusic != null && content.musicTracks.isNotEmpty()) {
                            item(key = "music-queue") {
                                BrowseMusicQueue(content.musicTracks, onPlayMusic)
                            }
                        }
                        if (content.entries.isEmpty()) {
                            item(key = "browse-empty") {
                                BrowseEmptyContent(
                                    filtered = state.hasActiveFilters,
                                    onClearFilters = onClearFilters,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        } else {
                            listItemsIndexed(
                                items = content.entries,
                                key = { index, entry -> "${entry.dedupeKey}-$index" }
                            ) { _, entry ->
                                DiscoveryMediaRow(
                                    entry = entry,
                                    openDescription = R.string.browse_openDescription,
                                    modifier = Modifier.testTag("browse-list-row"),
                                    aspectRatio = aspectRatio,
                                    onClick = { openEntry(entry, onOpenItem, onOpenShow) }
                                )
                            }
                        }
                        if (content.entries.isNotEmpty() || content.hasMore) {
                            item(key = "browse-footer") {
                                BrowseFooter(content = content, onLoadMore = onLoadMore)
                            }
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(columns),
                        state = gridState,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("browse-grid"),
                        contentPadding = contentPadding,
                        verticalArrangement = Arrangement.spacedBy(
                            if (accessibleCards) MarinerSpacing.md else gap
                        ),
                        horizontalArrangement = Arrangement.spacedBy(gap)
                    ) {
                        if (onPlayMusic != null && content.musicTracks.isNotEmpty()) {
                            item(key = "music-queue", span = { GridItemSpan(maxLineSpan) }) {
                                BrowseMusicQueue(content.musicTracks, onPlayMusic)
                            }
                        }
                        if (content.entries.isEmpty()) {
                            item(key = "browse-empty", span = { GridItemSpan(maxLineSpan) }) {
                                BrowseEmptyContent(
                                    filtered = state.hasActiveFilters,
                                    onClearFilters = onClearFilters,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        } else {
                            itemsIndexed(
                                items = content.entries,
                                key = { index, entry -> "${entry.dedupeKey}-$index" }
                            ) { _, entry ->
                                if (accessibleCards) {
                                    BrowseAccessibleCard(
                                        entry = entry,
                                        aspectRatio = aspectRatio,
                                        onOpenItem = onOpenItem,
                                        onOpenShow = onOpenShow
                                    )
                                } else {
                                    BrowsePosterCard(
                                        entry = entry,
                                        aspectRatio = aspectRatio,
                                        onOpenItem = onOpenItem,
                                        onOpenShow = onOpenShow
                                    )
                                }
                            }
                        }
                        if (content.entries.isNotEmpty() || content.hasMore) {
                            item(
                                key = "browse-footer",
                                span = { GridItemSpan(maxLineSpan) }
                            ) {
                                BrowseFooter(content = content, onLoadMore = onLoadMore)
                            }
                        }
                    }
                }
            }
            content.loadMoreError?.let { message ->
                val genericMessage = stringResource(R.string.browse_loadMoreFailed)
                val visibleMessage = if (message == genericMessage) {
                    stringResource(R.string.browse_loadMoreFailedCompact)
                } else {
                    message
                }
                BrowseRecoveryBar(
                    visibleMessage = visibleMessage,
                    accessibilityMessage = message,
                    retryText = stringResource(R.string.common_tryAgain),
                    retryActionDescription = stringResource(R.string.browse_retryLoadMore),
                    onRetry = onLoadMore,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = horizontalPadding,
                            end = horizontalPadding,
                            top = MarinerSpacing.xs / 2f,
                            bottom = MarinerSpacing.xs / 2f
                        )
                        .testTag("browse-load-more-error"),
                    retryModifier = Modifier.testTag("browse-retry-load-more")
                )
            }
        }
    }
}

@Composable
private fun BrowseRefreshFeedback(
    isRefreshing: Boolean,
    refreshError: String?,
    onRefresh: () -> Unit,
    loadingDescription: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.testTag("browse-refresh-feedback"),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        if (isRefreshing) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(MarinerSpacing.xs)
                    .semantics {
                        contentDescription = loadingDescription
                        liveRegion = LiveRegionMode.Polite
                    },
                color = MarinerPalette.PortLight,
                trackColor = MarinerPalette.SurfaceContainerHigh
            )
        }
        refreshError?.let { message ->
            val genericMessage = stringResource(R.string.browse_refreshFailed)
            val visibleMessage = if (message == genericMessage) {
                stringResource(R.string.browse_refreshFailedCompact)
            } else {
                message
            }
            BrowseRecoveryBar(
                visibleMessage = visibleMessage,
                accessibilityMessage = message,
                retryText = stringResource(R.string.common_tryAgain),
                retryActionDescription = stringResource(R.string.browse_retryRefresh),
                onRetry = onRefresh,
                modifier = Modifier.testTag("browse-refresh-error"),
                retryModifier = Modifier.testTag("browse-retry-refresh")
            )
        }
    }
}

@Composable
private fun BrowseEmptyContent(
    filtered: Boolean,
    onClearFilters: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (filtered) {
        MarinerMessage(
            title = stringResource(R.string.browse_noMatchesTitle),
            message = stringResource(R.string.browse_noMatchesMessage),
            actionText = stringResource(R.string.browse_clearFilters),
            onAction = onClearFilters,
            modifier = modifier
        )
    } else {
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
}

@Composable
private fun BrowseFooter(content: BrowseState.Loaded, onLoadMore: () -> Unit) {
    // The pinned retry replaces the button's touch target. Keep the footer's
    // key, row gap and padding so the lazy layout cannot clamp the last page up.
    val padding = MarinerSpacing.md
    if (content.loadMoreError != null) {
        Spacer(Modifier.height(padding * 2))
        return
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = padding),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        when {
            content.hasMore -> TextButton(
                onClick = onLoadMore,
                modifier = Modifier
                    .heightIn(min = MarinerSpacing.minTouchTarget)
                    .testTag("browse-load-more"),
                enabled = !content.isLoadingMore && !content.isRefreshing,
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MarinerPalette.PortLight,
                    disabledContentColor = MarinerPalette.TextMuted
                ),
                contentPadding = PaddingValues(
                    horizontal = MarinerSpacing.lg,
                    vertical = MarinerSpacing.xs
                )
            ) {
                Text(
                    text = stringResource(
                        if (content.isLoadingMore) {
                            R.string.common_loadingMore
                        } else {
                            R.string.common_loadMore
                        }
                    ),
                    style = MaterialTheme.typography.labelLarge
                )
            }
            else -> Text(
                text = stringResource(R.string.browse_endOfLibrary),
                style = MaterialTheme.typography.bodySmall,
                color = MarinerPalette.OnSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}
