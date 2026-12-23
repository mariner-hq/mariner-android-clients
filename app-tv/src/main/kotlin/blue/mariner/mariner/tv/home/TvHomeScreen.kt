package blue.mariner.mariner.tv.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSectionHeader
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvActionButton
import blue.mariner.mariner.tv.components.TvEmptyState
import blue.mariner.mariner.tv.components.TvErrorState
import blue.mariner.mariner.tv.components.TvLoadingState
import blue.mariner.mariner.tv.components.TvNoticeBanner
import blue.mariner.mariner.tv.components.TvTopBar
import blue.mariner.mariner.tv.discovery.TvEntryKind

@Stable
private class TvHomeFocusTracker {
    var outsideSource by mutableStateOf<String?>(null)
        private set

    fun update(source: String, isFocused: Boolean) {
        if (isFocused) {
            outsideSource = source
        } else if (outsideSource == source) {
            outsideSource = null
        }
    }

    fun clearOutsideFocus() {
        outsideSource = null
    }
}

private fun Modifier.trackHomeFocus(tracker: TvHomeFocusTracker, source: String): Modifier =
    onFocusChanged { focusState -> tracker.update(source, focusState.isFocused) }

@Composable
fun TvHomeRoute(
    onOpenBrowse: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenAccount: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    viewModel: TvHomeViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    TvHomeScreen(
        state = state,
        onRetry = viewModel::retry,
        onRefresh = viewModel::refresh,
        onOpenBrowse = onOpenBrowse,
        onOpenSearch = onOpenSearch,
        onOpenAccount = onOpenAccount,
        onOpenItem = onOpenItem,
        onOpenShow = onOpenShow
    )
}

