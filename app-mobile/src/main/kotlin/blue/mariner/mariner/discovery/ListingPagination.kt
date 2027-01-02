package blue.mariner.mariner.discovery

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow

internal val BrowseState.Loaded.canAutoAppend: Boolean
    get() = hasMore &&
        !isLoadingMore &&
        !isRefreshing &&
        loadMoreError == null &&
        refreshError == null

internal fun LazyListState.footerAnchor(): Int? {
    val info = layoutInfo
    return firstVisibleItemIndex.takeIf {
        info.visibleItemsInfo.lastOrNull()?.index == info.totalItemsCount - 1
    }
}

internal fun LazyGridState.footerAnchor(): Int? {
    val info = layoutInfo
    return firstVisibleItemIndex.takeIf {
        info.visibleItemsInfo.lastOrNull()?.index == info.totalItemsCount - 1
    }
}

/**
 * Observe the measured viewport, since lazy precomposition alone does not imply visibility.
 * Allow two pages to fill a stationary viewport, then leave the button available. Retain the
 * budget across Back so a short or duplicate-only feed cannot restart itself on every visit.
 */
@Composable
internal fun ListingPagination(
    enabled: Boolean,
    boundary: Long,
    onLoadMore: () -> Unit,
    footerAnchor: () -> Int?
) {
    val load by rememberUpdatedState(onLoadMore)
    val visibleAnchor by rememberUpdatedState(footerAnchor)
    var lastBoundary by rememberSaveable { mutableLongStateOf(-1L) }
    var anchor by rememberSaveable { mutableIntStateOf(-1) }
    var attempts by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(enabled, boundary) {
        if (!enabled || boundary == lastBoundary) return@LaunchedEffect
        snapshotFlow { visibleAnchor() }.collect { first ->
            if (first == null || boundary == lastBoundary) return@collect
            if (first != anchor) {
                anchor = first
                attempts = 0
            }
            if (attempts < 2) {
                attempts++
                lastBoundary = boundary
                load()
            }
        }
    }
}
