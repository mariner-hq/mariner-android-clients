package blue.mariner.mariner.genres

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerInlineError
import blue.mariner.mariner.core.design.MarinerMessage
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerRemoteImage
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTopBar
import blue.mariner.mariner.discovery.BrowseLayoutMetrics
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
    GenreGrid(modifier) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                itemVerticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.common_itemCount, loaded.genres.size),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.OnSurfaceVariant
                )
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
                GenreCover(genre) { onOpenGenre(genre.id, genre.label) }
            }
        }
    }
}

@Composable
internal fun GenreGrid(modifier: Modifier, content: LazyGridScope.() -> Unit) {
    val fontScale = LocalDensity.current.fontScale
    LazyVerticalGrid(
        columns = if (BrowseLayoutMetrics.usesAccessibleLayout(fontScale)) {
            GridCells.Fixed(1)
        } else {
            GridCells.Adaptive(
                (MarinerSpacing.minTouchTarget * 3 - MarinerSpacing.sm) *
                    fontScale.coerceAtLeast(1f)
            )
        },
        modifier = modifier,
        contentPadding = PaddingValues(
            horizontal = MarinerSpacing.lg,
            vertical = MarinerSpacing.sm
        ),
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.lg),
        content = content
    )
}

@Composable
private fun GenreCover(genre: GenreUi, onOpen: () -> Unit) {
    val description =
        stringResource(R.string.genres_rowDescription, genre.label, genre.itemCountLabel)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MarinerSpacing.minTouchTarget)
            .clickable(
                role = Role.Button,
                onClickLabel = stringResource(R.string.genres_openDescription, genre.label),
                onClick = onOpen
            )
            .semantics { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
    ) {
        MarinerRemoteImage(
            path = genre.imagePath,
            contentDescription = null,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = MarinerSpacing.minTouchTarget * 4)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(MarinerRadius.medium))
        )
        Text(
            genre.label,
            style = MaterialTheme.typography.titleMedium,
            color = MarinerPalette.TextFoam
        )
        Text(
            genre.itemCountLabel,
            style = MaterialTheme.typography.bodyMedium,
            color = MarinerPalette.OnSurfaceVariant
        )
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
