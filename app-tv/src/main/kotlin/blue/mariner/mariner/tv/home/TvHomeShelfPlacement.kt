package blue.mariner.mariner.tv.home

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.flow.filterNotNull

internal data class TvShelfHeadingMetrics(val topInContentPx: Int, val heightPx: Int)

private data class TvShelfRestMeasurement(
    val viewportStartOffset: Int,
    val itemOffsets: Map<Int, Int>,
    val headingMetrics: Map<String, TvShelfHeadingMetrics>,
    val extras: Map<String, Int>
)

/** Measured rest-viewport placement adjustment for each Home shelf heading. */
@Stable
internal class TvShelfPlacement {
    internal val extrasPx = mutableStateMapOf<String, Int>()
    private val headingMetrics = mutableStateMapOf<String, TvShelfHeadingMetrics>()

    fun topExtraPx(shelfKey: String): Int = extrasPx[shelfKey] ?: 0

    fun onHeadingMetrics(shelfKey: String, topInContentPx: Int, heightPx: Int) {
        val metric = TvShelfHeadingMetrics(topInContentPx, heightPx)
        if (heightPx > 0 && headingMetrics[shelfKey] != metric) {
            headingMetrics[shelfKey] = metric
        }
    }

    internal fun metricsSnapshot(): Map<String, TvShelfHeadingMetrics> = headingMetrics.toMap()
}

@Composable
internal fun rememberTvShelfPlacement(
    shelves: List<TvHomeShelf>,
    listState: LazyListState,
    preludeCount: Int,
    baseTopSpacing: (Int) -> Dp,
    refreshError: String?,
    metrics: TvHomeLayoutMetrics,
    lowerShelfSpacingPx: Int,
    viewportHeight: Dp
): TvShelfPlacement {
    val density = LocalDensity.current
    val placement = remember(shelves) { TvShelfPlacement() }
    val viewportHeightPx = with(density) { viewportHeight.toPx() }
    LaunchedEffect(
        shelves,
        refreshError,
        metrics,
        lowerShelfSpacingPx,
        preludeCount,
        viewportHeightPx,
        density
    ) {
        snapshotFlow {
            val layoutInfo = listState.layoutInfo
            val atRest = listState.firstVisibleItemIndex == 0 &&
                listState.firstVisibleItemScrollOffset == 0
            if (!atRest) return@snapshotFlow null
            TvShelfRestMeasurement(
                viewportStartOffset = layoutInfo.viewportStartOffset,
                itemOffsets = layoutInfo.visibleItemsInfo.associate { it.index to it.offset },
                headingMetrics = placement.metricsSnapshot(),
                extras = placement.extrasPx.toMap()
            )
        }.filterNotNull().collect { measurement ->
            val updates = mutableMapOf<String, Int>()
            shelves.forEachIndexed { index, shelf ->
                val metricsForShelf = measurement.headingMetrics[shelf.key]
                    ?: return@forEachIndexed
                val itemOffset = measurement.itemOffsets[preludeCount + index]
                val baseHeadingTopPx = if (itemOffset != null) {
                    val baseSpacingPx = with(density) { baseTopSpacing(index).toPx() }
                    itemOffset - measurement.viewportStartOffset +
                        baseSpacingPx + metricsForShelf.topInContentPx
                } else {
                    viewportHeightPx
                }
                val desired = tvHomeShelfHeadingTopAdjustmentPx(
                    headingTopPx = baseHeadingTopPx,
                    headingHeightPx = metricsForShelf.heightPx.toFloat(),
                    viewportHeightPx = viewportHeightPx
                )
                val current = measurement.extras[shelf.key] ?: 0
                if (desired != current) updates[shelf.key] = desired
            }
            updates.forEach { (key, value) ->
                if (value == 0) {
                    placement.extrasPx.remove(key)
                } else {
                    placement.extrasPx[key] = value
                }
            }
        }
    }
    return placement
}

/**
 * Scrolls a lower Home shelf so its measured heading lands at the top safe
 * edge while its whole item starts at or above the viewport, accounting for
 * any rest-viewport placement adjustment on that shelf.
 */
internal suspend fun landTvHomeShelf(
    listState: LazyListState,
    itemIndex: Int,
    shelfIndex: Int,
    shelfExtraPx: Int,
    lowerShelfSpacingPx: Int,
    contentPaddingTopPx: Float
) {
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
    val topPadding = lowerShelfSpacingPx.toFloat() + shelfExtraPx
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
        val scrollOffset = tvHomeShelfLandingScrollOffset(
            contentPaddingTop = contentPaddingTopPx,
            topPadding = topPadding,
            containerSize = containerSize
        )
        listState.scrollToItem(itemIndex, scrollOffset)
    }
}
