package blue.mariner.mariner.tv.discovery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import blue.mariner.mariner.core.design.MarinerSpacing
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Rest-viewport placement for an item detail section heading grouped with its
 * first credit. The heading and first credit stay together: when the group
 * would intersect the viewport without fitting inside the 5% safe frame it is
 * pushed completely below the fold instead of showing a clipped heading.
 */
@Stable
internal class TvDetailSectionPlacement {
    internal val extrasPx = mutableStateMapOf<String, Int>()

    fun topExtraPx(sectionKey: String): Int = extrasPx[sectionKey] ?: 0

    fun onGroupMeasured(
        sectionKey: String,
        topInRootPx: Int,
        heightPx: Int,
        currentExtraPx: Int,
        viewportHeightPx: Float,
        atRest: Boolean
    ) {
        if (!atRest || heightPx <= 0) return
        val baseTopPx = topInRootPx - currentExtraPx
        val desired = tvDetailSectionGroupTopAdjustmentPx(
            groupTopPx = baseTopPx.toFloat(),
            groupHeightPx = heightPx.toFloat(),
            viewportHeightPx = viewportHeightPx
        )
        if (desired == currentExtraPx) return
        if (desired == 0) {
            extrasPx.remove(sectionKey)
        } else {
            extrasPx[sectionKey] = desired
        }
    }
}

internal fun tvDetailSectionGroupTopAdjustmentPx(
    groupTopPx: Float,
    groupHeightPx: Float,
    viewportHeightPx: Float,
    safeInsetFraction: Float = MarinerSpacing.TV_OVERSCAN_INSET_FRACTION
): Int {
    if (
        !groupTopPx.isFinite() ||
        !groupHeightPx.isFinite() ||
        !viewportHeightPx.isFinite() ||
        !safeInsetFraction.isFinite() ||
        viewportHeightPx <= 0f ||
        groupHeightPx <= 0f ||
        safeInsetFraction <= 0f
    ) {
        return 0
    }
    val safeInset = viewportHeightPx * safeInsetFraction
    val safeStart = safeInset
    val safeEnd = viewportHeightPx - safeInset
    val groupBottomPx = groupTopPx + groupHeightPx
    return when {
        groupTopPx >= viewportHeightPx -> 0
        groupBottomPx <= 0f -> 0
        groupTopPx >= safeStart - 0.5f && groupBottomPx <= safeEnd + 0.5f -> 0
        groupTopPx < safeStart -> 0
        else -> ceil(
            viewportHeightPx + TV_DETAIL_BELOW_FOLD_CLEARANCE_PX - groupTopPx
        ).toInt().coerceAtLeast(1)
    }
}

@Composable
internal fun TvDetailSectionGroup(
    sectionKey: String,
    header: String,
    firstCredit: TvCreditUi,
    frame: TvDetailFrameMetrics,
    placement: TvDetailSectionPlacement,
    listState: LazyListState,
    viewportHeightPx: Float,
    modifier: Modifier = Modifier
) {
    val extraPx = placement.topExtraPx(sectionKey)
    val density = LocalDensity.current
    val extraDp = with(density) { extraPx.toDp() }
    TvDetailContentSlot(
        contentWidth = frame.contentWidth,
        modifier = modifier
            .padding(top = frame.layout.sectionGap + extraDp)
            .onGloballyPositioned { coordinates ->
                placement.onGroupMeasured(
                    sectionKey = sectionKey,
                    topInRootPx = coordinates.positionInRoot().y.roundToInt(),
                    heightPx = coordinates.size.height,
                    currentExtraPx = placement.topExtraPx(sectionKey),
                    viewportHeightPx = viewportHeightPx,
                    atRest = listState.firstVisibleItemIndex == 0 &&
                        listState.firstVisibleItemScrollOffset == 0
                )
            }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(frame.layout.rowGap)) {
            TvDetailSectionHeader(title = header, metrics = frame.layout)
            TvDetailCreditRow(credit = firstCredit, metrics = frame.layout)
        }
    }
}

private const val TV_DETAIL_BELOW_FOLD_CLEARANCE_PX = 4f
