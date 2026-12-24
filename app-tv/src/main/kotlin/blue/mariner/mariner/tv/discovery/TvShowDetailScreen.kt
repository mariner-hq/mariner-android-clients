package blue.mariner.mariner.tv.discovery

import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvErrorState
import blue.mariner.mariner.tv.components.TvLoadingState
import blue.mariner.mariner.tv.navigation.LocalTvNavigationFocusScope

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
    val readingFocus = remember { FocusRequester() }
    val density = LocalDensity.current
    val loadedDetail = (state as? TvShowDetailState.Loaded)?.detail
    val seasonIds = remember(loadedDetail?.seasons) {
        loadedDetail?.seasons?.map { it.id }.orEmpty()
    }
    val listState = rememberLazyListState()
    val focusRequesters = remember { mutableMapOf<String, FocusRequester>() }
    var focusedSeasonId by rememberSaveable { mutableStateOf<String?>(null) }
    var backFocused by remember { mutableStateOf(false) }
    var readingFocused by remember(loadedDetail?.id) { mutableStateOf(false) }
    var pendingFocusId by remember { mutableStateOf<String?>(null) }
    var focusSequence by remember { mutableIntStateOf(0) }
    var readyVersion by remember { mutableIntStateOf(0) }
    val navigationScope = LocalTvNavigationFocusScope.current
    val currentFocusedSeasonId by rememberUpdatedState(focusedSeasonId)
    val currentSeasonIds by rememberUpdatedState(seasonIds)
    val currentReadingFocused by rememberUpdatedState(readingFocused)
    val currentBackFocused by rememberUpdatedState(backFocused)
    val screenTitle = stringResource(R.string.tvDetail_showTitle)

    fun requestSeasonFocus(id: String) {
        pendingFocusId = id
        focusSequence += 1
    }

    fun restoreSeasonFocus() {
        val target = focusedSeasonId?.takeIf { it in seasonIds } ?: seasonIds.firstOrNull()
        if (target != null) {
            requestSeasonFocus(target)
        } else {
            backFocus.requestFocus()
        }
    }

    LaunchedEffect(state) {
        if (state is TvShowDetailState.Loading) {
            readingFocused = false
            backFocus.requestFocus()
        }
    }
    LaunchedEffect(loadedDetail?.id, seasonIds) {
        if (loadedDetail == null) return@LaunchedEffect
        val target = focusedSeasonId?.takeIf { it in seasonIds } ?: seasonIds.firstOrNull()
        if (target != null) {
            focusedSeasonId = target
            requestSeasonFocus(target)
        } else {
            backFocus.requestFocus()
        }
    }
    LaunchedEffect(
        pendingFocusId,
        focusSequence,
        readyVersion,
        loadedDetail?.id,
        seasonIds,
        navigationScope?.railOwnsDeliberateFocus
    ) {
        val requested = pendingFocusId ?: return@LaunchedEffect
        val target = requested.takeIf { it in seasonIds }
            ?: focusedSeasonId?.takeIf { it in seasonIds }
            ?: seasonIds.firstOrNull()
        if (target == null) {
            pendingFocusId = null
            return@LaunchedEffect
        }
        if (target != requested) {
            focusedSeasonId = target
            pendingFocusId = target
            return@LaunchedEffect
        }
        if (navigationScope?.railOwnsDeliberateFocus == true) return@LaunchedEffect
        val lazyIndex = SHOW_SEASONS_START_INDEX + seasonIds.indexOf(target)
        awaitTvDetailListLayout(listState)
        val visible = listState.layoutInfo.visibleItemsInfo.any {
            it.index == lazyIndex && it.size > 0
        }
        if (!visible) {
            listState.scrollToItem(lazyIndex)
            awaitTvDetailListLayout(listState)
        }
        val requester = focusRequesters[target] ?: return@LaunchedEffect
        if (requester.requestFocus()) {
            focusedSeasonId = target
            if (pendingFocusId == target) pendingFocusId = null
            navigationScope?.state?.clearPendingContentRestore()
        }
    }
    DisposableEffect(navigationScope?.state, loadedDetail?.id) {
        val unregister = navigationScope?.state?.registerContentFocusEntry {
            if (currentReadingFocused) {
                readingFocus.requestFocus()
                return@registerContentFocusEntry true
            }
            val ids = currentSeasonIds
            val target = currentFocusedSeasonId?.takeIf { it in ids } ?: ids.firstOrNull()
            when {
                currentBackFocused -> {
                    backFocus.requestFocus()
                    true
                }
                target != null -> {
                    requestSeasonFocus(target)
                    true
                }
                else -> {
                    backFocus.requestFocus()
                    false
                }
            }
        }
        onDispose { unregister?.invoke() }
    }

    fun moveSeason(offset: Int): Boolean {
        val current = focusedSeasonId ?: return false
        val currentIndex = seasonIds.indexOf(current)
        if (currentIndex < 0) return false
        val next = seasonIds.getOrNull(currentIndex + offset) ?: return false
        requestSeasonFocus(next)
        return true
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
            val viewportHeightPx = listState.layoutInfo.viewportSize.height
            val minStepPx = with(density) { MarinerSpacing.minTouchTarget.roundToPx() }
            val page = tvDetailReadingPagePx(viewportHeightPx, minStepPx)
            if (readingFocused) {
                return@onPreviewKeyEvent when (event.key) {
                    Key.DirectionDown -> {
                        if (listState.canScrollForward) {
                            listState.dispatchRawDelta(page)
                        }
                        true
                    }
                    Key.DirectionUp -> {
                        if (listState.canScrollBackward) {
                            val consumed = listState.dispatchRawDelta(-page)
                            if (consumed > -page || !listState.canScrollBackward) {
                                restoreSeasonFocus()
                            }
                        } else {
                            restoreSeasonFocus()
                        }
                        true
                    }
                    else -> false
                }
            }
            when (event.key) {
                Key.DirectionUp -> {
                    if (backFocused) {
                        true
                    } else if (
                        seasonIds.isEmpty() ||
                        focusedSeasonId == seasonIds.firstOrNull()
                    ) {
                        backFocus.requestFocus()
                        true
                    } else {
                        moveSeason(-1)
                    }
                }
                Key.DirectionDown -> {
                    if (backFocused) {
                        val target = focusedSeasonId?.takeIf { it in seasonIds }
                            ?: seasonIds.firstOrNull()
                        if (target != null) {
                            requestSeasonFocus(target)
                            true
                        } else if (listState.canScrollForward) {
                            readingFocus.requestFocus()
                            listState.dispatchRawDelta(page)
                            true
                        } else {
                            false
                        }
                    } else {
                        val currentIndex = seasonIds.indexOf(focusedSeasonId)
                        when {
                            currentIndex < 0 && seasonIds.isNotEmpty() -> {
                                requestSeasonFocus(seasonIds.first())
                                true
                            }
                            currentIndex >= 0 && currentIndex < seasonIds.lastIndex -> {
                                moveSeason(1)
                            }
                            listState.canScrollForward -> {
                                readingFocus.requestFocus()
                                listState.dispatchRawDelta(page)
                                true
                            }
                            else -> true
                        }
                    }
                }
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
        onBackFocusChanged = { focused ->
            backFocused = focused
            if (focused && loadedDetail != null) {
                navigationScope?.state?.clearPendingContentRestore()
            }
        },
        modifier = modifier.then(keyHandler)
    ) { frame ->
        when (state) {
            TvShowDetailState.Loading -> TvLoadingState(
                message = stringResource(R.string.tvDetail_loading),
                modifier = Modifier.fillMaxSize()
            )
            is TvShowDetailState.Error -> TvErrorState(
                title = stringResource(R.string.tvDetail_couldNotLoad),
                message = state.message,
                onRetry = onRetry,
                modifier = Modifier.fillMaxSize()
            )
            is TvShowDetailState.Loaded -> {
                val spec = remember(frame.topChromeHeight, frame.verticalSafe, density) {
                    TvDetailBringIntoViewSpec(
                        topInsetPx = with(density) { frame.topChromeHeight.roundToPx() },
                        bottomInsetPx = with(density) { frame.verticalSafe.roundToPx() }
                    )
                }
                CompositionLocalProvider(LocalBringIntoViewSpec provides spec) {
                    ShowDetailLoaded(
                        detail = state.detail,
                        frame = frame,
                        listState = listState,
                        readingFocus = readingFocus,
                        readingFocused = readingFocused,
                        onReadingFocusChanged = { focused ->
                            readingFocused = focused
                            if (focused) {
                                navigationScope?.state?.clearPendingContentRestore()
                            }
                        },
                        focusRequesters = focusRequesters,
                        onSeasonFocusChanged = { seasonId, focused ->
                            if (focused) {
                                focusedSeasonId = seasonId
                                if (pendingFocusId == seasonId) pendingFocusId = null
                                navigationScope?.state?.clearPendingContentRestore()
                            }
                        },
                        onRequesterRegistered = { readyVersion += 1 },
                        onOpenSeason = onOpenSeason
                    )
                }
            }
        }
    }
}

private const val SHOW_SEASONS_START_INDEX = 2
