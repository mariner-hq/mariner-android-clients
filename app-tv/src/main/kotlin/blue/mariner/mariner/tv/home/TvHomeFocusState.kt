package blue.mariner.mariner.tv.home

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import blue.mariner.mariner.tv.navigation.LocalTvNavigationFocusScope

internal class TvHomeFocus(
    val state: TvHomeFocusState,
    val refreshModifier: Modifier,
    val onGained: (TvHomeFocusTarget) -> Unit,
    val onDirection: (TvHomeDirection) -> Boolean
)

/** Request identity fences suspended scrolls, even for two moves to the same target. */
internal class TvHomeFocusRequest(
    val target: TvHomeFocusTarget,
    val keepVerticalPosition: Boolean = false
)

/** Only the destination survives recreation. Lazy rows and handles belong to this composition. */
internal class TvHomeFocusState(private var saved: TvHomeFocusTarget? = null) {
    val rows = mutableStateMapOf<String, LazyListState>()
    private val handles = mutableStateMapOf<TvHomeFocusTarget, TvHomeFocusHandle>()
    private var current by mutableStateOf<TvHomeFocusTarget?>(null)
    val cardFocused: Boolean by derivedStateOf { current is TvHomeFocusTarget.Card }
    val focusedCard: TvHomeFocusTarget.Card? get() = current as? TvHomeFocusTarget.Card
    var previewRevision by mutableIntStateOf(0)
        private set

    // A cold card can acquire focus before its normal image request finishes.
    // Let the stage recheck the cache when that card leaves its placeholder.
    fun onPlaceholderRemoved(target: TvHomeFocusTarget.Card) {
        if (target == focusedCard) previewRevision++
    }

    var pending by mutableStateOf<TvHomeFocusRequest?>(null)
    var initialFocusHandled = false
    val refresh = FocusRequester()

    fun place(target: TvHomeFocusTarget, handle: TvHomeFocusHandle) {
        if (handles[target] !== handle) handles[target] = handle
    }

    fun remove(target: TvHomeFocusTarget, handle: TvHomeFocusHandle) {
        if (handles.remove(target, handle)) lost(target)
    }

    fun lost(target: TvHomeFocusTarget) {
        if (current == target) current = null
    }

    fun gained(target: TvHomeFocusTarget) {
        saved = target
        current = target
        pending = null
    }

    fun restore(
        shelves: List<TvHomeShelf>,
        spotlight: TvHomeSpotlightUi?,
        force: Boolean = false
    ): Boolean {
        val target = fallbackTvHomeFocusTarget(shelves, spotlight, saved) ?: return false
        saved = target
        if (force || current != target) pending = TvHomeFocusRequest(target)
        return true
    }

    fun move(
        shelves: List<TvHomeShelf>,
        spotlight: TvHomeSpotlightUi?,
        direction: TvHomeDirection,
        isRtl: Boolean
    ): Boolean {
        fun valid(target: TvHomeFocusTarget) =
            locateTvHomeTarget(shelves, spotlight, target) != null
        val queued = pending?.target?.takeIf(::valid)
        if (queued == null) pending = null
        val from = queued ?: current?.takeIf(::valid) ?: return false
        val next = tvHomeDirectionTarget(shelves, spotlight, from, direction, isRtl)
        if (next == null) {
            // Down at the final shelf must not escape to the rail.
            if (from is TvHomeFocusTarget.Card) return direction == TvHomeDirection.Down
            if (direction != TvHomeDirection.Up) return false
            refresh.requestFocus()
            return true
        }
        val horizontal = direction == TvHomeDirection.Left || direction == TvHomeDirection.Right
        val sameShelf = next is TvHomeFocusTarget.Card &&
            (current as? TvHomeFocusTarget.Card)?.shelfKey == next.shelfKey
        pending = TvHomeFocusRequest(next, keepVerticalPosition = horizontal && sameShelf)
        return true
    }

    // Retry only when the pending row or handle changes, not for unrelated lazy placements.
    val pendingRow by derivedStateOf {
        (pending?.target as? TvHomeFocusTarget.Card)?.let { rows[it.shelfKey] }
    }
    val pendingHandle by derivedStateOf { pending?.let { handles[it.target] } }

    fun finish(request: TvHomeFocusRequest) {
        if (pending === request) pending = null
    }

    companion object {
        val Saver = listSaver<TvHomeFocusState, String>(
            save = {
                when (val target = it.saved) {
                    TvHomeFocusTarget.SpotlightPrimary -> listOf("hero-primary")
                    TvHomeFocusTarget.SpotlightDetails -> listOf("hero-details")
                    is TvHomeFocusTarget.Card -> listOf("card", target.shelfKey, target.cardKey)
                    null -> emptyList()
                }
            },
            restore = {
                TvHomeFocusState(
                    when (it.firstOrNull()) {
                        "hero-primary" -> TvHomeFocusTarget.SpotlightPrimary
                        "hero-details" -> TvHomeFocusTarget.SpotlightDetails
                        "card" -> TvHomeFocusTarget.Card(it[1], it[2])
                        else -> null
                    }
                )
            }
        )
    }
}

