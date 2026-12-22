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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
fun TvItemDetailRoute(
    itemId: String,
    onBack: () -> Unit,
    onPlay: (itemId: String, title: String) -> Unit,
    viewModel: TvItemDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(itemId) { viewModel.load(itemId) }
    TvItemDetailScreen(
        state = state,
        onBack = onBack,
        onRetry = viewModel::retry,
        onPlay = onPlay
    )
}

@Composable
fun TvItemDetailScreen(
    state: TvItemDetailState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onPlay: (itemId: String, title: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val backFocus = remember { FocusRequester() }
    LaunchedEffect(state) {
        if (state is TvItemDetailState.Loading) {
            backFocus.requestFocus()
        }
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        TvTopBar(
            title = stringResource(R.string.tvDetail_itemTitle),
            backText = stringResource(R.string.tvCommon_back),
            onBack = onBack,
            backFocusRequester = backFocus
        )
        when (state) {
            TvItemDetailState.Loading -> TvLoadingState(
                message = stringResource(R.string.tvDetail_loading),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is TvItemDetailState.Error -> TvErrorState(
                title = stringResource(R.string.tvDetail_couldNotLoad),
                message = state.message,
                onRetry = onRetry,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is TvItemDetailState.Loaded -> ItemDetailLoaded(
                detail = state.detail,
                onPlay = onPlay,
                fallbackFocus = backFocus,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
}

@Composable
private fun ItemDetailLoaded(
    detail: TvItemDetailUi,
    onPlay: (itemId: String, title: String) -> Unit,
    fallbackFocus: FocusRequester,
    modifier: Modifier = Modifier
) {
    val playFocus = remember { FocusRequester() }
    LaunchedEffect(detail.id, detail.missing) {
        if (!detail.missing) {
            playFocus.requestFocus()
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
        if (detail.missing) {
            Text(
                text = stringResource(R.string.tvDetail_missingBadge),
                style = MaterialTheme.typography.labelLarge,
                color = MarinerPalette.Error
            )
            TvNoticeBanner(
                message = stringResource(R.string.tvDetail_unavailableItem),
                accent = MarinerPalette.Error
            )
        }
        TvActionButton(
            text = stringResource(R.string.tvDetail_play),
            onClick = { onPlay(detail.id, detail.title) },
            modifier = Modifier.focusRequester(playFocus),
            enabled = !detail.missing,
            onClickLabel = stringResource(R.string.tvDetail_playDescription, detail.title)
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
