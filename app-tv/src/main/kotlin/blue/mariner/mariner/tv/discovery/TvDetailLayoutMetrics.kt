package blue.mariner.mariner.tv.discovery

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTvSpacing
import blue.mariner.mariner.core.design.MarinerTvSpacingTier
import blue.mariner.mariner.core.design.MarinerTvTypeTier
import blue.mariner.mariner.core.design.MarinerTvTypography
import java.util.Locale

/** Measured responsive 10-foot composition for TV item, show and season detail. */
internal data class TvDetailLayoutMetrics(
    val isCompact: Boolean,
    val isLargeText: Boolean,
    val spacing: MarinerTvSpacingTier,
    val typography: MarinerTvTypeTier
) {
    val sectionGap: Dp
        get() = spacing.heroSectionGap
    val rowGap: Dp
        get() = spacing.shelfCardGap
    val topChromeGap: Dp
        get() = spacing.heroTextGap
    val backHeight: Dp
        get() = spacing.heroActionMinHeight
    val posterWidth: Dp
        get() = spacing.shelfCardWidth * POSTER_WIDTH_FRACTION
    val posterHeight: Dp
        get() = posterWidth * POSTER_ASPECT
    val posterGap: Dp
        get() = when {
            isLargeText -> MarinerSpacing.sm
            isCompact -> MarinerSpacing.md
            else -> MarinerSpacing.xl
        }
    val actionTopGap: Dp
        get() = when {
            isLargeText -> MarinerSpacing.sm
            isCompact -> MarinerSpacing.md
            else -> MarinerSpacing.lg
        }
    val seasonPosterWidth: Dp
        get() = spacing.shelfCardWidth * SEASON_POSTER_WIDTH_FRACTION
    val seasonPosterHeight: Dp
        get() = seasonPosterWidth * POSTER_ASPECT
    val episodeArtworkWidth: Dp
        get() = if (isLargeText) spacing.shelfCardWidth * 0.75f else spacing.shelfCardWidth

    companion object {
        private const val POSTER_WIDTH_FRACTION = 0.5f
        private const val SEASON_POSTER_WIDTH_FRACTION = 0.40f
        private const val POSTER_ASPECT = 1.5f

        fun resolve(viewportHeight: Dp, fontScale: Float): TvDetailLayoutMetrics {
            val compactHeight = viewportHeight < MarinerTvSpacing.CompactHeightBreakpoint
            val largeText = fontScale >= MarinerTvSpacing.LARGE_TEXT_FONT_SCALE
            return when {
                largeText -> TvDetailLayoutMetrics(
                    isCompact = true,
                    isLargeText = true,
                    spacing = MarinerTvSpacing.LargeText,
                    typography = MarinerTvTypography.LargeText
                )
                compactHeight -> TvDetailLayoutMetrics(
                    isCompact = true,
                    isLargeText = false,
                    spacing = MarinerTvSpacing.Compact,
                    typography = MarinerTvTypography.Compact
                )
                else -> TvDetailLayoutMetrics(
                    isCompact = false,
                    isLargeText = false,
                    spacing = MarinerTvSpacing.Standard,
                    typography = MarinerTvTypography.Standard
                )
            }
        }
    }
}

/** Measured 5% overscan frame and bounded reading column for TV detail screens. */
internal data class TvDetailFrameMetrics(
    val layout: TvDetailLayoutMetrics,
    val viewportHeight: Dp,
    val horizontalSafe: Dp,
    val verticalSafe: Dp,
    val contentWidth: Dp,
    val contentOffset: Dp,
    val heroCopyWidth: Dp,
    val topChromeHeight: Dp,
    val bottomSafe: Dp
) {
    companion object {
        // Includes the optional poster. At 5% overscan the reading edge sits
        // at 68% of the stage, inside the protected part of the scrim.
        private const val HERO_COPY_WIDTH_FRACTION = 0.70f

        fun resolve(viewportWidth: Dp, viewportHeight: Dp, fontScale: Float): TvDetailFrameMetrics {
            val layout = TvDetailLayoutMetrics.resolve(viewportHeight, fontScale)
            val horizontalSafe = viewportWidth * MarinerSpacing.TV_OVERSCAN_INSET_FRACTION
            val verticalSafe = viewportHeight * MarinerSpacing.TV_OVERSCAN_INSET_FRACTION
            val available = (viewportWidth - horizontalSafe * 2f).coerceAtLeast(0.dp)
            val contentWidth = minOf(available, layout.spacing.detailContentMaxWidth)
            val contentOffset = ((viewportWidth - contentWidth) / 2f).coerceAtLeast(0.dp)
            val topChromeHeight =
                verticalSafe + layout.backHeight + layout.topChromeGap
            val bottomSafe = verticalSafe + layout.spacing.feedVerticalPadding
            return TvDetailFrameMetrics(
                layout = layout,
                viewportHeight = viewportHeight,
                horizontalSafe = horizontalSafe,
                verticalSafe = verticalSafe,
                contentWidth = contentWidth,
                contentOffset = contentOffset,
                heroCopyWidth = contentWidth * HERO_COPY_WIDTH_FRACTION,
                topChromeHeight = topChromeHeight,
                bottomSafe = bottomSafe
            )
        }
    }
}

internal fun resolveFrame(
    viewportWidth: Dp,
    viewportHeight: Dp,
    fontScale: Float
): TvDetailFrameMetrics = TvDetailFrameMetrics.resolve(viewportWidth, viewportHeight, fontScale)

internal fun tvDetailHeroMetadataLine(
    heroMetadata: List<String>,
    metadata: List<TvMetadataUi>,
    separator: String,
    fallbackLabels: Set<String> = emptySet(),
    excludeValues: List<String> = emptyList()
): String? {
    val excluded = excludeValues
        .map(String::trim)
        .filter(String::isNotEmpty)
        .map { it.lowercase(Locale.ROOT) }
        .toSet()
    val fallback = if (fallbackLabels.isEmpty()) {
        emptyList()
    } else {
        metadata
            .filter { it.label in fallbackLabels }
            .take(3)
            .map { it.value }
    }
    val values = heroMetadata.ifEmpty { fallback }
    val seen = HashSet<String>()
    return values
        .map(String::trim)
        .filter(String::isNotEmpty)
        .filter { it.lowercase(Locale.ROOT) !in excluded }
        .filter { seen.add(it.lowercase(Locale.ROOT)) }
        .joinToString(separator)
        .takeIf(String::isNotEmpty)
}
