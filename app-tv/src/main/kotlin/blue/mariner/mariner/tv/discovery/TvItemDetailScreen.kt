package blue.mariner.mariner.tv.discovery

import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvErrorState
import blue.mariner.mariner.tv.components.TvLoadingState
import blue.mariner.mariner.tv.navigation.LocalTvNavigationFocusScope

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
    var contentGeneration by remember { mutableIntStateOf(0) }
    var backFocused by remember { mutableStateOf(false) }
    var readingFocused by remember(loadedId, contentGeneration) { mutableStateOf(false) }
    val listState = key(loadedId, contentGeneration) { rememberLazyListState() }
    val density = LocalDensity.current
    val currentState by rememberUpdatedState(state)
    val currentReadingFocused by rememberUpdatedState(readingFocused)
    val currentBackFocused by rememberUpdatedState(backFocused)
    val navigationScope = LocalTvNavigationFocusScope.current
    val screenTitle = stringResource(R.string.tvDetail_itemTitle)

    LaunchedEffect(state) {
        when (state) {
            TvItemDetailState.Loading -> {
                readingFocused = false
                contentGeneration += 1
                backFocus.requestFocus()
            }
            is TvItemDetailState.Error -> readingFocused = false
            is TvItemDetailState.Loaded -> Unit
        }
    }
    DisposableEffect(navigationScope?.state, loadedId) {
        val unregister = navigationScope?.state?.registerContentFocusEntry {
            val latest = currentState
            val moved = when {
                latest is TvItemDetailState.Loaded -> when {
                    currentReadingFocused -> readingFocus.requestFocus()
                    currentBackFocused -> backFocus.requestFocus()
                    !latest.detail.missing -> playFocus.requestFocus()
                    else -> backFocus.requestFocus()
                }
                else -> backFocus.requestFocus()
            }
            moved
        }
        onDispose { unregister?.invoke() }
    }

    val keyHandler = if (loadedDetail != null) {
        Modifier.onPreviewKeyEvent { event ->
            if (
                readingFocused &&
                isTvDetailActivationKey(event.key) &&
                (event.type == KeyEventType.KeyDown || event.type == KeyEventType.KeyUp)
            ) {
                return@onPreviewKeyEvent true
            }
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            val detail = loadedDetail
            val viewportHeightPx = listState.layoutInfo.viewportSize.height
            val minStepPx = with(density) { MarinerSpacing.minTouchTarget.roundToPx() }
            val page = tvDetailReadingPagePx(viewportHeightPx, minStepPx)
            when (event.key) {
                Key.DirectionDown -> {
                    if (readingFocused) {
                        if (listState.canScrollForward) {
                            listState.dispatchRawDelta(page)
                        }
                    } else if (backFocused && !detail.missing) {
                        playFocus.requestFocus()
                    } else if (listState.canScrollForward) {
                        readingFocus.requestFocus()
                        listState.dispatchRawDelta(page)
                    }
                    true
                }
                Key.DirectionUp -> {
                    if (readingFocused) {
                        if (listState.canScrollBackward) {
                            val consumed = listState.dispatchRawDelta(-page)
                            if (consumed > -page || !listState.canScrollBackward) {
                                restoreTopFocus(detail, playFocus, backFocus)
                            }
                        } else {
                            restoreTopFocus(detail, playFocus, backFocus)
                        }
                    } else if (!backFocused) {
                        backFocus.requestFocus()
                    }
                    true
                }
                Key.DirectionLeft, Key.DirectionRight -> navigationScope == null
                else -> false
            }
        }
    } else {
        Modifier
    }

    TvDetailScreenFrame(
        screenTitle = screenTitle,
        onBack = onBack,
        backFocus = backFocus,
        onBackFocusChanged = { backFocused = it },
        modifier = modifier.then(keyHandler)
    ) { frame ->
        when (state) {
            TvItemDetailState.Loading -> TvLoadingState(
                message = stringResource(R.string.tvDetail_loading),
                modifier = Modifier.fillMaxSize()
            )
            is TvItemDetailState.Error -> TvErrorState(
                title = stringResource(R.string.tvDetail_couldNotLoad),
                message = state.message,
                onRetry = onRetry,
                modifier = Modifier.fillMaxSize()
            )
            is TvItemDetailState.Loaded -> {
                val spec = remember(frame.topChromeHeight, frame.verticalSafe, density) {
                    TvDetailBringIntoViewSpec(
                        topInsetPx = with(density) { frame.topChromeHeight.roundToPx() },
                        bottomInsetPx = with(density) { frame.verticalSafe.roundToPx() }
                    )
                }
                CompositionLocalProvider(LocalBringIntoViewSpec provides spec) {
                    ItemDetailLoaded(
                        detail = state.detail,
                        frame = frame,
                        listState = listState,
                        playFocus = playFocus,
                        readingFocus = readingFocus,
                        readingFocused = readingFocused,
                        onReadingFocusChanged = { readingFocused = it },
                        onPlay = onPlay,
                        fallbackFocus = backFocus
                    )
                }
            }
        }
    }
}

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
    frame: TvDetailFrameMetrics,
    listState: LazyListState,
    playFocus: FocusRequester,
    readingFocus: FocusRequester,
    readingFocused: Boolean,
    onReadingFocusChanged: (Boolean) -> Unit,
    onPlay: (itemId: String, title: String) -> Unit,
    fallbackFocus: FocusRequester
) {
    val readingLabel = stringResource(R.string.tvDetail_readingArea)
    val yearLabel = stringResource(R.string.tvDetail_year)
    val runtimeLabel = stringResource(R.string.tvDetail_runtime)
    val contentRatingLabel = stringResource(R.string.tvDetail_contentRating)
    val detailRows = detail.metadata.filterNot {
        it.label == yearLabel ||
            it.label == runtimeLabel ||
            it.label == contentRatingLabel
    }
    var overviewOverflowed by remember(detail.id) { mutableStateOf(false) }
    val sectionPlacement = remember(detail.id) { TvDetailSectionPlacement() }
    val viewportHeightPx = with(LocalDensity.current) { frame.viewportHeight.toPx() }
    val overview = detail.overview?.trim()?.takeIf(String::isNotEmpty)
    LaunchedEffect(detail.id, detail.missing) {
        if (!detail.missing) {
            playFocus.requestFocus()
        } else {
            fallbackFocus.requestFocus()
        }
    }
    TvDetailReadingSurface(
        readingFocus = readingFocus,
        readingFocused = readingFocused,
        readingLabel = readingLabel,
        onReadingFocusChanged = onReadingFocusChanged
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag(TV_DETAIL_READING_TEST_TAG),
            state = listState,
            contentPadding = PaddingValues(bottom = frame.bottomSafe),
            verticalArrangement = Arrangement.spacedBy(frame.layout.rowGap)
        ) {
            item(key = "item-hero-${detail.id}") {
                ItemDetailHero(
                    detail = detail,
                    frame = frame,
                    playFocus = playFocus,
                    onOverviewOverflow = { overviewOverflowed = it },
                    onPlay = onPlay
                )
            }
            if (overviewOverflowed && overview != null) {
                item(key = "item-overview") {
                    TvDetailContentSlot(
                        contentWidth = frame.contentWidth,
                        modifier = Modifier.padding(top = frame.layout.sectionGap)
                    ) {
                        TvDetailOverviewSection(
                            title = stringResource(R.string.tvDetail_overview),
                            overview = overview,
                            metrics = frame.layout
                        )
                    }
                }
            }
            if (detailRows.isNotEmpty()) {
                item(key = "item-details") {
                    TvDetailContentSlot(
                        contentWidth = frame.contentWidth,
                        modifier = Modifier.padding(top = frame.layout.sectionGap)
                    ) {
                        TvDetailMetadataSection(
                            title = stringResource(R.string.tvDetail_details),
                            rows = detailRows,
                            metrics = frame.layout
                        )
                    }
                }
            }
            if (detail.cast.isNotEmpty()) {
                val firstCast = detail.cast.first()
                val remainingCast = detail.cast.drop(1)
                item(key = "item-cast-group-${detail.id}") {
                    TvDetailSectionGroup(
                        sectionKey = "item-cast",
                        header = stringResource(R.string.tvDetail_cast),
                        firstCredit = firstCast,
                        frame = frame,
                        placement = sectionPlacement,
                        listState = listState,
                        viewportHeightPx = viewportHeightPx
                    )
                }
                itemsIndexed(
                    items = remainingCast,
                    key = { index, credit -> "item-cast:${index + 1}:${credit.id}" }
                ) { _, credit ->
                    TvDetailContentSlot(contentWidth = frame.contentWidth) {
                        TvDetailCreditRow(credit = credit, metrics = frame.layout)
                    }
                }
            }
            if (detail.crew.isNotEmpty()) {
                val firstCrew = detail.crew.first()
                val remainingCrew = detail.crew.drop(1)
                item(key = "item-crew-group-${detail.id}") {
                    TvDetailSectionGroup(
                        sectionKey = "item-crew",
                        header = stringResource(R.string.tvDetail_crew),
                        firstCredit = firstCrew,
                        frame = frame,
                        placement = sectionPlacement,
                        listState = listState,
                        viewportHeightPx = viewportHeightPx
                    )
                }
                itemsIndexed(
                    items = remainingCrew,
                    key = { index, credit -> "item-crew:${index + 1}:${credit.id}" }
                ) { _, credit ->
                    TvDetailContentSlot(contentWidth = frame.contentWidth) {
                        TvDetailCreditRow(credit = credit, metrics = frame.layout)
                    }
                }
            }
        }
    }
}

