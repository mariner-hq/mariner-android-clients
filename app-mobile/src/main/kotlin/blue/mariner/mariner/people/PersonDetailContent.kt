package blue.mariner.mariner.people

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import blue.mariner.mariner.R
import blue.mariner.mariner.artwork.ArtworkMediaCard
import blue.mariner.mariner.core.design.MarinerInlineError
import blue.mariner.mariner.core.design.MarinerLoading
import blue.mariner.mariner.core.design.MarinerMessage
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.discovery.DiscoveryActionRow
import blue.mariner.mariner.discovery.DiscoveryEntryKind
import blue.mariner.mariner.discovery.DiscoveryEntryUi
import blue.mariner.mariner.discovery.DiscoveryLayout
import blue.mariner.mariner.discovery.DiscoveryQueryBar
import blue.mariner.mariner.discovery.initialsFor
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
    val separator = stringResource(R.string.common_listSeparator)
    val person = (state.person as? PersonRecordState.Loaded)?.person
    val isGrid = state.query.layout == DiscoveryLayout.Grid
    val columns = if (isGrid) {
        GridCells.Adaptive(minSize = MarinerSpacing.minTouchTarget * 3)
    } else {
        GridCells.Fixed(1)
    }
    LazyVerticalGrid(
        columns = columns,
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
            PersonCreditsState.Loading -> item(span = { GridItemSpan(maxLineSpan) }) {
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
            is PersonCreditsState.Error -> item(span = { GridItemSpan(maxLineSpan) }) {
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
            is PersonCreditsState.Loaded -> {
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
                } else if (isGrid) {
                    items(
                        items = credits.entries,
                        key = { "${it.kind.name}-${it.id}" }
                    ) { entry ->
                        val subtitle = listOfNotNull(entry.subtitle, entry.metadata)
                            .joinToString(separator)
                            .takeIf { it.isNotEmpty() }
                        val title = entry.title.ifBlank {
                            stringResource(R.string.detail_untitled)
                        }
                        ArtworkMediaCard(
                            title = title,
                            subtitle = subtitle,
                            artworkContentDescription = if (entry.hasArtwork) {
                                null
                            } else {
                                stringResource(R.string.home_noPosterDescription)
                            },
                            artworkPath = entry.artworkPath,
                            onClick = { openEntry(entry, onOpenItem, onOpenShow) }
                        )
                    }
                } else {
                    credits.entries.forEach { entry ->
                        item(
                            span = { GridItemSpan(maxLineSpan) },
                            key = "list-${entry.kind.name}-${entry.id}"
                        ) {
                            PersonCreditRow(
                                entry = entry,
                                separator = separator,
                                onOpenItem = onOpenItem,
                                onOpenShow = onOpenShow
                            )
                        }
                    }
                }
                if (credits.entries.isNotEmpty() ||
                    credits.loadMoreError != null ||
                    credits.hasMore
                ) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        PersonCreditsFooter(
                            loaded = credits,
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
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PersonInitialsAvatar(
            initials = person?.initials ?: initialsFor(displayName),
            large = true,
            headshotPath = person?.headshotPath
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
        ) {
            Text(
                text = displayName,
                style = MaterialTheme.typography.titleLarge,
                color = MarinerPalette.TextFoam
            )
            person?.let { loaded ->
                Text(
                    text = loaded.creditCountLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun PersonCreditRow(
    entry: DiscoveryEntryUi,
    separator: String,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit
) {
    val subtitle = listOfNotNull(entry.subtitle, entry.metadata)
        .joinToString(separator)
        .takeIf { it.isNotEmpty() }
    val title = entry.title.ifBlank { stringResource(R.string.detail_untitled) }
    DiscoveryActionRow(
        title = title,
        subtitle = subtitle,
        hasArtwork = entry.hasArtwork,
        artworkPath = entry.artworkPath,
        openDescription = stringResource(R.string.people_openDescription, title),
        onClick = { openEntry(entry, onOpenItem, onOpenShow) }
    )
}

private fun openEntry(
    entry: DiscoveryEntryUi,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit
) {
    when (entry.kind) {
        DiscoveryEntryKind.Item -> onOpenItem(entry.id)
        DiscoveryEntryKind.Show -> onOpenShow(entry.id)
    }
}

@Composable
private fun PersonCreditsFooter(loaded: PersonCreditsState.Loaded, onLoadMore: () -> Unit) {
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
                text = stringResource(R.string.people_detailEndOfList),
                style = MaterialTheme.typography.bodySmall,
                color = MarinerPalette.OnSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}
