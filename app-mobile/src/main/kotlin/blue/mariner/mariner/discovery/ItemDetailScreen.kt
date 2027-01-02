package blue.mariner.mariner.discovery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing

@Composable
fun ItemDetailRoute(
    itemId: String,
    onBack: () -> Unit,
    onPlay: (String, String) -> Unit = { _, _ -> },
    onDownload: (String, String) -> Unit = { _, _ -> },
    onSubtitles: ((String, String) -> Unit)? = null,
    onOpenParty: (String) -> Unit = {},
    onAddToCollection: ((String, String) -> Unit)? = null,
    viewModel: ItemDetailViewModel = hiltViewModel(),
    onOpenPerson: ((String, String) -> Unit)? = null,
    onProgressChanged: (String) -> Unit = {}
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(itemId, viewModel) { viewModel.show(itemId, onProgressChanged) }
    LaunchedEffect(state.party.openPartyId) {
        state.party.openPartyId?.let { partyId ->
            viewModel.consumeOpenParty()
            onOpenParty(partyId)
        }
    }
    ItemDetailScreen(
        state = state,
        onOpenPerson = onOpenPerson,
        onBack = onBack,
        onRetry = viewModel::retry,
        onPlay = onPlay,
        onDownload = onDownload,
        onSubtitles = onSubtitles,
        onStartParty = { _, _ -> viewModel.startParty() },
        onJoinParty = { _, _ -> viewModel.openExistingParty() },
        onToggleFavorite = viewModel::toggleFavorite,
        onWatched = { viewModel.updateWatched(it, onChanged = onProgressChanged) },
        onAddToCollection = onAddToCollection
    )
}

@Composable
fun ItemDetailScreen(
    state: ItemDetailUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    onPlay: ((String, String) -> Unit)? = null,
    onDownload: ((String, String) -> Unit)? = null,
    onSubtitles: ((String, String) -> Unit)? = null,
    onStartParty: ((String, String) -> Unit)? = null,
    onJoinParty: ((String, String) -> Unit)? = null,
    onToggleFavorite: (() -> Unit)? = null,
    onAddToCollection: ((String, String) -> Unit)? = null,
    onOpenPerson: ((String, String) -> Unit)? = null,
    onWatched: ((ItemWatched) -> Unit)? = null
) {
    when (val contentState = state.state) {
        ItemDetailState.Loading -> DetailStateScaffold(
            title = stringResource(R.string.detail_itemTitle),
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
        is ItemDetailState.Error -> DetailStateScaffold(
            title = stringResource(R.string.detail_itemTitle),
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
        is ItemDetailState.Loaded -> ItemDetailLoaded(
            onOpenPerson = onOpenPerson,
            detail = contentState.detail,
            state = state,
            onWatched = onWatched,
            onBack = onBack,
            onPlay = onPlay,
            onDownload = onDownload,
            onSubtitles = onSubtitles,
            onStartParty = onStartParty,
            onJoinParty = onJoinParty,
            onToggleFavorite = onToggleFavorite,
            onAddToCollection = onAddToCollection,
            modifier = modifier
        )
    }
}

@Composable
private fun ItemDetailLoaded(
    onOpenPerson: ((String, String) -> Unit)?,
    detail: ItemDetailUi,
    state: ItemDetailUiState,
    onWatched: ((ItemWatched) -> Unit)?,
    onBack: () -> Unit,
    onPlay: ((String, String) -> Unit)?,
    onDownload: ((String, String) -> Unit)?,
    onSubtitles: ((String, String) -> Unit)?,
    onStartParty: ((String, String) -> Unit)?,
    onJoinParty: ((String, String) -> Unit)?,
    onToggleFavorite: (() -> Unit)?,
    onAddToCollection: ((String, String) -> Unit)?,
    modifier: Modifier = Modifier
) {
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
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("item-detail-scroll"),
            contentPadding = PaddingValues(bottom = MarinerSpacing.xxl + bottomInset),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.lg)
        ) {
            item(key = "item-detail-hero") {
                ItemDetailHero(
                    detail = detail,
                    state = state,
                    onWatched = onWatched,
                    onPlay = onPlay,
                    onDownload = onDownload,
                    onSubtitles = onSubtitles,
                    onStartParty = onStartParty,
                    onJoinParty = onJoinParty,
                    onToggleFavorite = onToggleFavorite,
                    onAddToCollection = onAddToCollection,
                    viewportWidth = viewportWidth,
                    viewportHeight = viewportHeight,
                    fontScale = fontScale
                )
            }
            detailSections(
                prefix = "item-detail",
                viewportWidth = viewportWidth,
                overview = detail.overview,
                genres = detail.genres,
                cast = detail.cast,
                crew = detail.crew,
                companies = detail.companies,
                trailers = detail.trailers,
                metadata = detail.metadata,
                onOpenPerson = onOpenPerson
            )
        }
        DetailOverlayChrome(
            title = stringResource(R.string.detail_itemTitle),
            backContentDescription = stringResource(R.string.common_back),
            onBack = onBack,
            scrolled = scrolled,
            viewportWidth = viewportWidth,
            testTagPrefix = "item-detail",
            modifier = Modifier.align(Alignment.TopCenter)
        )
    }
}
