package blue.mariner.mariner.discovery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerInlineError
import blue.mariner.mariner.core.design.MarinerLoading
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing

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
        onRetryEpisodes = viewModel::retryEpisodes,
        onLoadMore = viewModel::loadMore,
        onOpenEpisode = onOpenEpisode
    )
}

@Composable
fun SeasonDetailScreen(
    state: SeasonDetailUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onRetryEpisodes: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenEpisode: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    when (val contentState = state.state) {
        SeasonDetailState.Loading -> DetailStateScaffold(
            title = stringResource(R.string.detail_seasonTitle),
            onBack = onBack,
            modifier = modifier
        ) {
            DetailLoadingState(
                contentDescription = stringResource(R.string.detail_loadingAccessibility),
                message = stringResource(R.string.detail_loading),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
        is SeasonDetailState.Error -> DetailStateScaffold(
            title = stringResource(R.string.detail_seasonTitle),
            onBack = onBack,
            modifier = modifier
        ) {
            DetailErrorState(
                title = stringResource(R.string.detail_couldNotLoad),
                message = contentState.message,
                retryText = stringResource(R.string.common_tryAgain),
                onRetry = onRetry,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
        is SeasonDetailState.Loaded -> SeasonDetailLoaded(
            content = contentState,
            onBack = onBack,
            onRetryEpisodes = onRetryEpisodes,
            onLoadMore = onLoadMore,
            onOpenEpisode = onOpenEpisode,
            modifier = modifier
        )
    }
}

@Composable
private fun SeasonDetailLoaded(
    content: SeasonDetailState.Loaded,
    onBack: () -> Unit,
    onRetryEpisodes: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenEpisode: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val detail = content.detail
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MarinerPalette.Background)
    ) {
        val viewportWidth = maxWidth
        val viewportHeight = maxHeight
        val density = LocalDensity.current
        val fontScale = density.fontScale
        val listState = rememberLazyListState()
        val scrolled = rememberDetailScrolledState(listState)
        val bottomInset = with(density) {
            WindowInsets.safeDrawing.getBottom(this).toDp()
        }
        val compact = DetailLayoutMetrics.isShortCompact(viewportWidth, viewportHeight, fontScale)
        val keyedEpisodes = remember(content.episodes) {
            stableKeyedItems(prefix = "episode", items = content.episodes) { it.id }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("season-detail-scroll"),
            contentPadding = PaddingValues(bottom = MarinerSpacing.xxl + bottomInset),
            verticalArrangement = Arrangement.spacedBy(
                if (compact) MarinerSpacing.md else MarinerSpacing.lg
            )
        ) {
            item(key = "season-detail-hero") {
                SeasonDetailHero(
                    detail = detail,
                    episodeCount = content.total,
                    viewportWidth = viewportWidth,
                    viewportHeight = viewportHeight,
                    fontScale = fontScale
                )
            }
            item(key = "season-detail-episodes-header") {
                DetailSectionContainer(viewportWidth = viewportWidth) {
                    DetailSectionTitle(title = stringResource(R.string.detail_episodes))
                }
            }
            when {
                content.isLoadingEpisodes -> {
                    item(key = "season-detail-episodes-loading") {
                        DetailSectionContainer(viewportWidth = viewportWidth) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
                            ) {
                                val loadingDescription = stringResource(R.string.common_loading)
                                MarinerLoading(contentDescription = loadingDescription)
                                Text(
                                    text = loadingDescription,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MarinerPalette.OnSurfaceVariant
                                )
                            }
                        }
                    }
                }
                content.episodesError != null -> {
                    item(key = "season-detail-episodes-error") {
                        DetailSectionContainer(viewportWidth = viewportWidth) {
                            MarinerInlineError(
                                message = content.episodesError,
                                retryText = stringResource(R.string.common_tryAgain),
                                onRetry = onRetryEpisodes
                            )
                        }
                    }
                }
                content.episodes.isEmpty() -> {
                    item(key = "season-detail-episodes-empty") {
                        DetailSectionContainer(viewportWidth = viewportWidth) {
                            Text(
                                text = stringResource(R.string.detail_noEpisodes),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MarinerPalette.OnSurfaceVariant
                            )
                        }
                    }
                }
                else -> {
                    items(
                        items = keyedEpisodes,
                        key = { keyed -> keyed.key }
                    ) { keyed ->
                        val episode = keyed.value
                        DetailSectionContainer(viewportWidth = viewportWidth) {
                            DetailEpisodeRow(
                                episode = episode,
                                onClick = { onOpenEpisode(episode.id) },
                                compact = compact
                            )
                        }
                    }
                    item(key = "season-detail-episodes-footer") {
                        DetailSectionContainer(viewportWidth = viewportWidth) {
                            EpisodesFooter(
                                content = content,
                                onLoadMore = onLoadMore
                            )
                        }
                    }
                }
            }
            detail.overview?.let { overview ->
                item(key = "season-detail-overview") {
                    DetailSectionContainer(viewportWidth = viewportWidth) {
                        DetailOverviewSection(
                            title = stringResource(R.string.detail_overview),
                            overview = overview,
                            modifier = Modifier.testTag("season-detail-overview")
                        )
                    }
                }
            }
            if (detail.genres.isNotEmpty()) {
                item(key = "season-detail-genres") {
                    DetailSectionContainer(viewportWidth = viewportWidth) {
                        DetailGenresSection(
                            title = stringResource(R.string.detail_genres),
                            genres = detail.genres
                        )
                    }
                }
            }
            if (detail.metadata.isNotEmpty()) {
                item(key = "season-detail-metadata") {
                    DetailSectionContainer(viewportWidth = viewportWidth) {
                        DetailMetadataSection(
                            title = stringResource(R.string.detail_details),
                            rows = detail.metadata
                        )
                    }
                }
            }
            item(key = "season-detail-cast") {
                DetailSectionContainer(viewportWidth = viewportWidth) {
                    DetailCreditsSection(
                        title = stringResource(R.string.detail_cast),
                        credits = detail.cast
                    )
                }
            }
            item(key = "season-detail-crew") {
                DetailSectionContainer(viewportWidth = viewportWidth) {
                    DetailCreditsSection(
                        title = stringResource(R.string.detail_crew),
                        credits = detail.crew
                    )
                }
            }
            item(key = "season-detail-trailers") {
                DetailSectionContainer(viewportWidth = viewportWidth) {
                    DetailTrailersSection(
                        title = stringResource(R.string.detail_trailers),
                        trailers = detail.trailers
                    )
                }
            }
        }
        DetailOverlayChrome(
            title = stringResource(R.string.detail_seasonTitle),
            backContentDescription = stringResource(R.string.common_back),
            onBack = onBack,
            scrolled = scrolled,
            viewportWidth = viewportWidth,
            testTagPrefix = "season-detail",
            modifier = Modifier.align(Alignment.TopCenter)
        )
    }
}

@Composable
private fun EpisodesFooter(content: SeasonDetailState.Loaded, onLoadMore: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth(),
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
