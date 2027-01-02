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
import blue.mariner.mariner.core.design.MarinerSpacing

@Composable
fun SeasonDetailRoute(
    seasonId: String,
    onBack: () -> Unit,
    onOpenEpisode: (String) -> Unit,
    viewModel: SeasonDetailViewModel = hiltViewModel(),
    onOpenPerson: ((String, String) -> Unit)? = null
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(seasonId) { viewModel.load(seasonId) }
    SeasonDetailScreen(
        state = state,
        onOpenPerson = onOpenPerson,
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
    modifier: Modifier = Modifier,
    onOpenPerson: ((String, String) -> Unit)? = null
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
            onOpenPerson = onOpenPerson,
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
    onOpenPerson: ((String, String) -> Unit)?,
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
        ListingPagination(
            enabled = content.hasMore &&
                !content.isRefreshing &&
                content.refreshError == null &&
                !content.isLoadingMore &&
                !content.isLoadingEpisodes &&
                content.episodesError == null &&
                content.loadMoreError == null,
            boundary = content.nextOffset.toLong(),
            onLoadMore = onLoadMore,
            footerAnchor = {
                listState.firstVisibleItemIndex.takeIf {
                    listState.layoutInfo.visibleItemsInfo.any { item ->
                        item.key == "season-detail-episodes-footer"
                    }
                }
            }
        )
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
            content.refreshError?.let { message ->
                item(key = "season-detail-refresh-error") {
                    DetailSectionContainer(viewportWidth = viewportWidth) {
                        MarinerInlineError(
                            message = message,
                            retryText = stringResource(R.string.common_tryAgain),
                            onRetry = onRetryEpisodes
                        )
                    }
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
                            ListingFooter(
                                hasMore = content.hasMore,
                                isRefreshing = content.isRefreshing || content.refreshError != null,
                                isLoadingMore = content.isLoadingMore,
                                loadMoreError = content.loadMoreError,
                                endLabel = stringResource(R.string.detail_endOfEpisodes),
                                onLoadMore = onLoadMore,
                                contentPadding = PaddingValues()
                            )
                        }
                    }
                }
            }
            detailSections(
                prefix = "season-detail",
                viewportWidth = viewportWidth,
                overview = detail.overview,
                genres = detail.genres,
                cast = detail.cast,
                crew = detail.crew,
                trailers = detail.trailers,
                metadata = detail.metadata,
                onOpenPerson = onOpenPerson
            )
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
