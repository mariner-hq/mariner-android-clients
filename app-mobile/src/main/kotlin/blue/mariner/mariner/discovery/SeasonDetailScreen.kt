package blue.mariner.mariner.discovery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerInlineError
import blue.mariner.mariner.core.design.MarinerListRow
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTopBar

@Composable
fun SeasonDetailRoute(
    seasonId: String,
    onBack: () -> Unit,
    onOpenEpisode: (String) -> Unit,
    viewModel: SeasonDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(seasonId) { viewModel.load(seasonId) }
    SeasonDetailScreen(
        state = state,
        onBack = onBack,
        onRetry = viewModel::retry,
        onLoadMore = viewModel::loadMore,
        onOpenEpisode = onOpenEpisode
    )
}

@Composable
fun SeasonDetailScreen(
    state: SeasonDetailUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenEpisode: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        MarinerTopBar(
            title = stringResource(R.string.detail_seasonTitle),
            backContentDescription = stringResource(R.string.common_back),
            onBack = onBack
        )
        when (val contentState = state.state) {
            SeasonDetailState.Loading -> DetailLoadingState(
                contentDescription = stringResource(R.string.detail_loadingAccessibility),
                message = stringResource(R.string.detail_loading),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is SeasonDetailState.Error -> DetailErrorState(
                title = stringResource(R.string.detail_couldNotLoad),
                message = contentState.message,
                retryText = stringResource(R.string.common_tryAgain),
                onRetry = onRetry,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is SeasonDetailState.Loaded -> SeasonDetailLoaded(
                content = contentState,
                onLoadMore = onLoadMore,
                onOpenEpisode = onOpenEpisode,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
}

@Composable
private fun SeasonDetailLoaded(
    content: SeasonDetailState.Loaded,
    onLoadMore: () -> Unit,
    onOpenEpisode: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val detail = content.detail
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(MarinerSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xl)
    ) {
        item {
            DetailSectionTitle(title = detail.title)
        }
        detail.overview?.let { overview ->
            item {
                DetailOverviewSection(
                    title = stringResource(R.string.detail_overview),
                    overview = overview
                )
            }
        }
        item {
            DetailMetadataSection(
                title = stringResource(R.string.detail_details),
                rows = detail.metadata
            )
        }
        item {
            DetailGenresSection(
                title = stringResource(R.string.detail_genres),
                genres = detail.genres
            )
        }
        item {
            DetailCreditsSection(
                title = stringResource(R.string.detail_cast),
                credits = detail.cast
            )
        }
        item {
            DetailCreditsSection(
                title = stringResource(R.string.detail_crew),
                credits = detail.crew
            )
        }
        item {
            DetailTrailersSection(
                title = stringResource(R.string.detail_trailers),
                trailers = detail.trailers
            )
        }
        item {
            DetailSectionTitle(title = stringResource(R.string.detail_episodes))
        }
        if (content.episodes.isEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.detail_noEpisodes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
        } else {
            items(
                items = content.episodes,
                key = { "episode-${it.id}" }
            ) { episode ->
                val numberLabel = episode.episodeNumber?.let {
                    stringResource(R.string.detail_episodeNumber, it)
                }
                val trailing = numberLabel?.takeIf { it != episode.title }
                MarinerListRow(
                    title = episode.title,
                    subtitle = episode.subtitle,
                    trailingText = trailing,
                    onClick = { onOpenEpisode(episode.id) }
                )
            }
            item {
                EpisodesFooter(
                    content = content,
                    onLoadMore = onLoadMore
                )
            }
        }
    }
}

@Composable
private fun EpisodesFooter(content: SeasonDetailState.Loaded, onLoadMore: () -> Unit) {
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
                text = stringResource(R.string.detail_endOfEpisodes),
                style = MaterialTheme.typography.bodySmall,
                color = MarinerPalette.OnSurfaceVariant
            )
        }
    }
}
