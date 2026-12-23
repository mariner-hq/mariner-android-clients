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
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing

@Composable
fun ShowDetailRoute(
    showId: String,
    onBack: () -> Unit,
    onOpenSeason: (String) -> Unit,
    onAddToCollection: ((String, String) -> Unit)? = null,
    viewModel: ShowDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(showId) { viewModel.load(showId) }
    ShowDetailScreen(
        state = state,
        onBack = onBack,
        onRetry = viewModel::retry,
        onOpenSeason = onOpenSeason,
        onAddToCollection = onAddToCollection
    )
}

@Composable
fun ShowDetailScreen(
    state: ShowDetailUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onOpenSeason: (String) -> Unit,
    modifier: Modifier = Modifier,
    onAddToCollection: ((String, String) -> Unit)? = null
) {
    when (val contentState = state.state) {
        ShowDetailState.Loading -> DetailStateScaffold(
            title = stringResource(R.string.detail_showTitle),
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
        is ShowDetailState.Error -> DetailStateScaffold(
            title = stringResource(R.string.detail_showTitle),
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
        is ShowDetailState.Loaded -> ShowDetailLoaded(
            detail = contentState.detail,
            onBack = onBack,
            onOpenSeason = onOpenSeason,
            onAddToCollection = onAddToCollection,
            modifier = modifier
        )
    }
}

@Composable
private fun ShowDetailLoaded(
    detail: ShowDetailUi,
    onBack: () -> Unit,
    onOpenSeason: (String) -> Unit,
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
        val compact = DetailLayoutMetrics.isShortCompact(viewportWidth, viewportHeight, fontScale)
        val columns = remember(viewportWidth, fontScale) {
            seasonColumns(DetailLayoutMetrics.innerWidth(viewportWidth), fontScale)
        }
        val rows = remember(detail.seasons, columns) {
            seasonRows(detail.seasons, columns)
        }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("show-detail-scroll"),
            contentPadding = PaddingValues(bottom = MarinerSpacing.xxl + bottomInset),
            verticalArrangement = Arrangement.spacedBy(
                if (compact) MarinerSpacing.md else MarinerSpacing.lg
            )
        ) {
            item(key = "show-detail-hero") {
                ShowDetailHero(
                    detail = detail,
                    onAddToCollection = onAddToCollection,
                    viewportWidth = viewportWidth,
                    viewportHeight = viewportHeight,
                    fontScale = fontScale
                )
            }
            if (detail.seasons.isEmpty()) {
                item(key = "show-detail-seasons") {
                    DetailSectionContainer(viewportWidth = viewportWidth) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("show-detail-seasons"),
                            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
                        ) {
                            DetailSectionTitle(title = stringResource(R.string.detail_seasons))
                            Text(
                                text = stringResource(R.string.detail_noSeasons),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MarinerPalette.OnSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                item(key = "show-detail-seasons-header") {
                    DetailSectionContainer(
                        viewportWidth = viewportWidth,
                        modifier = Modifier.testTag("show-detail-seasons")
                    ) {
                        DetailSectionTitle(title = stringResource(R.string.detail_seasons))
                    }
                }
                items(
                    items = rows,
                    key = { row -> "show-detail-${row.key}" }
                ) { row ->
                    DetailSectionContainer(viewportWidth = viewportWidth) {
                        SeasonRowContent(
                            row = row,
                            columns = columns,
                            onOpenSeason = onOpenSeason,
                            compact = compact
                        )
                    }
                }
            }
            detail.overview?.let { overview ->
                item(key = "show-detail-overview") {
                    DetailSectionContainer(viewportWidth = viewportWidth) {
                        DetailOverviewSection(
                            title = stringResource(R.string.detail_overview),
                            overview = overview,
                            modifier = Modifier.testTag("show-detail-overview")
                        )
                    }
                }
            }
            if (detail.genres.isNotEmpty()) {
                item(key = "show-detail-genres") {
                    DetailSectionContainer(viewportWidth = viewportWidth) {
                        DetailGenresSection(
                            title = stringResource(R.string.detail_genres),
                            genres = detail.genres
                        )
                    }
                }
            }
            if (detail.metadata.isNotEmpty()) {
                item(key = "show-detail-metadata") {
                    DetailSectionContainer(viewportWidth = viewportWidth) {
                        DetailMetadataSection(
                            title = stringResource(R.string.detail_details),
                            rows = detail.metadata
                        )
                    }
                }
            }
            item(key = "show-detail-cast") {
                DetailSectionContainer(viewportWidth = viewportWidth) {
                    DetailCreditsSection(
                        title = stringResource(R.string.detail_cast),
                        credits = detail.cast
                    )
                }
            }
            item(key = "show-detail-crew") {
                DetailSectionContainer(viewportWidth = viewportWidth) {
                    DetailCreditsSection(
                        title = stringResource(R.string.detail_crew),
                        credits = detail.crew
                    )
                }
            }
            item(key = "show-detail-companies") {
                DetailSectionContainer(viewportWidth = viewportWidth) {
                    DetailTextListSection(
                        title = stringResource(R.string.detail_companies),
                        items = detail.companies
                    )
                }
            }
            item(key = "show-detail-trailers") {
                DetailSectionContainer(viewportWidth = viewportWidth) {
                    DetailTrailersSection(
                        title = stringResource(R.string.detail_trailers),
                        trailers = detail.trailers
                    )
                }
            }
        }
        DetailOverlayChrome(
            title = stringResource(R.string.detail_showTitle),
            backContentDescription = stringResource(R.string.common_back),
            onBack = onBack,
            scrolled = scrolled,
            viewportWidth = viewportWidth,
            testTagPrefix = "show-detail",
            modifier = Modifier.align(Alignment.TopCenter)
        )
    }
}
