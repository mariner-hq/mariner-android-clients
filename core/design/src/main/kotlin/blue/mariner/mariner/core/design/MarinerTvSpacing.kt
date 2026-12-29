package blue.mariner.mariner.core.design

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** One responsive 10-foot TV spacing and layout tier. */
data class MarinerTvSpacingTier(
    val feedVerticalPadding: Dp,
    val heroHorizontalPadding: Dp,
    val heroTopPadding: Dp,
    val heroBottomPadding: Dp,
    val heroMinHeight: Dp,
    val heroContentMaxWidth: Dp,
    val heroChromeGap: Dp,
    val heroTextGap: Dp,
    val heroSectionGap: Dp,
    val heroActionMinHeight: Dp,
    val heroActionHorizontalPadding: Dp,
    val heroActionVerticalPadding: Dp,
    val heroActionGap: Dp,
    val heroProgressHeight: Dp,
    val heroProgressGap: Dp,
    val shelfHorizontalPadding: Dp,
    val heroShelfSpacing: Dp,
    val shelfSpacing: Dp,
    val shelfHeaderGap: Dp,
    val shelfEyebrowGap: Dp,
    val shelfCardGap: Dp,
    val shelfRowVerticalPadding: Dp,
    val shelfCardWidth: Dp,
    val detailContentMaxWidth: Dp,
    val detailFeatherHeight: Dp
)

/**
 * Responsive TV layout tokens for 10-foot surfaces. The compact tier keeps the
 * hero and first shelf within short viewports, while standard spacing widens
 * cards and the hero stage for full-size rooms. The large-text tier tightens
 * vertical rhythm and card width so 150% system text still leaves the hero
 * chrome and first shelf legible inside the 5% overscan safe frame.
 */
object MarinerTvSpacing {
    val CompactHeightBreakpoint: Dp = 600.dp
    const val LARGE_TEXT_FONT_SCALE: Float = 1.5f

    val Compact = MarinerTvSpacingTier(
        feedVerticalPadding = 4.dp,
        heroHorizontalPadding = 24.dp,
        heroTopPadding = 25.dp,
        heroBottomPadding = 8.dp,
        heroMinHeight = 196.dp,
        heroContentMaxWidth = 620.dp,
        heroChromeGap = 4.dp,
        heroTextGap = 2.dp,
        heroSectionGap = 4.dp,
        heroActionMinHeight = 48.dp,
        heroActionHorizontalPadding = 20.dp,
        heroActionVerticalPadding = 6.dp,
        heroActionGap = 12.dp,
        heroProgressHeight = 4.dp,
        heroProgressGap = 4.dp,
        shelfHorizontalPadding = 24.dp,
        heroShelfSpacing = 8.dp,
        shelfSpacing = 20.dp,
        shelfHeaderGap = 4.dp,
        shelfEyebrowGap = 2.dp,
        shelfCardGap = 12.dp,
        shelfRowVerticalPadding = 2.dp,
        shelfCardWidth = 184.dp,
        detailContentMaxWidth = 760.dp,
        detailFeatherHeight = 40.dp
    )

    val LargeText = MarinerTvSpacingTier(
        feedVerticalPadding = 4.dp,
        heroHorizontalPadding = 24.dp,
        heroTopPadding = 25.dp,
        heroBottomPadding = 3.dp,
        heroMinHeight = 196.dp,
        heroContentMaxWidth = 620.dp,
        heroChromeGap = 2.dp,
        heroTextGap = 1.dp,
        heroSectionGap = 2.dp,
        heroActionMinHeight = 48.dp,
        heroActionHorizontalPadding = 20.dp,
        heroActionVerticalPadding = 6.dp,
        heroActionGap = 12.dp,
        heroProgressHeight = 4.dp,
        heroProgressGap = 1.dp,
        shelfHorizontalPadding = 24.dp,
        heroShelfSpacing = 3.dp,
        shelfSpacing = 24.dp,
        shelfHeaderGap = 1.dp,
        shelfEyebrowGap = 2.dp,
        shelfCardGap = 12.dp,
        shelfRowVerticalPadding = 0.dp,
        shelfCardWidth = 184.dp,
        detailContentMaxWidth = 760.dp,
        detailFeatherHeight = 24.dp
    )

    val Standard = MarinerTvSpacingTier(
        feedVerticalPadding = 12.dp,
        heroHorizontalPadding = 36.dp,
        heroTopPadding = 40.dp,
        heroBottomPadding = 24.dp,
        heroMinHeight = 300.dp,
        heroContentMaxWidth = 680.dp,
        heroChromeGap = 12.dp,
        heroTextGap = 8.dp,
        heroSectionGap = 16.dp,
        heroActionMinHeight = 56.dp,
        heroActionHorizontalPadding = 28.dp,
        heroActionVerticalPadding = 12.dp,
        heroActionGap = 16.dp,
        heroProgressHeight = 6.dp,
        heroProgressGap = 6.dp,
        shelfHorizontalPadding = 36.dp,
        heroShelfSpacing = 16.dp,
        shelfSpacing = 20.dp,
        shelfHeaderGap = 12.dp,
        shelfEyebrowGap = 4.dp,
        shelfCardGap = 16.dp,
        shelfRowVerticalPadding = 4.dp,
        shelfCardWidth = 272.dp,
        detailContentMaxWidth = 1180.dp,
        detailFeatherHeight = 56.dp
    )
}
