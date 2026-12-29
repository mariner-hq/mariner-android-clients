package blue.mariner.mariner.tv

import blue.mariner.mariner.tv.home.TV_HOME_BELOW_FOLD_CLEARANCE_PX
import blue.mariner.mariner.tv.home.tvHomeLowerShelfSpacingPx
import blue.mariner.mariner.tv.home.tvHomeSafeScrollDistance
import blue.mariner.mariner.tv.home.tvHomeShelfContentInsideSafe
import blue.mariner.mariner.tv.home.tvHomeShelfHeadingTopAdjustmentPx
import blue.mariner.mariner.tv.home.tvHomeShelfLandingBottomInsetPx
import blue.mariner.mariner.tv.home.tvHomeShelfLandingScrollOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TvHomeScrollGeometryTest {
    @Test
    fun `already safe target returns zero scroll`() {
        assertEquals(0f, tvHomeSafeScrollDistance(offset = 100f, size = 200f, containerSize = 720f))
        assertEquals(0f, tvHomeSafeScrollDistance(offset = 36f, size = 648f, containerSize = 720f))
    }

    @Test
    fun `target past the bottom safe edge scrolls forward only to the edge`() {
        assertEquals(
            36f,
            tvHomeSafeScrollDistance(offset = 472f, size = 248f, containerSize = 720f)
        )
        assertEquals(0f, tvHomeSafeScrollDistance(offset = 436f, size = 248f, containerSize = 720f))
    }

    @Test
    fun `target above the viewport scrolls backward to the top safe edge`() {
        assertEquals(
            -56f,
            tvHomeSafeScrollDistance(offset = -20f, size = 200f, containerSize = 720f)
        )
    }

    @Test
    fun `partially visible target at the viewport start stays vertically stable unless strict`() {
        assertEquals(0f, tvHomeSafeScrollDistance(offset = 16f, size = 200f, containerSize = 720f))
        assertEquals(0f, tvHomeSafeScrollDistance(offset = 0f, size = 241f, containerSize = 296f))
        assertEquals(
            -20f,
            tvHomeSafeScrollDistance(
                offset = 16f,
                size = 200f,
                containerSize = 720f,
                enforceStartSafeEdge = true
            )
        )
    }

    @Test
    fun `shelf content is safe only when heading and row sit inside the safe crop`() {
        assertTrue(
            tvHomeShelfContentInsideSafe(
                itemOffset = -22f,
                itemSize = 348f,
                viewportStartOffset = -5f,
                topPadding = 53f,
                containerSize = 720f
            )
        )
        assertEquals(
            false,
            tvHomeShelfContentInsideSafe(
                itemOffset = 623f,
                itemSize = 348f,
                viewportStartOffset = -5f,
                topPadding = 53f,
                containerSize = 720f
            )
        )
        assertEquals(
            false,
            tvHomeShelfContentInsideSafe(
                itemOffset = -400f,
                itemSize = 348f,
                viewportStartOffset = -5f,
                topPadding = 53f,
                containerSize = 720f
            )
        )
        assertEquals(
            false,
            tvHomeShelfContentInsideSafe(
                itemOffset = Float.NaN,
                itemSize = 348f,
                viewportStartOffset = -5f,
                topPadding = 53f,
                containerSize = 720f
            )
        )
    }

    @Test
    fun `shelf heading adjustment preserves safe headings and pushes partial ones below fold`() {
        assertEquals(0, tvHomeShelfHeadingTopAdjustmentPx(637f, 37f, 720f))
        assertEquals(0, tvHomeShelfHeadingTopAdjustmentPx(720f, 37f, 720f))
        assertEquals(0, tvHomeShelfHeadingTopAdjustmentPx(760f, 37f, 720f))
        assertEquals(0, tvHomeShelfHeadingTopAdjustmentPx(-60f, 37f, 720f))
        val partial = tvHomeShelfHeadingTopAdjustmentPx(693f, 37f, 720f)
        assertTrue(partial > 0)
        assertTrue(
            "adjustment must place the heading completely below the fold: $partial",
            693f + partial >= 720f + TV_HOME_BELOW_FOLD_CLEARANCE_PX
        )
        val partialLongTitle = tvHomeShelfHeadingTopAdjustmentPx(701f, 37f, 720f)
        assertTrue(701f + partialLongTitle > 720f)
        assertEquals(0, tvHomeShelfHeadingTopAdjustmentPx(Float.NaN, 37f, 720f))
        assertEquals(0, tvHomeShelfHeadingTopAdjustmentPx(701f, 0f, 720f))
        assertEquals(0, tvHomeShelfHeadingTopAdjustmentPx(701f, 37f, 0f))
        assertEquals(0, tvHomeShelfHeadingTopAdjustmentPx(701f, 37f, 720f, safeInsetFraction = 0f))
    }

    @Test
    fun `lower shelf spacing covers the measured safe inset`() {
        assertEquals(
            36,
            tvHomeLowerShelfSpacingPx(preferredSpacingPx = 20f, containerSizePx = 720f)
        )
        assertEquals(
            37,
            tvHomeLowerShelfSpacingPx(preferredSpacingPx = 20f, containerSizePx = 721f)
        )
        assertEquals(
            64,
            tvHomeLowerShelfSpacingPx(preferredSpacingPx = 20f, containerSizePx = 1280f)
        )
        assertEquals(
            53,
            tvHomeLowerShelfSpacingPx(preferredSpacingPx = 53.25f, containerSizePx = 720f)
        )
        assertEquals(
            85,
            tvHomeLowerShelfSpacingPx(preferredSpacingPx = 85.2f, containerSizePx = 720f)
        )
        assertEquals(
            36,
            tvHomeLowerShelfSpacingPx(preferredSpacingPx = Float.NaN, containerSizePx = 720f)
        )
    }

    @Test
    fun `lower shelf landing clears the previous shelf and keeps its heading safe`() {
        val compact = tvHomeShelfLandingScrollOffset(
            contentPaddingTop = 5f,
            topPadding = 53f,
            containerSize = 720f
        )
        assertEquals(22, compact)
        assertTrue(
            tvHomeShelfContentInsideSafe(
                itemOffset = -compact.toFloat(),
                itemSize = 348f,
                viewportStartOffset = -5f,
                topPadding = 53f,
                containerSize = 720f
            )
        )
        assertTrue("compact landing must clear previous content", 5f - compact <= 0f)
        val largeText = tvHomeShelfLandingScrollOffset(
            contentPaddingTop = 5f,
            topPadding = 85f,
            containerSize = 720f
        )
        assertEquals(54, largeText)
        assertTrue(
            tvHomeShelfContentInsideSafe(
                itemOffset = -largeText.toFloat(),
                itemSize = 348f,
                viewportStartOffset = -5f,
                topPadding = 85f,
                containerSize = 720f
            )
        )
        val standard = tvHomeShelfLandingScrollOffset(
            contentPaddingTop = 16f,
            topPadding = 36f,
            containerSize = 720f
        )
        assertEquals(16, standard)
        assertTrue(
            tvHomeShelfContentInsideSafe(
                itemOffset = -standard.toFloat(),
                itemSize = 348f,
                viewportStartOffset = -16f,
                topPadding = 36f,
                containerSize = 720f
            )
        )
        assertTrue("standard landing must clear previous content", 16f - standard <= 0f)
        val fractionalRounding = tvHomeShelfLandingScrollOffset(
            contentPaddingTop = 5f,
            topPadding = 53f,
            containerSize = 721f
        )
        assertEquals(21, fractionalRounding)
        assertTrue(
            tvHomeShelfContentInsideSafe(
                itemOffset = -fractionalRounding.toFloat(),
                itemSize = 348f,
                viewportStartOffset = -5f,
                topPadding = 53f,
                containerSize = 721f
            )
        )
        val insufficientSpacing = tvHomeShelfLandingScrollOffset(
            contentPaddingTop = 16f,
            topPadding = 20f,
            containerSize = 720f
        )
        assertEquals(0, insufficientSpacing)
        assertTrue(
            tvHomeShelfContentInsideSafe(
                itemOffset = -insufficientSpacing.toFloat(),
                itemSize = 348f,
                viewportStartOffset = -16f,
                topPadding = 20f,
                containerSize = 720f
            )
        )
        assertEquals(
            0,
            tvHomeShelfLandingScrollOffset(
                contentPaddingTop = Float.NaN,
                topPadding = 20f,
                containerSize = 720f
            )
        )
        assertEquals(
            0,
            tvHomeShelfLandingScrollOffset(
                contentPaddingTop = 16f,
                topPadding = 20f,
                containerSize = 0f
            )
        )
    }

    @Test
    fun `landing trailing inset only fills the viewport below the measured final shelf`() {
        assertEquals(
            384,
            tvHomeShelfLandingBottomInsetPx(
                containerSizePx = 720f,
                shelfContentHeightPx = 300,
                existingBottomInsetPx = 52f
            )
        )
        assertEquals(
            384,
            tvHomeShelfLandingBottomInsetPx(
                containerSizePx = 721f,
                shelfContentHeightPx = 300,
                existingBottomInsetPx = 52f
            )
        )
        assertEquals(
            184,
            tvHomeShelfLandingBottomInsetPx(
                containerSizePx = 720f,
                shelfContentHeightPx = 500,
                existingBottomInsetPx = 52f
            )
        )
        assertEquals(
            52,
            tvHomeShelfLandingBottomInsetPx(
                containerSizePx = 720f,
                shelfContentHeightPx = 700,
                existingBottomInsetPx = 52f
            )
        )
        assertEquals(
            52,
            tvHomeShelfLandingBottomInsetPx(
                containerSizePx = 720f,
                shelfContentHeightPx = 0,
                existingBottomInsetPx = 52f
            )
        )
        assertEquals(
            52,
            tvHomeShelfLandingBottomInsetPx(
                containerSizePx = Float.NaN,
                shelfContentHeightPx = 300,
                existingBottomInsetPx = 52f
            )
        )
    }

    @Test
    fun `target larger than the safe crop stays put and invalid input is ignored`() {
        assertEquals(0f, tvHomeSafeScrollDistance(offset = 0f, size = 700f, containerSize = 720f))
        assertEquals(
            0f,
            tvHomeSafeScrollDistance(offset = Float.NaN, size = 100f, containerSize = 720f)
        )
        assertEquals(0f, tvHomeSafeScrollDistance(offset = 10f, size = 100f, containerSize = 0f))
        assertTrue(tvHomeSafeScrollDistance(offset = 500f, size = 200f, containerSize = 720f) > 0f)
    }
}
