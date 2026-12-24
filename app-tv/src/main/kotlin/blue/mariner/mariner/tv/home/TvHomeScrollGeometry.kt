package blue.mariner.mariner.tv.home

import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.relocation.BringIntoViewRequester
import blue.mariner.mariner.core.design.MarinerSpacing
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Whether a shelf item, after its top spacing, sits inside the 5% overscan
 * safe crop. Combined with the item starting at or above the viewport it shows
 * a lower shelf is already landed, so rail returns keep their vertical
 * position while shelves with visible previous content still land cleanly.
 */
internal fun tvHomeShelfContentInsideSafe(
    itemOffset: Float,
    itemSize: Float,
    viewportStartOffset: Float,
    topPadding: Float,
    containerSize: Float,
    safeInsetFraction: Float = MarinerSpacing.TV_OVERSCAN_INSET_FRACTION
): Boolean {
    if (
        containerSize <= 0f ||
        itemSize <= 0f ||
        !itemOffset.isFinite() ||
        !itemSize.isFinite() ||
        !viewportStartOffset.isFinite() ||
        !topPadding.isFinite() ||
        !containerSize.isFinite()
    ) {
        return false
    }
    val safeInset = containerSize * safeInsetFraction
    val contentTop = itemOffset - viewportStartOffset + topPadding
    val contentBottom = itemOffset - viewportStartOffset + itemSize
    return contentTop >= safeInset - 0.5f && contentBottom <= containerSize - safeInset + 0.5f
}

/**
 * Extra top spacing needed to keep a shelf heading from peeking as a clipped
 * sliver at the bottom of the rest viewport. A heading already fully inside
 * the 5% safe frame or already below the fold stays unchanged; a heading that
 * intersects the viewport without fitting inside the safe bottom is pushed
 * completely below the fold, keeping its accessible content in the lazy feed
 * while avoiding partial text at rest.
 */
internal fun tvHomeShelfHeadingTopAdjustmentPx(
    headingTopPx: Float,
    headingHeightPx: Float,
    viewportHeightPx: Float,
    safeInsetFraction: Float = MarinerSpacing.TV_OVERSCAN_INSET_FRACTION
): Int {
    if (
        !headingTopPx.isFinite() ||
        !headingHeightPx.isFinite() ||
        !viewportHeightPx.isFinite() ||
        !safeInsetFraction.isFinite() ||
        viewportHeightPx <= 0f ||
        headingHeightPx <= 0f ||
        safeInsetFraction <= 0f
    ) {
        return 0
    }
    val safeInset = viewportHeightPx * safeInsetFraction
    val safeStart = safeInset
    val safeEnd = viewportHeightPx - safeInset
    val headingBottom = headingTopPx + headingHeightPx
    return when {
        headingTopPx >= viewportHeightPx -> 0
        headingBottom <= 0f -> 0
        headingTopPx >= safeStart - 0.5f && headingBottom <= safeEnd + 0.5f -> 0
        headingTopPx < safeStart -> 0
        else -> ceil(
            viewportHeightPx + TV_HOME_BELOW_FOLD_CLEARANCE_PX - headingTopPx
        ).toInt().coerceAtLeast(1)
    }
}

/** Pixel clearance below the fold for a heading pushed off the rest viewport. */
internal const val TV_HOME_BELOW_FOLD_CLEARANCE_PX = 4f

/**
 * Effective inter-shelf top spacing for lower shelves, measured in pixels from
 * the viewport. A lower-shelf landing puts the heading at the top safe edge
 * and clears the previous shelf only when this spacing covers the top safe
 * inset, so standard and taller television viewports widen the token spacing
 * to the measured inset while compact and large-text tiers keep their rhythm.
 * Layout padding and scroll landing use this same rounded measurement.
 */
internal fun tvHomeLowerShelfSpacingPx(
    preferredSpacingPx: Float,
    containerSizePx: Float,
    safeInsetFraction: Float = MarinerSpacing.TV_OVERSCAN_INSET_FRACTION
): Int {
    val preferred = preferredSpacingPx
        .takeIf { it.isFinite() && it > 0f }
        ?.roundToInt()
        ?: 0
    if (
        containerSizePx <= 0f ||
        !containerSizePx.isFinite() ||
        !safeInsetFraction.isFinite() ||
        safeInsetFraction <= 0f
    ) {
        return preferred
    }
    val safeInset = ceil(containerSizePx * safeInsetFraction).toInt()
    return maxOf(preferred, safeInset)
}

/**
 * Scroll offset passed to `LazyListState.scrollToItem` so a lower shelf heading
 * lands at the top safe edge while its whole item starts at or above the
 * viewport, keeping hero controls and the previous shelf completely offscreen
 * instead of leaving a clipped top sliver. Rounding floors the offset so the
 * heading can never move above the safe start. If the caller supplies spacing
 * smaller than the safe inset, keeping the heading safe wins over clearing the
 * previous shelf.
 */
