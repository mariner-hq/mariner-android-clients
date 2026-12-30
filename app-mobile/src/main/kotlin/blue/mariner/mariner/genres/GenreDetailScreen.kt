package blue.mariner.mariner.genres

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerInlineError
import blue.mariner.mariner.core.design.MarinerMessage
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTopBar
import blue.mariner.mariner.discovery.BrowseLayoutMetrics
import blue.mariner.mariner.discovery.BrowsePosterCard
import blue.mariner.mariner.discovery.DiscoveryMediaRow
import blue.mariner.mariner.discovery.ListingError
import blue.mariner.mariner.discovery.ListingFooter
import blue.mariner.mariner.discovery.ListingLoading
import blue.mariner.mariner.discovery.dedupeKey
import blue.mariner.mariner.discovery.openEntry

@Composable
fun GenreDetailRoute(
    genreId: String,
    name: String,
    onBack: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    viewModel: GenreDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(genreId, name) { viewModel.load(genreId, name) }
    GenreDetailScreen(
        state = state,
        fallbackTitle = name,
        onBack = onBack,
        onRetry = viewModel::retry,
        onRefresh = viewModel::refresh,
        onLoadMore = viewModel::loadMore,
        onOpenItem = onOpenItem,
        onOpenShow = onOpenShow
    )
}

@Composable
fun GenreDetailScreen(
    state: GenreDetailUiState,
    fallbackTitle: String,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val title = state.title.ifBlank { fallbackTitle }.ifBlank {
        stringResource(R.string.genres_title)
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        MarinerTopBar(
            title = title,
            backContentDescription = stringResource(R.string.common_back),
            onBack = onBack
        )
        when (val content = state.state) {
            GenreDetailState.Loading -> ListingLoading(
                label = stringResource(R.string.genres_detailLoading),
                description = stringResource(R.string.genres_detailLoadingAccessibility),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is GenreDetailState.Error -> ListingError(
                title = stringResource(R.string.genres_detailCouldNotLoad),
                message = content.message,
                onRetry = onRetry,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is GenreDetailState.Loaded -> GenreDetailLoaded(
                loaded = content,
                onRefresh = onRefresh,
                onLoadMore = onLoadMore,
                onOpenItem = onOpenItem,
                onOpenShow = onOpenShow,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
}

@Composable
private fun GenreDetailLoaded(
    loaded: GenreDetailState.Loaded,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val largeText = BrowseLayoutMetrics.usesAccessibleLayout(LocalDensity.current.fontScale)
    GenreGrid(modifier) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                itemVerticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                Text(
                    text = loaded.genre?.itemCountLabel
                        ?: stringResource(R.string.genres_itemCount, loaded.total),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.OnSurfaceVariant
                )
                val description = stringResource(R.string.genres_detailRefreshDescription)
                MarinerSecondaryButton(
                    text = stringResource(R.string.genres_detailRefresh),
                    onClick = onRefresh,
                    enabled = !loaded.isRefreshing,
                    modifier = Modifier.semantics { contentDescription = description }
                )
            }
        }
        if (loaded.isRefreshing) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                val description = stringResource(R.string.genres_detailLoadingAccessibility)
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
        if (loaded.entries.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                MarinerMessage(
                    title = stringResource(R.string.genres_detailEmptyTitle),
                    message = stringResource(R.string.genres_detailEmptyMessage)
                )
            }
        } else {
            items(
                items = loaded.entries,
                key = { it.dedupeKey }
            ) { entry ->
                if (largeText) {
                    DiscoveryMediaRow(entry, R.string.genres_openDescription) {
                        openEntry(entry, onOpenItem, onOpenShow)
                    }
                } else {
                    BrowsePosterCard(
                        entry,
                        BrowseLayoutMetrics.POSTER_ASPECT_RATIO,
                        onOpenItem,
                        onOpenShow
                    )
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            ListingFooter(
                hasMore = loaded.hasMore,
                isLoadingMore = loaded.isLoadingMore,
                loadMoreError = loaded.loadMoreError,
                endLabel = stringResource(R.string.genres_detailEndOfList),
                onLoadMore = onLoadMore
            )
        }
    }
}
