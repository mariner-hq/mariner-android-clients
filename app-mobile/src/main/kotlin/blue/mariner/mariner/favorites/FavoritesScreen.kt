package blue.mariner.mariner.favorites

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import blue.mariner.mariner.core.design.MarinerLoading
import blue.mariner.mariner.core.design.MarinerMessage
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTopBar
import blue.mariner.mariner.discovery.DiscoveryActionRow

@Composable
fun FavoritesRoute(
    onBack: () -> Unit,
    onOpenItem: (String) -> Unit,
    viewModel: FavoritesViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.load() }
    FavoritesScreen(
        state = state,
        onBack = onBack,
        onRetry = viewModel::retry,
        onRefresh = viewModel::refresh,
        onLoadMore = viewModel::loadMore,
        onOpenItem = onOpenItem,
        onRemove = viewModel::removeFavorite
    )
}

@Composable
fun FavoritesScreen(
    state: FavoritesUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenItem: (String) -> Unit,
    onRemove: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        MarinerTopBar(
            title = stringResource(R.string.favorites_title),
            backContentDescription = stringResource(R.string.common_back),
            onBack = onBack
        )
        when (val content = state.state) {
            FavoritesState.Loading -> FavoritesLoading(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is FavoritesState.Error -> FavoritesError(
                message = content.message,
                onRetry = onRetry,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is FavoritesState.Loaded -> FavoritesLoaded(
                loaded = content,
                busyItemIds = state.busyItemIds,
                itemErrors = state.itemErrors,
                onRefresh = onRefresh,
                onLoadMore = onLoadMore,
                onOpenItem = onOpenItem,
                onRemove = onRemove,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
}

@Composable
private fun FavoritesLoading(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(
            space = MarinerSpacing.md,
            alignment = Alignment.CenterVertically
        )
    ) {
        MarinerLoading(contentDescription = stringResource(R.string.favorites_loadingAccessibility))
        Text(
            text = stringResource(R.string.favorites_loading),
            style = MaterialTheme.typography.bodyLarge,
            color = MarinerPalette.OnSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun FavoritesError(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        MarinerMessage(
            title = stringResource(R.string.favorites_couldNotLoad),
            message = message,
            actionText = stringResource(R.string.common_tryAgain),
            onAction = onRetry
        )
    }
}

@Composable
private fun FavoritesLoaded(
    loaded: FavoritesState.Loaded,
    busyItemIds: Set<String>,
    itemErrors: Map<String, String>,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenItem: (String) -> Unit,
    onRemove: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (loaded.entries.isEmpty() && !loaded.isRefreshing && loaded.refreshError == null) {
        Column(
            modifier = modifier
                .verticalScroll(rememberScrollState())
                .padding(MarinerSpacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            MarinerMessage(
                title = stringResource(R.string.favorites_emptyTitle),
                message = stringResource(R.string.favorites_emptyMessage)
            )
            FavoritesRefreshButton(isRefreshing = loaded.isRefreshing, onRefresh = onRefresh)
        }
        return
    }
    val separator = stringResource(R.string.common_listSeparator)
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(MarinerSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        item {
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
        if (loaded.entries.isEmpty()) {
            item {
                MarinerMessage(
                    title = stringResource(R.string.favorites_emptyTitle),
                    message = stringResource(R.string.favorites_emptyMessage)
                )
            }
        } else {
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
                FavoritesFooter(
                    loaded = loaded,
                    onLoadMore = onLoadMore
                )
            }
        }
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
