package blue.mariner.mariner.tv.discovery

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first

/**
 * Waits for the lazy detail list to produce its first measured layout so a
 * restored scroll position can be inspected before deciding whether an
 * identity target is already visible or needs to be scrolled into place.
 */
internal suspend fun awaitTvDetailListLayout(listState: LazyListState) {
    val current = listState.layoutInfo
    if (current.visibleItemsInfo.any { it.size > 0 }) return
    snapshotFlow { listState.layoutInfo.visibleItemsInfo.any { it.size > 0 } }
        .first { it }
}
