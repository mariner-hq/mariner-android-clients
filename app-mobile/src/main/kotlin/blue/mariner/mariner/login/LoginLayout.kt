package blue.mariner.mariner.login

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import blue.mariner.mariner.core.design.MarinerSpacing

/**
 * Measured responsive metrics for the mobile and tablet sign-in surface.
 * Wide landscape viewports with room for both a brand column and a usable
 * form column split into two panes; portraits, narrow splits, large text and
 * an open keyboard stay in one bounded column.
 */
internal data class LoginLayout(
    val isHorizontal: Boolean,
    val isLargeText: Boolean,
    val horizontalMargin: Dp,
    val sectionSpacing: Dp,
    val brandColumnWidth: Dp,
    val contentColumnWidth: Dp,
    val markSize: Dp,
    val serverSummaryStacked: Boolean
) {
    companion object {
        const val LARGE_TEXT_SCALE_THRESHOLD = 1.3f
        const val BRAND_HEIGHT_FACTOR = 1.78f
        private const val COMPACT_SUMMARY_WIDTH_FRACTION = 0.85f

        fun resolve(
            width: Dp,
            height: Dp,
            fontScale: Float,
            densityRole: String = "comfortable",
            imeVisible: Boolean = false
        ): LoginLayout {
            val rhythm = when (densityRole) {
                "compact" -> Rhythm(
                    margin = MarinerSpacing.lg,
                    section = MarinerSpacing.xl
                )
                "spacious" -> Rhythm(
                    margin = MarinerSpacing.xxl,
                    section = MarinerSpacing.xxl
                )
                else -> Rhythm(
                    margin = MarinerSpacing.xl,
                    section = MarinerSpacing.xxl
                )
            }
            val safeWidth = if (width > 0.dp) width else MarinerSpacing.authFormMaxWidth
            val safeHeight = if (height > 0.dp) height else MarinerSpacing.authFormMaxWidth
            val available = (safeWidth - rhythm.margin * 2).coerceAtLeast(0.dp)
            val largeText = fontScale >= LARGE_TEXT_SCALE_THRESHOLD
            val brandWidth = resolveBrandWidth(available)
            val splitContentWidth = resolveSplitContentWidth(
                available = available,
                sectionSpacing = rhythm.section,
                brandWidth = brandWidth
            )
            val horizontal = !imeVisible &&
                !largeText &&
                safeWidth > safeHeight &&
                safeWidth >= MarinerSpacing.authHorizontalMinWidth &&
                splitContentWidth >= MarinerSpacing.authContentMinWidth
            val contentWidth = if (horizontal) {
                splitContentWidth
            } else {
                minOf(MarinerSpacing.authFormMaxWidth, available)
            }
            val compactWidth = contentWidth <
                MarinerSpacing.authFormMaxWidth * COMPACT_SUMMARY_WIDTH_FRACTION
            val stackSummary = largeText || (!imeVisible && compactWidth)
            return LoginLayout(
                isHorizontal = horizontal,
                isLargeText = largeText,
                horizontalMargin = rhythm.margin,
                sectionSpacing = rhythm.section,
                brandColumnWidth = if (horizontal) brandWidth else available,
                contentColumnWidth = contentWidth,
                markSize = resolveMarkSize(
                    horizontal = horizontal,
                    width = safeWidth,
                    height = safeHeight
                ),
                serverSummaryStacked = stackSummary
            )
        }

        private fun resolveBrandWidth(available: Dp): Dp {
            val preferred = available * 0.32f
            val minimum = minOf(MarinerSpacing.authBrandMinWidth, available * 0.35f)
            return minOf(
                MarinerSpacing.authBrandMaxWidth,
                maxOf(minimum, preferred)
            )
        }

        private fun resolveSplitContentWidth(
            available: Dp,
            sectionSpacing: Dp,
            brandWidth: Dp
        ): Dp {
            val remaining = (available - sectionSpacing - brandWidth).coerceAtLeast(0.dp)
            return minOf(MarinerSpacing.authFormMaxWidth, remaining)
        }

        private fun resolveMarkSize(horizontal: Boolean, width: Dp, height: Dp): Dp {
            val preferred = MarinerSpacing.authMarkMaxSize
            return if (horizontal) {
                val limit = minOf(width * 0.12f, height * 0.20f)
                minOf(preferred, maxOf(MarinerSpacing.minTouchTarget, limit))
            } else {
                val limit = minOf(width * 0.225f, height * 0.16f)
                minOf(preferred, maxOf(MarinerSpacing.authMarkMinSize, limit))
            }
        }
    }
}

private data class Rhythm(val margin: Dp, val section: Dp)
