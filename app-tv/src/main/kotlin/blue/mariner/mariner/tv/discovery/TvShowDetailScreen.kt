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
import blue.mariner.mariner.tv.components.TvErrorState
import blue.mariner.mariner.tv.components.TvLoadingState
import blue.mariner.mariner.tv.components.TvTopBar

@Composable
fun TvShowDetailRoute(
    showId: String,
    onBack: () -> Unit,
    onOpenSeason: (String) -> Unit,
    viewModel: TvShowDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(showId) { viewModel.load(showId) }
    TvShowDetailScreen(
        state = state,
        onBack = onBack,
        onRetry = viewModel::retry,
        onOpenSeason = onOpenSeason
    )
}

@Composable
fun TvShowDetailScreen(
    state: TvShowDetailState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onOpenSeason: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val backFocus = remember { FocusRequester() }
    LaunchedEffect(state) {
        if (state is TvShowDetailState.Loading) {
            backFocus.requestFocus()
        }
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        TvTopBar(
            title = stringResource(R.string.tvDetail_showTitle),
            backText = stringResource(R.string.tvCommon_back),
            onBack = onBack,
            backFocusRequester = backFocus
        )
        when (state) {
            TvShowDetailState.Loading -> TvLoadingState(
                message = stringResource(R.string.tvDetail_loading),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is TvShowDetailState.Error -> TvErrorState(
                title = stringResource(R.string.tvDetail_couldNotLoad),
                message = state.message,
                onRetry = onRetry,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is TvShowDetailState.Loaded -> ShowDetailLoaded(
                detail = state.detail,
                onOpenSeason = onOpenSeason,
                fallbackFocus = backFocus,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
}

@Composable
private fun ShowDetailLoaded(
    detail: TvShowDetailUi,
    onOpenSeason: (String) -> Unit,
    fallbackFocus: FocusRequester,
    modifier: Modifier = Modifier
) {
    val seasonRequesters = remember { mutableMapOf<String, FocusRequester>() }
    var focusedSeasonId by rememberSaveable { mutableStateOf<String?>(null) }
    val seasonIds = detail.seasons.map { it.id }
    val hasSavedFocus = focusedSeasonId?.let { it in seasonIds } == true
    LaunchedEffect(detail.id, seasonIds.firstOrNull(), hasSavedFocus, seasonIds.size) {
        val targetId = focusedSeasonId?.takeIf { it in seasonIds } ?: seasonIds.firstOrNull()
        if (targetId != null) {
            seasonRequesters[targetId]?.requestFocus()
        } else {
            fallbackFocus.requestFocus()
        }
    }
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(MarinerSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.lg)
    ) {
        TvDetailHero(
            hasArtwork = detail.hasArtwork,
            posterPath = detail.posterPath,
            backdropPath = detail.backdropPath
        )
        Text(
            text = detail.title,
            style = MaterialTheme.typography.headlineMedium,
            color = MarinerPalette.TextFoam
        )
        detail.overview?.let { overview ->
            TvDetailOverviewSection(
                title = stringResource(R.string.tvDetail_overview),
                overview = overview
            )
        }
        TvDetailGenresSection(
            title = stringResource(R.string.tvDetail_genres),
            genres = detail.genres
        )
        TvDetailMetadataSection(
            title = stringResource(R.string.tvDetail_details),
            rows = detail.metadata
        )
        if (detail.seasons.isNotEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                TvDetailSectionHeader(title = stringResource(R.string.tvDetail_seasons))
                detail.seasons.forEach { season ->
                    val requester = remember(season.id) { FocusRequester() }
                    SideEffect { seasonRequesters[season.id] = requester }
                    TvDetailDestinationRow(
                        title = season.title,
                        subtitle = season.subtitle,
                        onClickLabel = stringResource(R.string.tvDetail_openSeason, season.title),
                        onClick = { onOpenSeason(season.id) },
                        modifier = Modifier
                            .focusRequester(requester)
                            .onFocusChanged {
                                if (it.isFocused) focusedSeasonId = season.id
                            },
                        showArtwork = true,
                        artworkPath = season.artworkPath,
                        artworkDescription = null
                    )
                }
            }
        }
        TvDetailCreditsSection(
            title = stringResource(R.string.tvDetail_cast),
            credits = detail.cast
        )
        TvDetailCreditsSection(
            title = stringResource(R.string.tvDetail_crew),
            credits = detail.crew
        )
    }
}
