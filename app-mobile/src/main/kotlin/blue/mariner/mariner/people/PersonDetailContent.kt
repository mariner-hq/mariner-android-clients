package blue.mariner.mariner.people

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerInlineError
import blue.mariner.mariner.core.design.MarinerLoading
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
import blue.mariner.mariner.discovery.DiscoveryQueryBar
import blue.mariner.mariner.discovery.ListingFooter
import blue.mariner.mariner.discovery.ListingPagination
import blue.mariner.mariner.discovery.canAutoAppend
import blue.mariner.mariner.discovery.dedupeKey
import blue.mariner.mariner.discovery.footerAnchor
import blue.mariner.mariner.discovery.initialsFor
import blue.mariner.mariner.discovery.mediaColumns
import blue.mariner.mariner.discovery.openEntry
import blue.mariner.mariner.smartplaylists.SmartPlaylistUiMapper

@Composable
internal fun PersonDetailContent(
    state: PersonDetailUiState,
    displayName: String,
    mapper: SmartPlaylistUiMapper,
    onRetryPerson: () -> Unit,
    onRetryCredits: () -> Unit,
    onLoadMoreCredits: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    onOpenFilters: () -> Unit,
    onOpenSort: () -> Unit,
    onLayoutChange: (DiscoveryLayout) -> Unit,
    onRemoveFilterChip: (String) -> Unit,
    onClearFilters: () -> Unit,
    onResetQuery: () -> Unit,
    modifier: Modifier = Modifier
) {
    val person = (state.person as? PersonRecordState.Loaded)?.person
    val layout = state.query.layout
    val accessibleGrid = layout == DiscoveryLayout.Grid &&
        BrowseLayoutMetrics.usesAccessibleLayout(LocalDensity.current.fontScale)
    val grid = rememberLazyGridState()
    (state.credits as? BrowseState.Loaded)?.let {
        ListingPagination(it.canAutoAppend, it.nextOffset, onLoadMoreCredits, grid::footerAnchor)
    }
    LazyVerticalGrid(
        state = grid,
        columns = if (accessibleGrid) GridCells.Fixed(1) else layout.mediaColumns(),
        modifier = modifier,
        contentPadding = PaddingValues(MarinerSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            PersonHeader(person = person, displayName = displayName)
        }
        (state.person as? PersonRecordState.Error)?.let { error ->
            item(span = { GridItemSpan(maxLineSpan) }) {
                MarinerInlineError(
                    message = error.message.ifBlank {
                        stringResource(R.string.people_detailPersonLoadFailed)
                    },
                    retryText = stringResource(R.string.common_tryAgain),
                    onRetry = onRetryPerson
                )
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text(
                text = stringResource(R.string.people_detailCreditsTitle),
                style = MaterialTheme.typography.titleLarge,
                color = MarinerPalette.OnSurface,
                modifier = Modifier.semantics { heading() }
            )
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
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
        when (val credits = state.credits) {
            BrowseState.Loading -> item(span = { GridItemSpan(maxLineSpan) }) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(MarinerSpacing.md),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    MarinerLoading(
                        contentDescription = stringResource(
                            R.string.people_detailLoadingAccessibility
                        )
                    )
                    Text(
                        text = stringResource(R.string.people_detailLoading),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MarinerPalette.OnSurfaceVariant
                    )
                }
            }
            is BrowseState.Error -> item(span = { GridItemSpan(maxLineSpan) }) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
                ) {
                    Text(
                        text = stringResource(R.string.people_detailCreditsCouldNotLoad),
                        style = MaterialTheme.typography.titleMedium,
                        color = MarinerPalette.OnSurface
                    )
                    MarinerInlineError(
                        message = credits.message,
                        retryText = stringResource(R.string.people_detailCreditsRetry),
                        onRetry = onRetryCredits
                    )
                    if (state.query.needsQueryRecovery) {
                        MarinerSecondaryButton(
                            text = stringResource(R.string.browse_clearFilters),
                            onClick = onResetQuery,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
            is BrowseState.Loaded -> {
                credits.refreshError?.let { message ->
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        MarinerInlineError(
                            message = message,
                            retryText = stringResource(R.string.people_detailCreditsRetry),
                            onRetry = onRetryCredits
                        )
                    }
                }
                if (credits.entries.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        if (state.hasCreditFilters) {
                            MarinerMessage(
                                title = stringResource(R.string.people_detailNoMatchesTitle),
                                message = stringResource(R.string.people_detailNoMatchesMessage),
                                actionText = stringResource(R.string.browse_clearFilters),
                                onAction = onClearFilters
                            )
                        } else {
                            MarinerMessage(
                                title = stringResource(R.string.people_detailNoCreditsTitle),
                                message = stringResource(R.string.people_detailNoCreditsMessage)
                            )
                        }
                    }
                } else {
                    items(
                        items = credits.entries,
                        key = { it.dedupeKey }
                    ) { entry ->
                        if (accessibleGrid) {
                            BrowseAccessibleCard(
                                entry = entry,
                                aspectRatio = BrowseLayoutMetrics.POSTER_ASPECT_RATIO,
                                onOpenItem = onOpenItem,
                                onOpenShow = onOpenShow
                            )
                        } else if (layout == DiscoveryLayout.Grid) {
                            BrowsePosterCard(
                                entry,
                                BrowseLayoutMetrics.POSTER_ASPECT_RATIO,
                                onOpenItem,
                                onOpenShow
                            )
                        } else {
                            DiscoveryMediaRow(entry, R.string.people_openDescription) {
                                openEntry(entry, onOpenItem, onOpenShow)
                            }
                        }
                    }
                }
                if (credits.entries.isNotEmpty() ||
                    credits.loadMoreError != null ||
                    credits.hasMore
                ) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        ListingFooter(
                            hasMore = credits.hasMore,
                            isLoadingMore = credits.isLoadingMore,
                            isRefreshing = credits.isRefreshing,
                            loadMoreError = credits.loadMoreError,
                            endLabel = stringResource(R.string.people_detailEndOfList),
                            onLoadMore = onLoadMoreCredits
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PersonHeader(person: PeopleItemUi?, displayName: String) {
    val largeText = BrowseLayoutMetrics.usesAccessibleLayout(LocalDensity.current.fontScale)
    FlowRow(
        maxItemsInEachRow = if (largeText) 1 else 2,
        itemVerticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        PersonInitialsAvatar(
            initials = person?.initials ?: initialsFor(displayName),
            large = true,
            headshotPath = person?.headshotPath
        )
        Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)) {
            Text(
                text = displayName,
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineMedium,
                color = MarinerPalette.TextFoam
            )
            person?.let { loaded ->
                Text(
                    text = loaded.creditCountLabel,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
        }
    }
}
