package blue.mariner.mariner.tv.discovery

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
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
import kotlinx.coroutines.flow.collect

internal const val EPISODES_RETRY_FOCUS_KEY = "tv-detail-episodes-retry"
internal const val EPISODES_LOAD_MORE_FOCUS_KEY = "tv-detail-episodes-load-more"

@Composable
fun TvSeasonDetailRoute(
    seasonId: String,
    onBack: () -> Unit,
    onOpenEpisode: (String) -> Unit,
    viewModel: TvSeasonDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(seasonId) { viewModel.load(seasonId) }
    TvSeasonDetailScreen(
        state = state,
        onBack = onBack,
        onRetry = viewModel::retry,
        onRetryEpisodes = viewModel::retryEpisodes,
        onLoadMore = viewModel::loadMore,
        onOpenEpisode = onOpenEpisode
    )
}

@Composable
fun TvSeasonDetailScreen(
    state: TvSeasonDetailState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onRetryEpisodes: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenEpisode: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val backFocus = remember { FocusRequester() }
    val readingFocus = remember { FocusRequester() }
    val density = LocalDensity.current
    val loadedState = state as? TvSeasonDetailState.Loaded
    val episodeIds = remember(loadedState?.episodes) {
        loadedState?.episodes?.map { it.id }.orEmpty()
    }
    val listState = rememberLazyListState()
    val prefetch = rememberPagePrefetch(
        episodeIds.size,
        loadedState?.hasMore == true &&
            !loadedState.isLoadingEpisodes &&
            !loadedState.isLoadingMore &&
            loadedState.episodesError == null &&
            loadedState.loadMoreError == null,
        onLoadMore
    )
    val credits = rememberCreditFocus(listState, readingFocus)
    val paging = remember(listState) { TvDetailPaging(listState) }
    val listFocus = remember(listState) { TvDetailListFocus(listState) }
    var focusedTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var savedVisibleIndex by rememberSaveable { mutableIntStateOf(0) }
    var savedVisibleOffset by rememberSaveable { mutableIntStateOf(0) }
    var backFocused by remember { mutableStateOf(false) }
    var readingFocused by remember(loadedState?.detail?.id) { mutableStateOf(false) }
    var pendingFocusTarget by remember { mutableStateOf<String?>(null) }
    var focusSequence by remember { mutableIntStateOf(0) }
    val navigationScope = LocalTvNavigationFocusScope.current
    val currentFocusedTarget by rememberUpdatedState(focusedTarget)
    val currentEpisodeIds by rememberUpdatedState(episodeIds)
    val currentReadingFocused by rememberUpdatedState(readingFocused)
    val currentBackFocused by rememberUpdatedState(backFocused)
    val currentEpisodesReady by rememberUpdatedState(
        loadedState?.isLoadingEpisodes != true && episodeIds.isNotEmpty()
    )
    val currentPendingFocusTarget by rememberUpdatedState(pendingFocusTarget)
    val screenTitle = stringResource(R.string.tvDetail_seasonTitle)

    fun requestFocusTarget(target: String) {
        pendingFocusTarget = target
        focusSequence += 1
    }

    fun targetLazyIndex(target: String): Int? {
        val episodeIndex = episodeIds.indexOf(target)
        return when {
            episodeIndex >= 0 -> EPISODES_START_INDEX + episodeIndex
            target == EPISODES_RETRY_FOCUS_KEY ||
                target == EPISODES_LOAD_MORE_FOCUS_KEY ->
                EPISODES_START_INDEX + episodeIds.size
            else -> null
        }
    }

    fun focusTargets(latest: TvSeasonDetailState.Loaded): List<String> {
        if (latest.isLoadingEpisodes) return emptyList()
        return buildList {
            addAll(episodeIds)
            if (latest.episodesError != null) {
                add(EPISODES_RETRY_FOCUS_KEY)
            } else if (latest.episodes.isNotEmpty() && latest.hasMore) {
                add(EPISODES_LOAD_MORE_FOCUS_KEY)
            }
        }
    }

    fun restoreTargetFocus() {
        val latest = loadedState
        val targets = latest?.let(::focusTargets).orEmpty()
        val target = focusedTarget?.takeIf { it in targets } ?: targets.firstOrNull()
        if (target != null) {
            requestFocusTarget(target)
        } else {
            backFocus.requestFocus()
        }
    }

    LaunchedEffect(state) {
        if (state is TvSeasonDetailState.Loading) {
            readingFocused = false
            backFocus.requestFocus()
        }
    }
    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .collect { (index, offset) ->
                if (currentEpisodesReady && currentPendingFocusTarget == null) {
                    savedVisibleIndex = index
                    savedVisibleOffset = offset
                }
            }
    }
    val firstEpisodeId = episodeIds.firstOrNull()
    LaunchedEffect(
        firstEpisodeId,
        loadedState?.isLoadingEpisodes,
        loadedState?.episodesError,
        episodeIds.isEmpty()
    ) {
        val latest = loadedState ?: return@LaunchedEffect
        if (credits.restoring) return@LaunchedEffect
        when {
            latest.isLoadingEpisodes -> {
                pendingFocusTarget = null
                backFocus.requestFocus()
            }
            latest.episodesError != null -> requestFocusTarget(EPISODES_RETRY_FOCUS_KEY)
            episodeIds.isEmpty() -> backFocus.requestFocus()
            else -> {
                val target = focusedTarget?.takeIf { it in episodeIds } ?: firstEpisodeId
                if (target != null) requestFocusTarget(target)
            }
        }
    }
    val showFooterLoadMore = loadedState?.let { latest ->
        !latest.isLoadingEpisodes &&
            latest.episodesError == null &&
            latest.episodes.isNotEmpty() &&
            latest.hasMore
    } == true
    val showFooterRetry = loadedState?.let { latest ->
        !latest.isLoadingEpisodes && latest.episodesError != null
    } == true
    LaunchedEffect(showFooterLoadMore, showFooterRetry, loadedState?.isLoadingMore) {
        if (!showFooterLoadMore && focusedTarget == EPISODES_LOAD_MORE_FOCUS_KEY) {
            val fallback = episodeIds.lastOrNull()
            if (fallback != null) {
                requestFocusTarget(fallback)
            } else {
                backFocus.requestFocus()
            }
        } else if (loadedState?.isLoadingMore == false &&
            focusedTarget == EPISODES_LOAD_MORE_FOCUS_KEY &&
            pendingFocusTarget == null &&
            showFooterLoadMore
        ) {
            requestFocusTarget(EPISODES_LOAD_MORE_FOCUS_KEY)
        }
    }
    LaunchedEffect(
        pendingFocusTarget,
        focusSequence,
        loadedState?.detail?.id,
        loadedState?.isLoadingEpisodes,
        loadedState?.episodesError,
        loadedState?.hasMore,
        episodeIds,
        navigationScope?.railOwnsDeliberateFocus
    ) {
        val latest = loadedState ?: run {
            pendingFocusTarget = null
            return@LaunchedEffect
        }
        val requested = pendingFocusTarget ?: return@LaunchedEffect
        val targets = focusTargets(latest)
        if (targets.isEmpty()) return@LaunchedEffect
        val target = requested.takeIf { it in targets }
            ?: focusedTarget?.takeIf { it in targets }
            ?: targets.first()
        if (target != requested) {
            focusedTarget = target
            pendingFocusTarget = target
            return@LaunchedEffect
        }
        if (navigationScope?.railOwnsDeliberateFocus == true) return@LaunchedEffect
        val lazyIndex = targetLazyIndex(target) ?: run {
            pendingFocusTarget = null
            return@LaunchedEffect
        }
        awaitTvDetailListLayout(listState)
        val layoutCount = listState.layoutInfo.totalItemsCount
        if (
            savedVisibleIndex in 0 until layoutCount &&
            (
                savedVisibleIndex != listState.firstVisibleItemIndex ||
                    savedVisibleOffset != listState.firstVisibleItemScrollOffset
                )
        ) {
            listState.scrollToItem(savedVisibleIndex, savedVisibleOffset)
            awaitTvDetailListLayout(listState)
        }
        if (listFocus.request(target, lazyIndex)) {
            focusedTarget = target
            if (pendingFocusTarget == target) pendingFocusTarget = null
            navigationScope?.state?.clearPendingContentRestore()
        }
    }
    DisposableEffect(navigationScope?.state, loadedState?.detail?.id) {
        val unregister = navigationScope?.state?.registerContentFocusEntry {
            if (credits.restore()) return@registerContentFocusEntry true
            if (currentReadingFocused) {
                readingFocus.requestFocus()
                return@registerContentFocusEntry true
            }
            val ids = currentEpisodeIds
            val target = currentFocusedTarget?.takeIf { it in ids } ?: ids.firstOrNull()
            when {
                currentBackFocused -> {
                    backFocus.requestFocus()
                    true
                }
                target != null -> {
                    requestFocusTarget(target)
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

    val keyHandler = if (loadedState != null) {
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
            val latest = loadedState
            val targets = focusTargets(latest)
            // Repeats can arrive before a lazy row has composed and received focus.
            val current = pendingFocusTarget ?: focusedTarget
            val currentIndex = targets.indexOf(current)
            if (event.key == Key.DirectionDown &&
                latest.isLoadingMore &&
                current == episodeIds.lastOrNull() &&
                !backFocused &&
                !readingFocused
            ) {
                return@onPreviewKeyEvent true
            }
            if (event.key == Key.DirectionDown &&
                (
                    readingFocused ||
                        targets.isEmpty() ||
                        (!backFocused && focusedTarget == targets.lastOrNull())
                    ) &&
                credits.enter()
            ) {
                return@onPreviewKeyEvent true
            }
            val viewportHeightPx = listState.layoutInfo.viewportSize.height
            val minStepPx = with(density) { MarinerSpacing.minTouchTarget.roundToPx() }
            val page = tvDetailReadingPagePx(viewportHeightPx, minStepPx)
            if (readingFocused) {
                return@onPreviewKeyEvent when (event.key) {
                    Key.DirectionDown -> {
                        paging.down(page)
                        true
                    }
                    Key.DirectionUp -> {
                        paging.up(page, ::restoreTargetFocus)
                        true
                    }
                    else -> false
                }
            }
            when (event.key) {
                Key.DirectionUp -> {
                    if (backFocused) {
                        true
                    } else if (currentIndex <= 0) {
                        pendingFocusTarget = null
                        backFocus.requestFocus()
                        true
                    } else {
                        requestFocusTarget(targets[currentIndex - 1])
                        true
                    }
                }
                Key.DirectionDown -> {
                    if (backFocused) {
                        val target = focusedTarget?.takeIf { it in targets }
                            ?: targets.firstOrNull()
                        if (target != null) {
                            requestFocusTarget(target)
                            true
                        } else if (listState.canScrollForward) {
                            paging.enter(readingFocus, page)
                            true
                        } else {
                            false
                        }
                    } else if (targets.isEmpty()) {
                        if (listState.canScrollForward) {
                            paging.enter(readingFocus, page)
                        }
                        true
                    } else {
                        when {
                            currentIndex < 0 -> {
                                requestFocusTarget(targets.first())
                                true
                            }
                            currentIndex < targets.lastIndex -> {
                                requestFocusTarget(targets[currentIndex + 1])
                                true
                            }
                            listState.canScrollForward -> {
                                paging.enter(readingFocus, page)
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
        readingFocused = readingFocused,
        screenTitle = screenTitle,
        onBack = onBack,
        backFocus = backFocus,
        onBackFocusChanged = { focused ->
            backFocused = focused
            if (focused && loadedState != null) {
                navigationScope?.state?.clearPendingContentRestore()
            }
        },
        modifier = modifier.then(keyHandler)
    ) { frame ->
        when (state) {
            TvSeasonDetailState.Loading -> TvLoadingState(
                message = stringResource(R.string.tvDetail_loading),
                modifier = Modifier.fillMaxSize()
            )
            is TvSeasonDetailState.Error -> TvErrorState(
                title = stringResource(R.string.tvDetail_couldNotLoad),
                message = state.message,
                onRetry = onRetry,
                modifier = Modifier.fillMaxSize()
            )
            is TvSeasonDetailState.Loaded -> SeasonDetailLoaded(
                creditsFocus = credits,
                state = state,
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
                listFocus = listFocus,
                onTargetFocused = { id ->
                    focusedTarget = id
                    val index = episodeIds.indexOf(id)
                    if (index >= 0) prefetch(index, 2)
                    if (pendingFocusTarget == id) pendingFocusTarget = null
                    navigationScope?.state?.clearPendingContentRestore()
                },
                onRetryEpisodes = onRetryEpisodes,
                onLoadMore = onLoadMore,
                onOpenEpisode = onOpenEpisode
            )
        }
    }
}

private const val EPISODES_START_INDEX = 2
