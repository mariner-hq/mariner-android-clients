package blue.mariner.mariner.tv.discovery

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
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
    val playFocus = remember { FocusRequester() }
    val readingFocus = remember { FocusRequester() }
    val loadedDetail = (state as? TvItemDetailState.Loaded)?.detail
    val loadedId = loadedDetail?.id
    val scrollState = key(loadedId) { rememberScrollState() }
    val density = LocalDensity.current
    val scrollOverlapPx = with(density) { MarinerSpacing.minTouchTarget.roundToPx() }
    var backFocused by remember { mutableStateOf(false) }
    var readingFocused by remember(loadedId) { mutableStateOf(false) }
    LaunchedEffect(state) {
        when (state) {
            TvItemDetailState.Loading -> {
                readingFocused = false
                backFocus.requestFocus()
            }
            is TvItemDetailState.Error -> readingFocused = false
            is TvItemDetailState.Loaded -> Unit
        }
    }
    val keyHandler = if (loadedDetail != null) {
        Modifier.onPreviewKeyEvent { event ->
            // Reading focus wraps the content so accessibility nodes stay unoccluded.
            // Consume activation keys while paging so the focused reading node stays inert.
            if (
                readingFocused &&
                isActivationKey(event.key) &&
                (event.type == KeyEventType.KeyDown || event.type == KeyEventType.KeyUp)
            ) {
                return@onPreviewKeyEvent true
            }
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            val detail = loadedDetail
            val page = scrollPage(scrollState, scrollOverlapPx)
            when (event.key) {
                Key.DirectionDown -> {
                    if (readingFocused) {
                        if (scrollState.value < scrollState.maxValue) {
                            scrollState.dispatchRawDelta(page.toFloat())
                        }
                    } else if (backFocused && !detail.missing) {
                        playFocus.requestFocus()
                    } else if (scrollState.value < scrollState.maxValue) {
                        scrollState.dispatchRawDelta(page.toFloat())
                        if (scrollState.value > 0) {
                            readingFocus.requestFocus()
                        }
                    }
                    true
                }
                Key.DirectionUp -> {
                    if (readingFocused) {
                        if (scrollState.value > 0) {
                            scrollState.dispatchRawDelta(-page.toFloat())
                        }
                        if (scrollState.value <= 0) {
                            restoreTopFocus(detail, playFocus, backFocus)
                        }
                    } else if (!backFocused && !detail.missing) {
                        backFocus.requestFocus()
                    }
                    true
                }
                else -> false
            }
        }
    } else {
        Modifier
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .then(keyHandler)
    ) {
        TvTopBar(
            title = stringResource(R.string.tvDetail_itemTitle),
            backText = stringResource(R.string.tvCommon_back),
            onBack = onBack,
            backFocusRequester = backFocus,
            modifier = Modifier.onFocusChanged { backFocused = it.hasFocus }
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
            is TvItemDetailState.Loaded -> CompositionLocalProvider(
                LocalBringIntoViewSpec provides DetailBringIntoViewSpec
            ) {
                ItemDetailLoaded(
                    detail = state.detail,
                    scrollState = scrollState,
                    playFocus = playFocus,
                    readingFocus = readingFocus,
                    readingIsFocused = readingFocused,
                    onReadingFocusChanged = { readingFocused = it },
                    onPlay = onPlay,
                    fallbackFocus = backFocus,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
            }
        }
    }
}

private fun isActivationKey(key: Key): Boolean =
    key == Key.DirectionCenter || key == Key.Enter || key == Key.NumPadEnter

private fun scrollPage(scrollState: ScrollState, scrollOverlapPx: Int): Int =
    (scrollState.viewportSize - scrollOverlapPx)
        .coerceAtLeast(scrollOverlapPx)
        .coerceAtLeast(1)

private fun restoreTopFocus(
    detail: TvItemDetailUi,
    playFocus: FocusRequester,
    backFocus: FocusRequester
) {
    if (detail.missing) {
        backFocus.requestFocus()
    } else {
        playFocus.requestFocus()
    }
}

@Composable
private fun ItemDetailLoaded(
    detail: TvItemDetailUi,
    scrollState: ScrollState,
    playFocus: FocusRequester,
    readingFocus: FocusRequester,
    readingIsFocused: Boolean,
    onReadingFocusChanged: (Boolean) -> Unit,
    onPlay: (itemId: String, title: String) -> Unit,
    fallbackFocus: FocusRequester,
    modifier: Modifier = Modifier
) {
    val readingLabel = stringResource(R.string.tvDetail_readingArea)
    LaunchedEffect(detail.id, detail.missing) {
        if (!detail.missing) {
            playFocus.requestFocus()
        } else {
            fallbackFocus.requestFocus()
        }
    }
    Box(
        modifier = modifier
            .focusRequester(readingFocus)
            .onFocusChanged { onReadingFocusChanged(it.isFocused) }
            .semantics { contentDescription = readingLabel }
            .then(
                if (readingIsFocused) {
                    Modifier.border(
                        BorderStroke(MarinerSpacing.xs, MarinerPalette.PortLight),
                        RoundedCornerShape(MarinerRadius.medium)
                    )
                } else {
                    Modifier
                }
            )
            .focusable()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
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
}

/**
 * Uses the default minimal bring-into-view distance instead of Leanback's
 * 30% pivot so initial Play focus and short viewports keep the hero in view.
 */
private object DetailBringIntoViewSpec : BringIntoViewSpec
