package blue.mariner.mariner.discovery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTopBar

@Composable
fun ShowDetailRoute(
    showId: String,
    onBack: () -> Unit,
    onOpenSeason: (String) -> Unit,
    viewModel: ShowDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(showId) { viewModel.load(showId) }
    ShowDetailScreen(
        state = state,
        onBack = onBack,
        onRetry = viewModel::retry,
        onOpenSeason = onOpenSeason
    )
}

@Composable
fun ShowDetailScreen(
    state: ShowDetailUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onOpenSeason: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        MarinerTopBar(
            title = stringResource(R.string.detail_showTitle),
            backContentDescription = stringResource(R.string.common_back),
            onBack = onBack
        )
        when (val contentState = state.state) {
            ShowDetailState.Loading -> DetailLoadingState(
                contentDescription = stringResource(R.string.detail_loadingAccessibility),
                message = stringResource(R.string.detail_loading),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is ShowDetailState.Error -> DetailErrorState(
                title = stringResource(R.string.detail_couldNotLoad),
                message = contentState.message,
                retryText = stringResource(R.string.common_tryAgain),
                onRetry = onRetry,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is ShowDetailState.Loaded -> ShowDetailLoaded(
                detail = contentState.detail,
                onOpenSeason = onOpenSeason,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
}

@Composable
private fun ShowDetailLoaded(
    detail: ShowDetailUi,
    onOpenSeason: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(MarinerSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xl)
    ) {
        item {
            DetailArtworkHero(hasArtwork = detail.hasArtwork)
        }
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
            DetailSeasonsSection(
                title = stringResource(R.string.detail_seasons),
                seasons = detail.seasons,
                onOpenSeason = onOpenSeason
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
            DetailTextListSection(
                title = stringResource(R.string.detail_companies),
                items = detail.companies
            )
        }
        item {
            DetailTrailersSection(
                title = stringResource(R.string.detail_trailers),
                trailers = detail.trailers
            )
        }
    }
}
