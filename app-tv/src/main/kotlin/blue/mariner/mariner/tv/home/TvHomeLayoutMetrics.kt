package blue.mariner.mariner.tv.home

import androidx.compose.ui.unit.Dp
import blue.mariner.mariner.core.design.MarinerTvSpacing
import blue.mariner.mariner.core.design.MarinerTvSpacingTier
import blue.mariner.mariner.core.design.MarinerTvTypeTier
import blue.mariner.mariner.core.design.MarinerTvTypography

/** Measured responsive 10-foot composition for the TV Home stage and shelves. */
internal data class TvHomeLayoutMetrics(
    val isCompact: Boolean,
    val spacing: MarinerTvSpacingTier,
    val typography: MarinerTvTypeTier,
    val heroTitleMaxLines: Int
) {
    companion object {
        private const val HERO_TITLE_MAX_LINES = 2
        private const val LARGE_TEXT_HERO_TITLE_MAX_LINES = 1

        fun resolve(viewportHeight: Dp, fontScale: Float): TvHomeLayoutMetrics {
            val compactHeight =
                viewportHeight < MarinerTvSpacing.CompactHeightBreakpoint
            val largeText = fontScale >= MarinerTvSpacing.LARGE_TEXT_FONT_SCALE
            return when {
                largeText -> TvHomeLayoutMetrics(
                    isCompact = true,
                    spacing = MarinerTvSpacing.LargeText,
                    typography = MarinerTvTypography.LargeText,
                    heroTitleMaxLines = LARGE_TEXT_HERO_TITLE_MAX_LINES
                )
                compactHeight -> TvHomeLayoutMetrics(
                    isCompact = true,
                    spacing = MarinerTvSpacing.Compact,
                    typography = MarinerTvTypography.Compact,
                    heroTitleMaxLines = HERO_TITLE_MAX_LINES
                )
                else -> TvHomeLayoutMetrics(
                    isCompact = false,
                    spacing = MarinerTvSpacing.Standard,
                    typography = MarinerTvTypography.Standard,
                    heroTitleMaxLines = HERO_TITLE_MAX_LINES
                )
            }
        }
    }
}
