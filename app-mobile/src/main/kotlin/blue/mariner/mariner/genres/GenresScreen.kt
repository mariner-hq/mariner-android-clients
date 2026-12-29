package blue.mariner.mariner.genres

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import blue.mariner.mariner.discovery.DirectoryGrid
import blue.mariner.mariner.discovery.DiscoveryActionRow
import blue.mariner.mariner.discovery.ListingError
import blue.mariner.mariner.discovery.ListingLoading

@Composable
fun GenresRoute(
    onBack: () -> Unit,
    onOpenGenre: (String, String) -> Unit,
    viewModel: GenresViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.load() }
    GenresScreen(
        state = state,
        onBack = onBack,
        onRetry = viewModel::retry,
        onRefresh = viewModel::refresh,
        onOpenGenre = onOpenGenre
    )
}

@Composable
fun GenresScreen(
    state: GenresUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onRefresh: () -> Unit,
    onOpenGenre: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        MarinerTopBar(
            title = stringResource(R.string.genres_title),
            backContentDescription = stringResource(R.string.common_back),
            onBack = onBack
        )
        when (val content = state.state) {
            GenresState.Loading -> ListingLoading(
                label = stringResource(R.string.genres_loading),
                description = stringResource(R.string.genres_loadingAccessibility),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is GenresState.Error -> ListingError(
                title = stringResource(R.string.genres_couldNotLoad),
                message = content.message,
                onRetry = onRetry,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is GenresState.Loaded -> GenresLoaded(
                loaded = content,
                onRefresh = onRefresh,
                onOpenGenre = onOpenGenre,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
}

@Composable
private fun GenresLoaded(
    loaded: GenresState.Loaded,
    onRefresh: () -> Unit,
    onOpenGenre: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (loaded.genres.isEmpty() && !loaded.isRefreshing && loaded.refreshError == null) {
        Column(
            modifier = modifier
                .verticalScroll(rememberScrollState())
                .padding(MarinerSpacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(
                space = MarinerSpacing.md,
                alignment = Alignment.CenterVertically
            )
        ) {
            MarinerMessage(
                title = stringResource(R.string.genres_emptyTitle),
                message = stringResource(R.string.genres_emptyMessage)
            )
            GenresRefreshButton(isRefreshing = loaded.isRefreshing, onRefresh = onRefresh)
        }
        return
    }
    DirectoryGrid(modifier) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End
            ) {
                GenresRefreshButton(isRefreshing = loaded.isRefreshing, onRefresh = onRefresh)
            }
        }
        if (loaded.isRefreshing) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                val description = stringResource(R.string.genres_loadingAccessibility)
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
        if (loaded.genres.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                MarinerMessage(
                    title = stringResource(R.string.genres_emptyTitle),
                    message = stringResource(R.string.genres_emptyMessage)
                )
            }
        } else {
            items(
                items = loaded.genres,
                key = { "genre-${it.id}" }
            ) { genre ->
                DiscoveryActionRow(
                    title = genre.label,
                    metadata = genre.itemCountLabel,
                    hasArtwork = genre.hasArtwork,
                    artworkPath = genre.imagePath,
                    rowDescription = stringResource(
                        R.string.genres_rowDescription,
                        genre.label,
                        genre.itemCountLabel
                    ),
                    openDescription = stringResource(
                        R.string.genres_openDescription,
                        genre.label
                    ),
                    onClick = { onOpenGenre(genre.id, genre.label) }
                )
            }
        }
    }
}

@Composable
private fun GenresRefreshButton(isRefreshing: Boolean, onRefresh: () -> Unit) {
    val description = stringResource(R.string.genres_refreshDescription)
    MarinerSecondaryButton(
        text = stringResource(R.string.genres_refresh),
        onClick = onRefresh,
        enabled = !isRefreshing,
        modifier = Modifier.semantics { contentDescription = description }
    )
}