@Composable
private fun ItemDetailHero(
    detail: TvItemDetailUi,
    frame: TvDetailFrameMetrics,
    playFocus: FocusRequester,
    onOverviewOverflow: (Boolean) -> Unit,
    onPlay: (itemId: String, title: String) -> Unit
) {
    val metrics = frame.layout
    val separator = stringResource(R.string.tvCommon_listSeparator)
    val yearLabel = stringResource(R.string.tvDetail_year)
    val runtimeLabel = stringResource(R.string.tvDetail_runtime)
    val contentRatingLabel = stringResource(R.string.tvDetail_contentRating)
    val metadataLine = tvDetailHeroMetadataLine(
        heroMetadata = detail.heroMetadata,
        metadata = detail.metadata,
        separator = separator,
        fallbackLabels = setOf(yearLabel, runtimeLabel, contentRatingLabel),
        excludeValues = listOf(detail.title)
    )
    val eyebrow = detail.episodeNumber?.let {
        stringResource(R.string.tvDetail_episodeNumber, it)
    }
    val playLabel = stringResource(R.string.tvDetail_play)
    val playDescription = stringResource(R.string.tvDetail_playDescription, detail.title)
    TvDetailHeroStage(
        frame = frame,
        posterPath = detail.posterPath,
        backdropPath = detail.backdropPath,
        hasArtwork = detail.hasArtwork
    ) {
        TvDetailHeroIdentity(
            title = detail.title,
            frame = frame,
            hasArtwork = detail.hasArtwork,
            eyebrow = eyebrow,
            badge = if (detail.missing) {
                stringResource(R.string.tvDetail_missingBadge)
            } else {
                null
            },
            metadataLine = metadataLine,
            genres = detail.genres,
            overview = detail.overview,
            onOverviewOverflow = onOverviewOverflow,
            posterPath = detail.posterPath,
            backdropPath = detail.backdropPath
        ) {
            if (detail.missing) {
                TvDetailInlineMessage(
                    message = stringResource(R.string.tvDetail_unavailableItem),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = metrics.actionTopGap)
            ) {
                TvDetailActionButton(
                    text = playLabel,
                    onClick = { onPlay(detail.id, detail.title) },
                    metrics = metrics,
                    modifier = Modifier
                        .focusRequester(playFocus)
                        .testTag(TV_DETAIL_PLAY_TEST_TAG),
                    enabled = !detail.missing,
                    primary = true,
                    icon = MarinerIcon.Play,
                    onClickLabel = playDescription
                )
            }
        }
    }
}

/**
 * Keeps focus and paging movement inside the 5% overscan safe frame below the
 * pinned Back control instead of the TV 30% pivot or raw viewport edge.
 */
internal class TvDetailBringIntoViewSpec(
    private val topInsetPx: Int,
    private val bottomInsetPx: Int
) : androidx.compose.foundation.gestures.BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        if (
            !offset.isFinite() ||
            !size.isFinite() ||
            !containerSize.isFinite() ||
            size <= 0f ||
            containerSize <= 0f
        ) {
            return 0f
        }
        val safeStart = topInsetPx.toFloat()
        val safeEnd = (containerSize - bottomInsetPx).coerceAtLeast(safeStart)
        val startOverflow = safeStart - offset
        val endOverflow = offset + size - safeEnd
        return when {
            startOverflow > 0f && endOverflow > 0f -> 0f
            endOverflow > 0f -> endOverflow
            startOverflow > 0f -> -startOverflow
            else -> 0f
        }
    }
}