@Composable
fun TvHomeScreen(
    state: TvHomeUiState,
    onRetry: () -> Unit,
    onRefresh: () -> Unit,
    onOpenBrowse: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenAccount: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val browseFocus = remember { FocusRequester() }
    val focusTracker = remember { TvHomeFocusTracker() }
    LaunchedEffect(state.state) {
        if (state.state == TvHomeState.Loading) {
            browseFocus.requestFocus()
        }
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        TvTopBar(title = stringResource(R.string.tvShell_home)) {
            TvActionButton(
                text = stringResource(R.string.tvShell_libraries),
                onClick = onOpenBrowse,
                modifier = Modifier
                    .focusRequester(browseFocus)
                    .trackHomeFocus(focusTracker, "browse"),
                primary = false
            )
            TvActionButton(
                text = stringResource(R.string.tvShell_search),
                onClick = onOpenSearch,
                modifier = Modifier.trackHomeFocus(focusTracker, "search"),
                primary = false
            )
            TvActionButton(
                text = stringResource(R.string.tvShell_account),
                onClick = onOpenAccount,
                modifier = Modifier.trackHomeFocus(focusTracker, "account"),
                primary = false
            )
        }
        if (state.displayName.isNotBlank()) {
            Text(
                text = stringResource(R.string.tvShell_signedInAs, state.displayName),
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.OnSurfaceVariant,
                modifier = Modifier.padding(
                    horizontal = MarinerSpacing.lg,
                    vertical = MarinerSpacing.xs
                )
            )
        }
        when (val contentState = state.state) {
            TvHomeState.Loading -> TvLoadingState(
                message = stringResource(R.string.tvHome_loading),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is TvHomeState.Error -> TvErrorState(
                title = stringResource(R.string.tvHome_couldNotLoad),
                message = contentState.message,
                onRetry = onRetry,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is TvHomeState.Loaded -> TvHomeLoaded(
                state = contentState,
                focusTracker = focusTracker,
                onRefresh = onRefresh,
                onOpenItem = onOpenItem,
                onOpenShow = onOpenShow,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
}

@Composable
private fun TvHomeLoaded(
    state: TvHomeState.Loaded,
    focusTracker: TvHomeFocusTracker,
    onRefresh: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (state.content.isEmpty) {
        Column(
            modifier = modifier.padding(MarinerSpacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            state.refreshError?.let { message ->
                TvNoticeBanner(
                    message = message,
                    accent = MarinerPalette.Error,
                    modifier = Modifier.padding(bottom = MarinerSpacing.md)
                )
            }
            TvEmptyState(
                title = stringResource(R.string.tvHome_emptyTitle),
                message = stringResource(
                    if (state.content.hasLibraries) {
                        R.string.tvHome_emptyNoItems
                    } else {
                        R.string.tvHome_emptyMessage
                    }
                ),
                actionText = stringResource(R.string.tvCommon_refresh),
                onAction = onRefresh
            )
        }
        return
    }
    val shelves = remember(state.content.rows) { buildTvHomeShelves(state.content.rows) }
    val listState = rememberLazyListState()
    val rowStates = remember { mutableMapOf<String, LazyListState>() }
    val cardRequesters = remember { mutableMapOf<TvHomeFocusTarget, TvHomeCardFocus>() }
    var readyVersion by remember { mutableIntStateOf(0) }
    var savedShelfKey by rememberSaveable { mutableStateOf<String?>(null) }
    var savedCardKey by rememberSaveable { mutableStateOf<String?>(null) }
    var currentFocused by remember { mutableStateOf<TvHomeFocusTarget?>(null) }
    var focusRequest by remember { mutableStateOf<TvHomeFocusRequest?>(null) }
    var requestSequence by remember { mutableLongStateOf(0L) }
    var initialFocusHandled by remember { mutableStateOf(false) }
    val layoutDirection = LocalLayoutDirection.current

    fun requestFocus(target: TvHomeFocusTarget, keepVerticalPosition: Boolean = false) {
        requestSequence += 1
        focusRequest = TvHomeFocusRequest(target, requestSequence, keepVerticalPosition)
    }

    fun clearFocusRequest(sequence: Long) {
        if (focusRequest?.sequence == sequence) focusRequest = null
    }

    val onFocusRequester: (TvHomeFocusTarget, TvHomeCardFocus, Boolean) -> Unit =
        { target, focus, placed ->
            if (placed) {
                val previous = cardRequesters.put(target, focus)
                if (previous !== focus && focusRequest?.target == target) readyVersion += 1
            } else if (cardRequesters[target] === focus) {
                cardRequesters.remove(target)
                if (focusRequest?.target == target) readyVersion += 1
            }
        }
    val onRowState: (String, LazyListState, Boolean) -> Unit = { shelfKey, rowState, placed ->
        if (placed) {
            val previous = rowStates.put(shelfKey, rowState)
            if (previous !== rowState && focusRequest?.target?.shelfKey == shelfKey) {
                readyVersion += 1
            }
        } else if (rowStates[shelfKey] === rowState) {
            rowStates.remove(shelfKey)
            if (focusRequest?.target?.shelfKey == shelfKey) readyVersion += 1
        }
    }
    val onFocusGained: (TvHomeFocusTarget) -> Unit = { target ->
        savedShelfKey = target.shelfKey
        savedCardKey = target.cardKey
        currentFocused = target
        focusRequest = null
    }
    val onFocusLost: (TvHomeFocusTarget) -> Unit = { target ->
        if (currentFocused == target) currentFocused = null
    }
    val onDirectionKey: (TvHomeDirection) -> Boolean = { direction ->
        val pending = focusRequest
        val pendingLocation = pending?.let { locateTvHomeTarget(shelves, it.target) }
        if (pending != null && pendingLocation == null) {
            clearFocusRequest(pending.sequence)
        }
        val focused = when {
            pending != null && pendingLocation != null -> pending.target
            else -> currentFocused?.takeIf { locateTvHomeTarget(shelves, it) != null }
        }
        if (focused == null) {
            false
        } else {
            val next = tvHomeDirectionTarget(
                shelves = shelves,
                current = focused,
                direction = direction,
                isRtl = layoutDirection == LayoutDirection.Rtl
            )
            if (next == null) {
                false
            } else {
                val horizontal = direction == TvHomeDirection.Left ||
                    direction == TvHomeDirection.Right
                val sameFocusedShelf = currentFocused?.shelfKey == next.shelfKey
                requestFocus(
                    next,
                    keepVerticalPosition = horizontal && sameFocusedShelf
                )
                true
            }
        }
    }

    LaunchedEffect(shelves) {
        if (shelves.isEmpty()) {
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
        val saved = savedShelfKey?.let { shelfKey ->
            savedCardKey?.let { cardKey -> TvHomeFocusTarget(shelfKey, cardKey) }
        }
        val exact = saved?.takeIf { locateTvHomeTarget(shelves, it) != null }
        val target = exact ?: fallbackTvHomeTarget(shelves, saved)
        if (target != null) {
            if (exact == null) {
                savedShelfKey = target.shelfKey
                savedCardKey = target.cardKey
            }
            if (currentFocused != target) {
                requestFocus(target)
            }
        }
    }

    val preludeCount = if (state.refreshError != null) 2 else 1
    LaunchedEffect(
        focusRequest?.sequence,
        shelves,
        preludeCount,
        readyVersion,
        focusTracker.outsideSource
    ) {
        val request = focusRequest ?: return@LaunchedEffect
        if (focusTracker.outsideSource != null) {
            clearFocusRequest(request.sequence)
            return@LaunchedEffect
        }
        val location = locateTvHomeTarget(shelves, request.target)
        if (location == null) {
            clearFocusRequest(request.sequence)
            return@LaunchedEffect
        }
        val itemIndex = preludeCount + location.shelfIndex
        if (!request.keepVerticalPosition && !listState.isItemVisible(itemIndex)) {
            listState.scrollToItem(itemIndex)
        }
        val rowState = rowStates[request.target.shelfKey] ?: return@LaunchedEffect
        if (!rowState.isItemFullyVisible(location.cardIndex)) {
            rowState.scrollToItem(location.cardIndex)
        }
        val focus = cardRequesters[request.target] ?: return@LaunchedEffect
        if (!request.keepVerticalPosition) {
            focus.bringIntoView.bringIntoView()
        }
        if (focusRequest?.sequence != request.sequence) return@LaunchedEffect
        if (focusTracker.outsideSource != null ||
            locateTvHomeTarget(shelves, request.target) == null
        ) {
            clearFocusRequest(request.sequence)
            return@LaunchedEffect
        }
        val moved = focus.requester.requestFocus()
        if (!moved || focusRequest?.sequence == request.sequence) {
            clearFocusRequest(request.sequence)
        }
    }

    LazyColumn(
        modifier = modifier,
        state = listState,
        contentPadding = PaddingValues(vertical = MarinerSpacing.md),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.lg)
    ) {
        item(key = CONTROLS_ITEM_KEY) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = MarinerSpacing.lg),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (state.isRefreshing) {
                    Text(
                        text = stringResource(R.string.tvCommon_loadingAccessibility),
                        style = MaterialTheme.typography.labelLarge,
                        color = MarinerPalette.PortLight
                    )
                }
                TvActionButton(
                    text = stringResource(R.string.tvCommon_refresh),
                    onClick = onRefresh,
                    enabled = !state.isRefreshing,
                    modifier = Modifier.trackHomeFocus(focusTracker, "refresh"),
                    primary = false
                )
            }
        }
        state.refreshError?.let { message ->
            item(key = NOTICE_ITEM_KEY) {
                TvNoticeBanner(
                    message = message,
                    accent = MarinerPalette.Error,
                    modifier = Modifier.padding(horizontal = MarinerSpacing.lg)
                )
            }
        }
        items(
            items = shelves,
            key = { shelf -> SHELF_ITEM_KEY_PREFIX + shelf.key }
        ) { shelf ->
            TvHomeShelf(
                shelf = shelf,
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

@Composable
private fun TvHomeShelf(
    shelf: TvHomeShelf,
    onRowState: (String, LazyListState, Boolean) -> Unit,
    onCardRequester: (TvHomeFocusTarget, TvHomeCardFocus, Boolean) -> Unit,
    onFocusGained: (TvHomeFocusTarget) -> Unit,
    onFocusLost: (TvHomeFocusTarget) -> Unit,
    onDirectionKey: (TvHomeDirection) -> Boolean,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit
) {
    val listState = rememberLazyListState()
    DisposableEffect(shelf.key, listState) {
        onRowState(shelf.key, listState, true)
        onDispose { onRowState(shelf.key, listState, false) }
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = MarinerSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
        ) {
            shelf.row.eyebrow?.let { eyebrow ->
                Text(
                    text = eyebrow,
                    style = MaterialTheme.typography.labelMedium,
                    color = MarinerPalette.PortLight
                )
            }
            MarinerSectionHeader(title = shelf.row.title)
        }
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            state = listState,
            contentPadding = PaddingValues(
                horizontal = MarinerSpacing.lg,
                vertical = MarinerSpacing.xs
            ),
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            items(
                items = shelf.cards,
                key = { entry -> entry.key }
            ) { entry ->
                TvHomeCard(
                    card = entry.card,
                    target = TvHomeFocusTarget(shelf.key, entry.key),
                    onFocusRequester = onCardRequester,
                    onFocusGained = onFocusGained,
                    onFocusLost = onFocusLost,
                    onDirectionKey = onDirectionKey,
                    onClick = {
                        when (entry.card.kind) {
                            TvEntryKind.Show -> onOpenShow(entry.card.id)
                            TvEntryKind.Item -> onOpenItem(entry.card.id)
                        }
                    }
                )
            }
        }
    }
}

private const val CONTROLS_ITEM_KEY = "home-controls"
private const val NOTICE_ITEM_KEY = "home-refresh-notice"
private const val SHELF_ITEM_KEY_PREFIX = "home-shelf:"
