package blue.mariner.mariner.tv.home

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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvNoticeBanner
import blue.mariner.mariner.tv.discovery.TvEntryKind
import blue.mariner.mariner.tv.navigation.LocalTvNavigationFocusScope

@Composable
internal fun TvHomeFeed(
    state: TvHomeState.Loaded,
    displayName: String,
    focusTracker: TvHomeFocusTracker,
    metrics: TvHomeLayoutMetrics,
    viewportHeight: Dp,
    lowerShelfSpacingPx: Int,
    onRefresh: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    onPlay: (String, String) -> Unit
) {
    val spotlight = state.content.spotlight
    val shelves = remember(state.content.rows) { buildTvHomeShelves(state.content.rows) }
    val listState = rememberLazyListState()
    val shelfContentHeights = remember(shelves) { mutableStateMapOf<String, Int>() }
    val rowStates = remember { mutableMapOf<String, LazyListState>() }
    val focusHandles = remember { mutableMapOf<TvHomeFocusTarget, TvHomeFocusHandle>() }
    var readyVersion by remember { mutableIntStateOf(0) }
    var savedKind by rememberSaveable { mutableStateOf<String?>(null) }
    var savedShelfKey by rememberSaveable { mutableStateOf<String?>(null) }
    var savedCardKey by rememberSaveable { mutableStateOf<String?>(null) }
    var currentFocused by remember { mutableStateOf<TvHomeFocusTarget?>(null) }
    var focusRequest by remember { mutableStateOf<TvHomeFocusRequest?>(null) }
    var requestSequence by remember { mutableLongStateOf(0L) }
    var initialFocusHandled by remember { mutableStateOf(false) }
    val layoutDirection = LocalLayoutDirection.current
    val density = LocalDensity.current
    val lowerShelfSpacing = with(density) { lowerShelfSpacingPx.toDp() }
    val existingBottomInset =
        viewportHeight * MarinerSpacing.TV_OVERSCAN_INSET_FRACTION +
            metrics.spacing.feedVerticalPadding
    val finalLowerShelf = shelves.takeIf { it.size > 1 }?.lastOrNull()
    val finalLowerShelfContentHeightPx = finalLowerShelf?.let { shelf ->
        shelfContentHeights[shelf.key] ?: shelfContentHeights.values.minOrNull()
    } ?: 0
    val landingBottomInsetPx = tvHomeShelfLandingBottomInsetPx(
        containerSizePx = with(density) { viewportHeight.toPx() },
        shelfContentHeightPx = finalLowerShelfContentHeightPx,
        existingBottomInsetPx = with(density) { existingBottomInset.toPx() }
    )
    val landingBottomInset = with(density) { landingBottomInsetPx.toDp() }
    val navigationFocusScope = LocalTvNavigationFocusScope.current
    val railOwnsDeliberateFocus = navigationFocusScope?.railOwnsDeliberateFocus == true
    val navigationFocusState = navigationFocusScope?.state
    val refreshFocus = remember { FocusRequester() }
    val columnBringIntoViewSpec = remember { HomeColumnBringIntoViewSpec() }

    fun decodeSavedTarget(): TvHomeFocusTarget? = when (savedKind) {
        KIND_HERO_PRIMARY -> TvHomeFocusTarget.SpotlightPrimary
        KIND_HERO_DETAILS -> TvHomeFocusTarget.SpotlightDetails
        KIND_CARD -> savedShelfKey?.let { shelfKey ->
            savedCardKey?.let { cardKey -> TvHomeFocusTarget.Card(shelfKey, cardKey) }
        }
        else -> null
    }

    fun rememberTarget(target: TvHomeFocusTarget) {
        when (target) {
            TvHomeFocusTarget.SpotlightPrimary -> {
                savedKind = KIND_HERO_PRIMARY
                savedShelfKey = null
                savedCardKey = null
            }
            TvHomeFocusTarget.SpotlightDetails -> {
                savedKind = KIND_HERO_DETAILS
                savedShelfKey = null
                savedCardKey = null
            }
            is TvHomeFocusTarget.Card -> {
                savedKind = KIND_CARD
                savedShelfKey = target.shelfKey
                savedCardKey = target.cardKey
            }
        }
    }

    fun requestFocus(target: TvHomeFocusTarget, keepVerticalPosition: Boolean = false) {
        requestSequence += 1
        focusRequest = TvHomeFocusRequest(target, requestSequence, keepVerticalPosition)
    }

    fun clearFocusRequest(sequence: Long) {
        if (focusRequest?.sequence == sequence) focusRequest = null
    }

    fun restoreSavedFocus(forceRequest: Boolean = false): Boolean {
        val previous = decodeSavedTarget()
        val target = fallbackTvHomeFocusTarget(shelves, spotlight, previous) ?: return false
        if (target != previous) rememberTarget(target)
        if (forceRequest || currentFocused != target) requestFocus(target)
        return true
    }

    DisposableEffect(navigationFocusState, shelves, spotlight) {
        val unregister = navigationFocusState?.registerContentFocusEntry {
            focusTracker.clearOutsideFocus()
            restoreSavedFocus(forceRequest = true)
        }
        onDispose { unregister?.invoke() }
    }

    val onFocusRequester: (TvHomeFocusTarget, TvHomeFocusHandle, Boolean) -> Unit =
        { target, handle, placed ->
            if (placed) {
                val previous = focusHandles.put(target, handle)
                if (previous !== handle && focusRequest?.target == target) readyVersion += 1
            } else if (focusHandles[target] === handle) {
                focusHandles.remove(target)
                if (focusRequest?.target == target) readyVersion += 1
            }
        }
    val onRowState: (String, LazyListState, Boolean) -> Unit = { shelfKey, rowState, placed ->
        if (placed) {
            val previous = rowStates.put(shelfKey, rowState)
            if (previous !== rowState && focusRequest?.target?.shelfKeyOrNull() == shelfKey) {
                readyVersion += 1
            }
        } else if (rowStates[shelfKey] === rowState) {
            rowStates.remove(shelfKey)
            if (focusRequest?.target?.shelfKeyOrNull() == shelfKey) readyVersion += 1
        }
    }
    val onFocusGained: (TvHomeFocusTarget) -> Unit = { target ->
        rememberTarget(target)
        focusTracker.clearOutsideFocus()
        navigationFocusState?.clearPendingContentRestore()
        currentFocused = target
        focusRequest = null
    }
    val onFocusLost: (TvHomeFocusTarget) -> Unit = { target ->
        if (currentFocused == target) currentFocused = null
    }
    val onDirectionKey: (TvHomeDirection) -> Boolean = { direction ->
        val pending = focusRequest
        val pendingLocation = pending?.let { locateTvHomeTarget(shelves, spotlight, it.target) }
        if (pending != null && pendingLocation == null) clearFocusRequest(pending.sequence)
        val focused = when {
            pending != null && pendingLocation != null -> pending.target
            else -> currentFocused?.takeIf {
                locateTvHomeTarget(shelves, spotlight, it) != null
            }
        }
        if (focused == null) {
            false
        } else {
            val next = tvHomeDirectionTarget(
                shelves = shelves,
                spotlight = spotlight,
                current = focused,
                direction = direction,
                isRtl = layoutDirection == LayoutDirection.Rtl
            )
            if (next == null) {
                if (
                    direction == TvHomeDirection.Down &&
                    focused is TvHomeFocusTarget.Card
                ) {
                    // Keep focus on the final shelf card instead of letting spatial
                    // focus escape out of content and onto the navigation rail.
                    true
                } else if (
                    direction == TvHomeDirection.Up &&
                    focused !is TvHomeFocusTarget.Card
                ) {
                    refreshFocus.requestFocus()
                    true
                } else {
                    false
                }
            } else {
                val horizontal = direction == TvHomeDirection.Left ||
                    direction == TvHomeDirection.Right
                val sameFocusedShelf = currentFocused is TvHomeFocusTarget.Card &&
                    next is TvHomeFocusTarget.Card &&
                    currentFocused?.shelfKeyOrNull() == next.shelfKey
                requestFocus(next, keepVerticalPosition = horizontal && sameFocusedShelf)
                true
            }
        }
    }

    suspend fun landOnShelf(itemIndex: Int, shelfIndex: Int) {
        if (shelfIndex == 0) {
            if (
                listState.firstVisibleItemIndex != 0 ||
                listState.firstVisibleItemScrollOffset != 0
            ) {
                listState.scrollToItem(0)
            }
            return
        }
        val layoutInfo = listState.layoutInfo
        val viewportStart = layoutInfo.viewportStartOffset.toFloat()
        val containerSize = layoutInfo.viewportEndOffset.toFloat() - viewportStart
        val topPadding = lowerShelfSpacingPx.toFloat()
        if (containerSize <= 0f) {
            listState.scrollToItem(itemIndex)
            return
        }
        val item = layoutInfo.visibleItemsInfo.firstOrNull { it.index == itemIndex }
        val alreadyLanded = item != null &&
            item.offset <= layoutInfo.viewportStartOffset &&
            tvHomeShelfContentInsideSafe(
                itemOffset = item.offset.toFloat(),
                itemSize = item.size.toFloat(),
                viewportStartOffset = viewportStart,
                topPadding = topPadding,
                containerSize = containerSize
            )
        if (!alreadyLanded) {
            val contentPaddingTop = with(density) {
                metrics.spacing.feedVerticalPadding.roundToPx()
            }.toFloat()
            val scrollOffset = tvHomeShelfLandingScrollOffset(
                contentPaddingTop = contentPaddingTop,
                topPadding = topPadding,
                containerSize = containerSize
            )
            listState.scrollToItem(itemIndex, scrollOffset)
        }
    }

    LaunchedEffect(shelves, spotlight) {
        if (shelves.isEmpty() && spotlight == null) {
            focusRequest = null
            return@LaunchedEffect
        }
        val restore = !initialFocusHandled
        initialFocusHandled = true
        if (restore) {
            focusTracker.clearOutsideFocus()
        } else if (focusTracker.outsideSource != null) {
            return@LaunchedEffect
        }
        if (railOwnsDeliberateFocus) return@LaunchedEffect
        restoreSavedFocus()
    }

    val preludeCount = if (state.refreshError != null) 2 else 1
    LaunchedEffect(
        focusRequest?.sequence,
        shelves,
        spotlight,
        preludeCount,
        readyVersion,
        focusTracker.outsideSource,
        railOwnsDeliberateFocus
    ) {
        val request = focusRequest ?: return@LaunchedEffect
        if (focusTracker.outsideSource != null || railOwnsDeliberateFocus) {
            clearFocusRequest(request.sequence)
            return@LaunchedEffect
        }
        val location = locateTvHomeTarget(shelves, spotlight, request.target)
        if (location == null) {
            clearFocusRequest(request.sequence)
            return@LaunchedEffect
        }
        val handle: TvHomeFocusHandle
        when (location) {
            TvHomeTargetLocation.Spotlight -> {
                if (!request.keepVerticalPosition) listState.scrollToItem(0)
                handle = focusHandles[request.target] ?: return@LaunchedEffect
                if (!request.keepVerticalPosition) {
                    columnBringIntoViewSpec.bringIntoViewSafely(handle.bringIntoView)
                }
            }
            is TvHomeTargetLocation.Card -> {
                val itemIndex = preludeCount + location.shelfIndex
                if (!request.keepVerticalPosition) {
                    landOnShelf(itemIndex, location.shelfIndex)
                }
                val rowState = rowStates[location.shelf.key] ?: return@LaunchedEffect
                if (!rowState.isItemFullyVisible(location.cardIndex)) {
                    rowState.scrollToItem(location.cardIndex)
                }
                handle = focusHandles[request.target] ?: return@LaunchedEffect
            }
        }
        if (focusRequest?.sequence != request.sequence) return@LaunchedEffect
        if (
            focusTracker.outsideSource != null ||
            railOwnsDeliberateFocus ||
            locateTvHomeTarget(shelves, spotlight, request.target) == null
        ) {
            clearFocusRequest(request.sequence)
            return@LaunchedEffect
        }
        val moved = handle.requester.requestFocus()
        if (!moved || focusRequest?.sequence == request.sequence) {
            clearFocusRequest(request.sequence)
        }
    }

    val onRefreshDown: () -> Boolean = {
        val target = defaultTvHomeFocusTarget(shelves, spotlight)
        if (target != null) {
            focusTracker.clearOutsideFocus()
            requestFocus(target)
            true
        } else {
            false
        }
    }
    val refreshModifier = Modifier.tvHomeRefreshTarget(
        focusRequester = refreshFocus,
        tracker = focusTracker,
        onDirectionDown = onRefreshDown
    )

    CompositionLocalProvider(LocalBringIntoViewSpec provides columnBringIntoViewSpec) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(
                top = metrics.spacing.feedVerticalPadding,
                bottom = landingBottomInset
            ),
            verticalArrangement = Arrangement.Top
        ) {
            if (spotlight != null) {
                item(key = HERO_ITEM_KEY) {
                    TvHomeHero(
                        spotlight = spotlight,
                        metrics = metrics,
                        displayName = displayName,
                        isRefreshing = state.isRefreshing,
                        onRefresh = onRefresh,
                        onPlay = { onPlay(spotlight.id, spotlight.title) },
                        onDetails = {
                            when (spotlight.kind) {
                                TvEntryKind.Show -> onOpenShow(spotlight.id)
                                TvEntryKind.Item -> onOpenItem(spotlight.id)
                            }
                        },
                        onFocusRequester = onFocusRequester,
                        onFocusGained = onFocusGained,
                        onFocusLost = onFocusLost,
                        onDirectionKey = onDirectionKey,
                        refreshFocus = refreshFocus,
                        focusTracker = focusTracker,
                        onRefreshDown = onRefreshDown
                    )
                }
            } else {
                item(key = CONTROLS_ITEM_KEY) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = metrics.spacing.shelfHorizontalPadding),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(
                            metrics.spacing.heroTextGap
                        )
                    ) {
                        TvHomeChromeAction(
                            text = stringResource(R.string.tvCommon_refresh),
                            onClick = onRefresh,
                            isRefreshing = state.isRefreshing,
                            metrics = metrics,
                            modifier = refreshModifier
                        )
                        if (state.isRefreshing) {
                            Text(
                                text = stringResource(R.string.tvCommon_loadingAccessibility),
                                style = metrics.typography.chromeLabel,
                                color = MarinerPalette.PortLight,
                                modifier = Modifier.semantics {
                                    liveRegion = LiveRegionMode.Polite
                                }
                            )
                        }
                    }
                }
            }
            state.refreshError?.let { message ->
                item(key = NOTICE_ITEM_KEY) {
                    TvNoticeBanner(
                        message = message,
                        accent = MarinerPalette.Error,
                        modifier = Modifier.padding(
                            horizontal = metrics.spacing.shelfHorizontalPadding,
                            vertical = MarinerSpacing.xs
                        )
                    )
                }
            }
            itemsIndexed(
                items = shelves,
                key = { _, shelf -> SHELF_ITEM_KEY_PREFIX + shelf.key }
            ) { index, shelf ->
                val topSpacing = when {
                    index != 0 -> lowerShelfSpacing
                    state.refreshError != null -> metrics.spacing.shelfEyebrowGap
                    else -> metrics.spacing.heroShelfSpacing
                }
                TvHomeShelf(
                    shelf = shelf,
                    metrics = metrics,
                    modifier = Modifier.padding(top = topSpacing),
                    onContentHeightChanged = { height ->
                        if (height > 0 && shelfContentHeights[shelf.key] != height) {
                            shelfContentHeights[shelf.key] = height
                        }
                    },
                    onRowState = onRowState,
                    onCardRequester = onFocusRequester,
                    onFocusGained = onFocusGained,
                    onFocusLost = onFocusLost,
                    onDirectionKey = onDirectionKey,
                    onOpenItem = onOpenItem,
                    onOpenShow = onOpenShow
                )
            }
        }
    }
}

private fun TvHomeFocusTarget.shelfKeyOrNull(): String? =
    (this as? TvHomeFocusTarget.Card)?.shelfKey

private const val HERO_ITEM_KEY = "home-hero"
private const val CONTROLS_ITEM_KEY = "home-controls"
private const val NOTICE_ITEM_KEY = "home-refresh-notice"
private const val SHELF_ITEM_KEY_PREFIX = "home-shelf:"
private const val KIND_CARD = "card"
private const val KIND_HERO_PRIMARY = "hero-primary"
private const val KIND_HERO_DETAILS = "hero-details"

internal fun Modifier.tvHomeRefreshTarget(
    focusRequester: FocusRequester,
    tracker: TvHomeFocusTracker,
    onDirectionDown: () -> Boolean
): Modifier = focusRequester(focusRequester)
    .trackHomeFocus(tracker, REFRESH_FOCUS_SOURCE)
    .onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
            onDirectionDown()
        } else {
            false
        }
    }