@Composable
internal fun rememberTvHomeFocus(
    shelves: List<TvHomeShelf>,
    spotlight: TvHomeSpotlightUi?,
    focusTracker: TvHomeFocusTracker,
    listState: LazyListState,
    preludeCount: Int,
    columnBringIntoViewSpec: HomeColumnBringIntoViewSpec,
    landOnShelf: suspend (Int, Int) -> Unit
): TvHomeFocus {
    val state = rememberSaveable(saver = TvHomeFocusState.Saver) { TvHomeFocusState() }
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val navigationFocusScope = LocalTvNavigationFocusScope.current
    val railOwnsDeliberateFocus = navigationFocusScope?.railOwnsDeliberateFocus == true
    val navigationFocusState = navigationFocusScope?.state

    DisposableEffect(navigationFocusState, shelves, spotlight) {
        val unregister = navigationFocusState?.registerContentFocusEntry {
            focusTracker.clearOutsideFocus()
            state.restore(shelves, spotlight, force = true)
        }
        onDispose { unregister?.invoke() }
    }

    LaunchedEffect(shelves, spotlight) {
        if (shelves.isEmpty() && spotlight == null) {
            state.pending = null
            return@LaunchedEffect
        }
        val restore = !state.initialFocusHandled
        state.initialFocusHandled = true
        if (restore) {
            focusTracker.clearOutsideFocus()
        } else if (focusTracker.outsideSource != null) {
            return@LaunchedEffect
        }
        if (railOwnsDeliberateFocus) return@LaunchedEffect
        state.restore(shelves, spotlight)
    }

    LaunchedEffect(
        state.pending,
        shelves,
        spotlight,
        preludeCount,
        state.pendingRow,
        state.pendingHandle,
        focusTracker.outsideSource,
        railOwnsDeliberateFocus
    ) {
        val request = state.pending ?: return@LaunchedEffect
        if (focusTracker.outsideSource != null || railOwnsDeliberateFocus) {
            state.finish(request)
            return@LaunchedEffect
        }
        val location = locateTvHomeTarget(shelves, spotlight, request.target)
        if (location == null) {
            state.finish(request)
            return@LaunchedEffect
        }
        val handle: TvHomeFocusHandle
        when (location) {
            TvHomeTargetLocation.Spotlight -> {
                listState.scrollToItem(0)
                if (state.pending !== request) return@LaunchedEffect
                handle = state.pendingHandle ?: return@LaunchedEffect
                columnBringIntoViewSpec.bringIntoViewSafely(handle.bringIntoView)
            }
            is TvHomeTargetLocation.Card -> {
                val itemIndex = preludeCount + location.shelfIndex
                if (!request.keepVerticalPosition) {
                    landOnShelf(itemIndex, location.shelfIndex)
                }
                val rowState = state.rows[location.shelf.key] ?: return@LaunchedEffect
                if (!rowState.isItemFullyVisible(location.cardIndex)) {
                    rowState.scrollToItem(location.cardIndex)
                }
                handle = state.pendingHandle ?: return@LaunchedEffect
            }
        }
        if (state.pending !== request) return@LaunchedEffect
        if (
            focusTracker.outsideSource != null ||
            railOwnsDeliberateFocus ||
            locateTvHomeTarget(shelves, spotlight, request.target) == null
        ) {
            state.finish(request)
            return@LaunchedEffect
        }
        handle.requester.requestFocus()
        state.finish(request)
    }

    return remember(state, shelves, spotlight, isRtl, focusTracker, navigationFocusState) {
        TvHomeFocus(
            state = state,
            refreshModifier = Modifier.tvHomeRefreshTarget(state.refresh, focusTracker) {
                val target = defaultTvHomeFocusTarget(shelves, spotlight)
                    ?: return@tvHomeRefreshTarget false
                focusTracker.clearOutsideFocus()
                state.pending = TvHomeFocusRequest(target)
                true
            },
            onGained = {
                state.gained(it)
                focusTracker.clearOutsideFocus()
                navigationFocusState?.clearPendingContentRestore()
            },
            onDirection = { state.move(shelves, spotlight, it, isRtl) }
        )
    }
}

private fun LazyListState.isItemFullyVisible(index: Int): Boolean {
    val info = layoutInfo
    val item = info.visibleItemsInfo.firstOrNull { it.index == index } ?: return false
    return item.offset >= info.viewportStartOffset &&
        item.offset + item.size <= info.viewportEndOffset
}
