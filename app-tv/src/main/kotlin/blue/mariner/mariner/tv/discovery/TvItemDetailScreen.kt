package blue.mariner.mariner.tv.discovery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvErrorState
import blue.mariner.mariner.tv.components.TvLoadingState
import blue.mariner.mariner.tv.navigation.LocalTvNavigationFocusScope
import blue.mariner.mariner.tv.playback.formatPlaybackTime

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
        onPlay = onPlay,
        onWatched = viewModel::changeWatched
    )
}

@Composable
fun TvItemDetailScreen(
    state: TvItemDetailState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onPlay: (itemId: String, title: String) -> Unit,
    modifier: Modifier = Modifier,
    onWatched: ((TvWatchedState) -> Unit)? = null
) {
    val backFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }
    val readingFocus = remember { FocusRequester() }
    val loadedDetail = (state as? TvItemDetailState.Loaded)?.detail
    val loadedId = loadedDetail?.id
    var backFocused by remember { mutableStateOf(false) }
    var readingFocused by remember(loadedId) { mutableStateOf(false) }
    // Back can enter directly into Loaded, skipping the initial Loading composition.
    val listState = key(loadedId) { rememberLazyListState() }
    val credits = rememberCreditFocus(listState, readingFocus)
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
                backFocus.requestFocus()
            }
            is TvItemDetailState.Error -> readingFocused = false
            is TvItemDetailState.Loaded -> Unit
        }
    }
    DisposableEffect(navigationScope?.state, loadedId) {
        val unregister = navigationScope?.state?.registerContentFocusEntry {
            if (credits.restore()) return@registerContentFocusEntry true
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
            if (credits.active) return@onPreviewKeyEvent credits.handle(event.key)
            val detail = loadedDetail
            val viewportHeightPx = listState.layoutInfo.viewportSize.height
            val minStepPx = with(density) { MarinerSpacing.minTouchTarget.roundToPx() }
            val page = tvDetailReadingPagePx(viewportHeightPx, minStepPx)
            when (event.key) {
                Key.DirectionDown -> {
                    if ((!backFocused || detail.missing) && credits.enter()) {
                        return@onPreviewKeyEvent true
                    }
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
                Key.DirectionLeft, Key.DirectionRight ->
                    navigationScope == null && (detail.watched == null || onWatched == null)
                else -> false
            }
        }
    } else {
        Modifier
    }

    TvDetailScreenFrame(
        readingFocused = readingFocused,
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
            is TvItemDetailState.Loaded -> ItemDetailLoaded(
                credits = credits,
                detail = state.detail,
                frame = frame,
                listState = listState,
                playFocus = playFocus,
                readingFocus = readingFocus,
                readingFocused = readingFocused,
                onReadingFocusChanged = { readingFocused = it },
                onPlay = onPlay,
                onWatched = onWatched,
                fallbackFocus = backFocus
            )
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
    credits: TvCreditFocus,
    detail: TvItemDetailUi,
    frame: TvDetailFrameMetrics,
    listState: LazyListState,
    playFocus: FocusRequester,
    readingFocus: FocusRequester,
    readingFocused: Boolean,
    onReadingFocusChanged: (Boolean) -> Unit,
    onPlay: (itemId: String, title: String) -> Unit,
    onWatched: ((TvWatchedState) -> Unit)?,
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
    // The full synopsis follows the hero directly. If it overflows, show it
    // there once and re-evaluate when the text or its available space changes.
    val overview = detail.overview?.trim()?.takeIf(String::isNotEmpty)
    var overviewOverflowed by rememberOverviewOverflow(detail.id, overview, frame)
    LaunchedEffect(detail.id, detail.missing) {
        if (credits.restoring) return@LaunchedEffect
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
        TvDetailList(
            creditsFocus = credits,
            frame = frame,
            listState = listState,
            detailId = detail.id,
            overview = overview.takeIf { overviewOverflowed },
            metadata = detailRows,
            cast = detail.cast,
            crew = detail.crew
        ) {
            item(key = "item-hero-${detail.id}") {
                ItemDetailHero(
                    detail = detail,
                    frame = frame,
                    playFocus = playFocus,
                    overview = overview.takeUnless { overviewOverflowed },
                    onOverviewOverflow = { overviewOverflowed = it },
                    onPlay = onPlay,
                    onWatched = onWatched
                )
            }
        }
    }
}

@Composable
private fun ItemDetailHero(
    detail: TvItemDetailUi,
    frame: TvDetailFrameMetrics,
    playFocus: FocusRequester,
    overview: String?,
    onOverviewOverflow: (Boolean) -> Unit,
    onPlay: (itemId: String, title: String) -> Unit,
    onWatched: ((TvWatchedState) -> Unit)?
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
    val watched = detail.watched
    val resumeMs = watched?.takeUnless { it.needsRead || it.busy }?.resumeMs ?: 0L
    val resume = resumeMs > 0
    val playLabel = stringResource(if (resume) R.string.tvHome_resume else R.string.tvDetail_play)
    val playDescription = stringResource(
        if (resume) R.string.tvHome_resumeItem else R.string.tvDetail_playDescription,
        detail.title
    )
    val watchFocus = remember { FocusRequester() }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val forward = if (rtl) Key.DirectionLeft else Key.DirectionRight
    val backward = if (rtl) Key.DirectionRight else Key.DirectionLeft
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
            metadataLine = if (resume) {
                val saved = stringResource(
                    R.string.tvDetail_savedPosition,
                    formatPlaybackTime(resumeMs)
                )
                listOfNotNull(saved, metadataLine).joinToString(separator)
            } else {
                metadataLine
            },
            genres = detail.genres,
            overview = overview,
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
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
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
                        .onPreviewKeyEvent {
                            watched != null &&
                                onWatched != null &&
                                it.type == KeyEventType.KeyDown &&
                                it.key == forward &&
                                watchFocus.requestFocus()
                        }
                        .testTag(TV_DETAIL_PLAY_TEST_TAG),
                    enabled = !detail.missing,
                    primary = true,
                    icon = MarinerIcon.Play,
                    onClickLabel = playDescription
                )
                if (watched != null && onWatched != null) {
                    val label = when {
                        watched.busy -> R.string.tvCommon_loading
                        watched.needsRead || watched.uncertain != null -> R.string.tvCommon_retry
                        watched.completed -> R.string.tvDetail_markUnwatched
                        else -> R.string.tvDetail_markWatched
                    }
                    // Keep the focus node attached through saves and read-only retries.
                    TvDetailActionButton(
                        text = stringResource(label),
                        onClick = { if (!watched.busy) onWatched(watched) },
                        metrics = metrics,
                        primary = false,
                        modifier = Modifier
                            .focusRequester(watchFocus)
                            .semantics { if (watched.busy) disabled() }
                            .onPreviewKeyEvent {
                                it.type == KeyEventType.KeyDown &&
                                    it.key == backward &&
                                    playFocus.requestFocus()
                            }
                    )
                }
            }
            if (watched?.failed == true) {
                TvDetailInlineMessage(stringResource(R.string.tvDetail_watchFailed))
            }
        }
    }
}
