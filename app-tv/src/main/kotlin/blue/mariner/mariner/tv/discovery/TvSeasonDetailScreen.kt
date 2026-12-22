package blue.mariner.mariner.tv.discovery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvActionButton
import blue.mariner.mariner.tv.components.TvErrorState
import blue.mariner.mariner.tv.components.TvLoadingState
import blue.mariner.mariner.tv.components.TvNoticeBanner
import blue.mariner.mariner.tv.components.TvTopBar

@Composable
fun TvSeasonDetailRoute(
    seasonId: String,
    onBack: () -> Unit,
    onOpenEpisode: (String) -> Unit,
    viewModel: TvSeasonDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(seasonId) { viewModel.load(seasonId) }
    TvSeasonDetailScreen(
        state = state,
        onBack = onBack,
        onRetry = viewModel::retry,
        onRetryEpisodes = viewModel::retryEpisodes,
        onLoadMore = viewModel::loadMore,
        onOpenEpisode = onOpenEpisode
    )
}

@Composable
fun TvSeasonDetailScreen(
    state: TvSeasonDetailState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onRetryEpisodes: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenEpisode: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val backFocus = remember { FocusRequester() }
    LaunchedEffect(state) {
        if (state is TvSeasonDetailState.Loading) {
            backFocus.requestFocus()
        }
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        TvTopBar(
            title = stringResource(R.string.tvDetail_seasonTitle),
            backText = stringResource(R.string.tvCommon_back),
            onBack = onBack,
            backFocusRequester = backFocus
        )
        when (state) {
            TvSeasonDetailState.Loading -> TvLoadingState(
                message = stringResource(R.string.tvDetail_loading),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is TvSeasonDetailState.Error -> TvErrorState(
                title = stringResource(R.string.tvDetail_couldNotLoad),
                message = state.message,
                onRetry = onRetry,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is TvSeasonDetailState.Loaded -> SeasonDetailLoaded(
                state = state,
                onRetryEpisodes = onRetryEpisodes,
                onLoadMore = onLoadMore,
                onOpenEpisode = onOpenEpisode,
                fallbackFocus = backFocus,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
}

@Composable
private fun SeasonDetailLoaded(
    state: TvSeasonDetailState.Loaded,
    onRetryEpisodes: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenEpisode: (String) -> Unit,
    fallbackFocus: FocusRequester,
    modifier: Modifier = Modifier
) {
    val episodeRequesters = remember { mutableMapOf<String, FocusRequester>() }
    val episodesRetryFocus = remember { FocusRequester() }
    var focusedEpisodeId by rememberSaveable { mutableStateOf<String?>(null) }
    val episodeIds = state.episodes.map { it.id }
    val firstEpisodeId = episodeIds.firstOrNull()
    val hasSavedFocus = focusedEpisodeId?.let { it in episodeIds } == true
    LaunchedEffect(
        firstEpisodeId,
        state.isLoadingEpisodes,
        state.episodesError,
        episodeIds.isEmpty(),
        hasSavedFocus
    ) {
        when {
            state.isLoadingEpisodes -> fallbackFocus.requestFocus()
            state.episodesError != null -> episodesRetryFocus.requestFocus()
            episodeIds.isEmpty() -> fallbackFocus.requestFocus()
            else -> {
                val targetId = focusedEpisodeId?.takeIf { it in episodeIds } ?: firstEpisodeId
                if (targetId != null) {
                    episodeRequesters[targetId]?.requestFocus()
                } else {
                    fallbackFocus.requestFocus()
                }
            }
        }
    }
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(MarinerSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.lg)
    ) {
        TvDetailHero(
            hasArtwork = state.detail.hasArtwork,
            posterPath = state.detail.posterPath,
            backdropPath = state.detail.backdropPath
        )
        Text(
            text = state.detail.title,
            style = MaterialTheme.typography.headlineMedium,
            color = MarinerPalette.TextFoam
        )
        state.detail.overview?.let { overview ->
            TvDetailOverviewSection(
                title = stringResource(R.string.tvDetail_overview),
                overview = overview
            )
        }
        TvDetailGenresSection(
            title = stringResource(R.string.tvDetail_genres),
            genres = state.detail.genres
        )
        TvDetailMetadataSection(
            title = stringResource(R.string.tvDetail_details),
            rows = state.detail.metadata
        )
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            TvDetailSectionHeader(title = stringResource(R.string.tvDetail_episodes))
            when {
                state.isLoadingEpisodes -> TvLoadingState(
                    message = stringResource(R.string.tvCommon_loading),
                    modifier = Modifier.fillMaxWidth()
                )
                state.episodesError != null -> {
                    TvNoticeBanner(
                        message = state.episodesError,
                        accent = MarinerPalette.Error
                    )
                    TvActionButton(
                        text = stringResource(R.string.tvCommon_retry),
                        onClick = onRetryEpisodes,
                        modifier = Modifier.focusRequester(episodesRetryFocus),
                        primary = false
                    )
                }
                state.episodes.isEmpty() -> Text(
                    text = stringResource(R.string.tvDetail_noEpisodes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.OnSurfaceVariant
                )
                else -> {
                    state.episodes.forEach { episode ->
                        val requester = remember(episode.id) { FocusRequester() }
                        SideEffect { episodeRequesters[episode.id] = requester }
                        TvDetailDestinationRow(
                            title = episode.title,
                            subtitle = episode.subtitle,
                            onClickLabel = stringResource(
                                R.string.tvDetail_openEpisode,
                                episode.title
                            ),
                            onClick = { onOpenEpisode(episode.id) },
                            modifier = Modifier
                                .focusRequester(requester)
                                .onFocusChanged {
                                    if (it.isFocused) focusedEpisodeId = episode.id
                                }
                        )
                    }
                    state.loadMoreError?.let { message ->
                        TvNoticeBanner(message = message, accent = MarinerPalette.Error)
                    }
                    if (state.hasMore) {
                        TvActionButton(
                            text = stringResource(
                                if (state.isLoadingMore) {
                                    R.string.tvCommon_loadingMore
                                } else {
                                    R.string.tvCommon_loadMore
                                }
                            ),
                            onClick = onLoadMore,
                            enabled = !state.isLoadingMore,
                            primary = false
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.tvDetail_endOfEpisodes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MarinerPalette.OnSurfaceVariant
                        )
                    }
                }
            }
        }
        TvDetailCreditsSection(
            title = stringResource(R.string.tvDetail_cast),
            credits = state.detail.cast
        )
        TvDetailCreditsSection(
            title = stringResource(R.string.tvDetail_crew),
            credits = state.detail.crew
        )
    }
}
