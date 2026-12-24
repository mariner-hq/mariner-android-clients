package blue.mariner.mariner.downloads

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import blue.mariner.mariner.core.design.MarinerSpacing

/** Measured layout for the adaptive Downloads offline library. */
internal object DownloadsLayoutMetrics {
    private const val MAX_COLUMNS = 3
    private const val ACCESSIBILITY_TEXT_SCALE = 1.5f
    private const val MAX_CARD_TEXT_SCALE = 1.25f

    private val minCardWidth: Dp = MarinerSpacing.minTouchTarget * 7f
    private val compactHeightThreshold: Dp = MarinerSpacing.minTouchTarget * 8f

    fun horizontalPadding(viewportWidth: Dp): Dp =
        if (viewportWidth >= MarinerSpacing.navigationRailMinWidth) {
            MarinerSpacing.xxl
        } else {
            MarinerSpacing.lg
        }

    fun gridGap(viewportWidth: Dp): Dp =
        if (viewportWidth >= MarinerSpacing.navigationRailMinWidth) {
            MarinerSpacing.xxl
        } else {
            MarinerSpacing.md
        }

    fun usesAccessibleLayout(fontScale: Float): Boolean = fontScale >= ACCESSIBILITY_TEXT_SCALE

    fun columns(viewportWidth: Dp, horizontalPadding: Dp, gap: Dp, fontScale: Float): Int {
        if (usesAccessibleLayout(fontScale)) return 1
        val available = (viewportWidth - horizontalPadding * 2).coerceAtLeast(0.dp)
        val scaledMinWidth = minCardWidth * fontScale.coerceIn(1f, MAX_CARD_TEXT_SCALE)
        val columns = ((available + gap) / (scaledMinWidth + gap)).toInt()
        return columns.coerceIn(1, MAX_COLUMNS)
    }

    fun isCompactHeight(viewportHeight: Dp, fontScale: Float): Boolean =
        !usesAccessibleLayout(fontScale) && viewportHeight < compactHeightThreshold

    fun tileWidth(compactHeight: Boolean, accessible: Boolean): Dp = when {
        accessible -> MarinerSpacing.minTouchTarget
        compactHeight -> MarinerSpacing.minTouchTarget
        else -> MarinerSpacing.minTouchTarget + MarinerSpacing.sm
    }

    fun tileHeight(tileWidth: Dp): Dp = tileWidth * 1.5f
}
