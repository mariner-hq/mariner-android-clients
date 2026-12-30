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
    viewModel: ItemDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(itemId) { viewModel.load(itemId) }
    LaunchedEffect(state.party.openPartyId) {
        state.party.openPartyId?.let { partyId ->
            viewModel.consumeOpenParty()
            onOpenParty(partyId)
        }
    }
    ItemDetailScreen(
        state = state,
        onBack = onBack,
        onRetry = viewModel::retry,
        onPlay = onPlay,
        onDownload = onDownload,
        onSubtitles = onSubtitles,
        onStartParty = { _, _ -> viewModel.startParty() },
        onJoinParty = { _, _ -> viewModel.openExistingParty() },
        onToggleFavorite = viewModel::toggleFavorite,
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
    onAddToCollection: ((String, String) -> Unit)? = null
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
            detail = contentState.detail,
            party = state.party,
            favorite = state.favorite,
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
    detail: ItemDetailUi,
    party: ItemDetailPartyUi,
    favorite: ItemFavoriteUi,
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
                    party = party,
                    favorite = favorite,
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
            detail.overview?.let { overview ->
                item(key = "item-detail-overview") {
                    DetailSectionContainer(viewportWidth = viewportWidth) {
                        DetailOverviewSection(
                            title = stringResource(R.string.detail_overview),
                            overview = overview,
                            modifier = Modifier.testTag("item-detail-overview")
                        )
                    }
                }
            }
            if (detail.genres.isNotEmpty()) {
                item(key = "item-detail-genres") {
                    DetailSectionContainer(viewportWidth = viewportWidth) {
                        DetailGenresSection(
                            title = stringResource(R.string.detail_genres),
                            genres = detail.genres
                        )
                    }
                }
            }
            item(key = "item-detail-cast") {
                DetailSectionContainer(viewportWidth = viewportWidth) {
                    DetailCreditsSection(
                        title = stringResource(R.string.detail_cast),
                        credits = detail.cast
                    )
                }
            }
            item(key = "item-detail-crew") {
                DetailSectionContainer(viewportWidth = viewportWidth) {
                    DetailCreditsSection(
                        title = stringResource(R.string.detail_crew),
                        credits = detail.crew
                    )
                }
            }
            item(key = "item-detail-companies") {
                DetailSectionContainer(viewportWidth = viewportWidth) {
                    DetailTextListSection(
                        title = stringResource(R.string.detail_companies),
                        items = detail.companies
                    )
                }
            }
            item(key = "item-detail-trailers") {
                DetailSectionContainer(viewportWidth = viewportWidth) {
                    DetailTrailersSection(
                        title = stringResource(R.string.detail_trailers),
                        trailers = detail.trailers
                    )
                }
            }
            if (detail.metadata.isNotEmpty()) {
                item(key = "item-detail-metadata") {
                    DetailSectionContainer(viewportWidth = viewportWidth) {
                        DetailMetadataSection(
                            title = stringResource(R.string.detail_details),
                            rows = detail.metadata
                        )
                    }
                }
            }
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
