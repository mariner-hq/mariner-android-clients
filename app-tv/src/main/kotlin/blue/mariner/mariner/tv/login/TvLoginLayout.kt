package blue.mariner.mariner.tv.login

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import blue.mariner.mariner.core.design.MarinerSpacing

/**
 * Measured 10-foot split metrics for TV sign-in. A wide landscape viewport
 * places a concise brand column beside a bounded form column; narrow, tall,
 * or keyboard-open viewports fall back to one bounded column
 * without stretching the form.
 */
internal data class TvLoginLayout(
    val isSplit: Boolean,
    val isLargeText: Boolean,
    val imeVisible: Boolean,
    val horizontalMargin: Dp,
    val verticalMargin: Dp,
    val sectionSpacing: Dp,
    val brandColumnWidth: Dp,
    val formColumnWidth: Dp,
    val markSize: Dp
) {
    companion object {
        const val LARGE_TEXT_SCALE_THRESHOLD = 1.3f
        const val BRAND_HEIGHT_FACTOR = 1.85f
        private const val BRAND_MAX_WIDTH_FACTOR = 1f
        private const val BRAND_WIDTH_FRACTION = 0.38f
        private const val MARK_HEIGHT_FRACTION = 0.24f
        private val zero: Dp = 0.dp

        fun resolve(
            width: Dp,
            height: Dp,
            fontScale: Float,
            densityRole: String = "comfortable",
            imeVisible: Boolean = false
        ): TvLoginLayout {
            val horizontalMargin = when (densityRole) {
                "compact" -> MarinerSpacing.xxl + MarinerSpacing.sm
                "spacious" -> MarinerSpacing.minTouchTarget + MarinerSpacing.sm
                else -> MarinerSpacing.minTouchTarget
            }
            val verticalMargin = if (imeVisible) {
                MarinerSpacing.md
            } else {
                maxOf(MarinerSpacing.xxl, height * MarinerSpacing.TV_OVERSCAN_INSET_FRACTION)
            }
            val sectionSpacing = MarinerSpacing.xxl * 2
            val safeWidth = if (width.value > 0f) {
                width
            } else {
                MarinerSpacing.authFormMaxWidth * 2
            }
            val safeHeight = if (height.value > 0f) {
                height
            } else {
                MarinerSpacing.authFormMaxWidth
            }
            val availableWidth = (safeWidth - horizontalMargin * 2).coerceAtLeast(zero)
            val availableHeight = (safeHeight - verticalMargin * 2).coerceAtLeast(zero)
            val largeText = fontScale >= LARGE_TEXT_SCALE_THRESHOLD
            val minimumBrand = minOf(
                MarinerSpacing.authBrandMinWidth,
                availableWidth * 0.35f
            )
            val preferredBrand = minOf(
                MarinerSpacing.authFormMaxWidth * BRAND_MAX_WIDTH_FACTOR,
                availableWidth * BRAND_WIDTH_FRACTION
            )
            val brandWidth = maxOf(minimumBrand, preferredBrand)
            val splitFormWidth = minOf(
                MarinerSpacing.authFormMaxWidth,
                (availableWidth - sectionSpacing - brandWidth).coerceAtLeast(zero)
            )
            val isSplit = !imeVisible &&
                safeWidth > safeHeight &&
                availableWidth >= MarinerSpacing.authHorizontalMinWidth &&
                splitFormWidth >= MarinerSpacing.authContentMinWidth
            val formWidth = if (isSplit) {
                splitFormWidth
            } else {
                minOf(MarinerSpacing.authFormMaxWidth, availableWidth)
            }
            val textScale = fontScale.coerceAtLeast(1f)
            val preferredMark = safeHeight * MARK_HEIGHT_FRACTION / textScale
            val minimumMark = minOf(
                MarinerSpacing.minTouchTarget * 1.5f,
                availableHeight * 0.3f / textScale
            )
            val markSize = preferredMark.coerceIn(
                minimumMark,
                MarinerSpacing.minTouchTarget * 5
            )
            return TvLoginLayout(
                isSplit = isSplit,
                isLargeText = largeText,
                imeVisible = imeVisible,
                horizontalMargin = horizontalMargin,
                verticalMargin = verticalMargin,
                sectionSpacing = sectionSpacing,
                brandColumnWidth = if (isSplit) brandWidth else availableWidth,
                formColumnWidth = formWidth,
                markSize = markSize
            )
        }
    }
}
