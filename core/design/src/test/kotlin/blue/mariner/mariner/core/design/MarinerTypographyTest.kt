package blue.mariner.mariner.core.design

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarinerTypographyTest {
    @Test
    fun `semantic typography tokens use the Mariner scale`() {
        assertEquals(40.sp, MarinerTypography.displayLarge.fontSize)
        assertEquals(32.sp, MarinerTypography.headlineLarge.fontSize)
        assertEquals(24.sp, MarinerTypography.headlineMedium.fontSize)
        assertEquals(16.sp, MarinerTypography.bodyLarge.fontSize)
        assertEquals(14.sp, MarinerTypography.bodyMedium.fontSize)
    }

    @Test
    fun `spacing and radius tokens cover accessible touch targets`() {
        assertTrue(MarinerSpacing.minTouchTarget >= 48.dp)
        assertTrue(MarinerSpacing.lg > MarinerSpacing.sm)
        assertTrue(MarinerSpacing.navigationRailWidth >= MarinerSpacing.minTouchTarget)
        assertTrue(MarinerSpacing.tvNavigationRailWidth >= MarinerSpacing.minTouchTarget)
        assertTrue(
            MarinerSpacing.tvNavigationRailExpandedWidth > MarinerSpacing.tvNavigationRailWidth
        )
        assertEquals(0.05f, MarinerSpacing.TV_OVERSCAN_INSET_FRACTION)
        assertTrue(MarinerRadius.large > MarinerRadius.small)
    }

    @Test
    fun `tv ten foot typography and spacing tiers stay semantic and accessible`() {
        assertTrue(
            MarinerTvTypography.Standard.heroTitle.fontSize >
                MarinerTvTypography.Compact.heroTitle.fontSize
        )
        assertTrue(MarinerTvTypography.Standard.shelfTitle.fontSize >= 24.sp)
        assertTrue(MarinerTvTypography.Compact.heroTitle.fontSize >= 32.sp)
        assertTrue(MarinerTvTypography.Standard.actionLabel.fontSize >= 18.sp)
        assertTrue(MarinerTvTypography.Compact.actionLabel.fontSize >= 16.sp)
        assertTrue(
            MarinerTvTypography.Standard.rowTitle.fontSize >
                MarinerTvTypography.Compact.rowTitle.fontSize
        )
        assertTrue(MarinerTvTypography.Compact.rowTitle.fontSize >= 20.sp)
        assertTrue(MarinerTvTypography.LargeText.rowTitle.fontSize >= 14.sp)
        assertTrue(MarinerTvTypography.Compact.rowBody.fontSize >= 16.sp)
        assertTrue(MarinerTvTypography.LargeText.rowBody.fontSize >= 13.sp)
        assertTrue(MarinerTvTypography.Compact.sectionTitle.fontSize >= 22.sp)
        assertTrue(MarinerTvTypography.LargeText.sectionTitle.fontSize >= 15.sp)
        assertTrue(
            MarinerTvSpacing.Standard.heroActionMinHeight >= MarinerSpacing.minTouchTarget
        )
        assertTrue(
            MarinerTvSpacing.Compact.heroActionMinHeight >= MarinerSpacing.minTouchTarget
        )
        assertTrue(
            MarinerTvSpacing.Standard.shelfCardWidth >
                MarinerTvSpacing.Compact.shelfCardWidth
        )
        assertTrue(
            MarinerTvSpacing.Standard.heroContentMaxWidth >
                MarinerTvSpacing.Compact.heroContentMaxWidth
        )
        assertTrue(MarinerTvSpacing.CompactHeightBreakpoint >= MarinerSpacing.minTouchTarget)
        assertEquals(1.5f, MarinerTvSpacing.LARGE_TEXT_FONT_SCALE)
        assertTrue(MarinerTvTypography.LargeText.heroTitle.fontSize >= 28.sp)
        assertTrue(MarinerTvTypography.LargeText.actionLabel.fontSize >= 13.sp)
        assertTrue(MarinerTvTypography.LargeText.chromeLabel.fontSize >= 12.sp)
        assertTrue(
            MarinerTvSpacing.LargeText.heroActionMinHeight >= MarinerSpacing.minTouchTarget
        )
        assertTrue(MarinerTvSpacing.Compact.shelfCardWidth >= 176.dp)
        assertTrue(MarinerTvSpacing.LargeText.shelfCardWidth >= 176.dp)
        assertTrue(
            MarinerTvSpacing.LargeText.shelfSpacing > MarinerTvSpacing.Standard.shelfSpacing
        )
        assertTrue(
            MarinerTvSpacing.Compact.heroShelfSpacing <
                MarinerTvSpacing.Compact.shelfSpacing
        )
        assertTrue(
            MarinerTvSpacing.Standard.detailContentMaxWidth >
                MarinerTvSpacing.Compact.detailContentMaxWidth
        )
        assertTrue(MarinerTvSpacing.Compact.detailFeatherHeight >= 24.dp)
        assertTrue(MarinerTvSpacing.Standard.detailFeatherHeight >= 40.dp)
    }
}