internal fun tvHomeShelfLandingScrollOffset(
    contentPaddingTop: Float,
    topPadding: Float,
    containerSize: Float,
    safeInsetFraction: Float = MarinerSpacing.TV_OVERSCAN_INSET_FRACTION
): Int {
    if (
        containerSize <= 0f ||
        !contentPaddingTop.isFinite() ||
        !topPadding.isFinite() ||
        !containerSize.isFinite() ||
        !safeInsetFraction.isFinite() ||
        safeInsetFraction <= 0f
    ) {
        return 0
    }
    val safeStart = containerSize * safeInsetFraction
    val maxSafeOffset = floor(contentPaddingTop + topPadding - safeStart).toInt()
    return maxSafeOffset.coerceAtLeast(0)
}

/**
 * Trailing content padding in pixels needed to land the final lower shelf
 * heading at the top safe edge. The measured shelf content height already
 * includes its heading and card row, so taller content naturally needs less
 * trailing space and never leaves more blank viewport than the shelf itself
 * leaves below the landing. Existing safe padding remains the floor, and a
 * missing or invalid measurement keeps that existing padding untouched. Floor
 * rounding keeps the heading at or below the top safe edge.
 */
internal fun tvHomeShelfLandingBottomInsetPx(
    containerSizePx: Float,
    shelfContentHeightPx: Int,
    existingBottomInsetPx: Float,
    safeInsetFraction: Float = MarinerSpacing.TV_OVERSCAN_INSET_FRACTION
): Int {
    val existing = existingBottomInsetPx
        .takeIf { it.isFinite() && it > 0f }
        ?.roundToInt()
        ?: 0
    if (
        containerSizePx <= 0f ||
        !containerSizePx.isFinite() ||
        shelfContentHeightPx <= 0 ||
        !safeInsetFraction.isFinite() ||
        safeInsetFraction <= 0f
    ) {
        return existing
    }
    val landingOffsetPx = containerSizePx * safeInsetFraction
    val neededPx = floor(
        containerSizePx - landingOffsetPx - shelfContentHeightPx
    ).toInt().coerceAtLeast(0)
    return maxOf(existing, neededPx)
}

/**
 * Scroll delta that moves a target inside the 5% overscan safe crop of its
 * lazy viewport. Bottom overflow always moves up so lower shelves and the final
 * shelf land inside the safe edge. Top overflow moves targets above the
 * viewport, and partial start overflow moves too only when [enforceStartSafeEdge]
 * is set for explicit vertical D-pad moves, so same-row horizontal focus keeps
 * its vertical scroll position. Targets larger than the safe crop stay put.
 */
internal fun tvHomeSafeScrollDistance(
    offset: Float,
    size: Float,
    containerSize: Float,
    safeInsetFraction: Float = MarinerSpacing.TV_OVERSCAN_INSET_FRACTION,
    enforceStartSafeEdge: Boolean = false
): Float {
    if (
        containerSize <= 0f ||
        size <= 0f ||
        !offset.isFinite() ||
        !size.isFinite() ||
        !containerSize.isFinite()
    ) {
        return 0f
    }
    val safeInset = containerSize * safeInsetFraction
    val safeStart = safeInset
    val safeEnd = containerSize - safeInset
    val startOverflow = safeStart - offset
    val endOverflow = offset + size - safeEnd
    return when {
        startOverflow > 0f && endOverflow > 0f -> 0f
        endOverflow > 0f -> endOverflow
        startOverflow > 0f && (enforceStartSafeEdge || offset < 0f) -> -startOverflow
        else -> 0f
    }
}

/**
 * Brings explicit vertical D-pad targets inside the 5% overscan safe frame
 * instead of the TV 30% pivot or the raw viewport edge, while leaving
 * already-safe hero, Refresh and first-shelf geometry untouched.
 */
internal class HomeColumnBringIntoViewSpec : BringIntoViewSpec {
    private var enforceStartSafeEdge = false

    suspend fun bringIntoViewSafely(requester: BringIntoViewRequester) {
        enforceStartSafeEdge = true
        try {
            requester.bringIntoView()
        } finally {
            enforceStartSafeEdge = false
        }
    }

    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        tvHomeSafeScrollDistance(
            offset = offset,
            size = size,
            containerSize = containerSize,
            enforceStartSafeEdge = enforceStartSafeEdge
        )
}

/**
 * Keeps same-row horizontal focus moves inside the safe end edge without
 * pulling a visible card backward at the start edge or changing vertical
 * scroll position.
 */
internal object HomeRowBringIntoViewSpec : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        tvHomeSafeScrollDistance(
            offset = offset,
            size = size,
            containerSize = containerSize,
            enforceStartSafeEdge = false
        )
}
