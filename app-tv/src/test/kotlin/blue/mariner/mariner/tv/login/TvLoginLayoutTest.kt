package blue.mariner.mariner.tv.login

import androidx.compose.ui.unit.dp
import blue.mariner.mariner.core.design.MarinerSpacing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TvLoginLayoutTest {
    @Test
    fun `living room viewport splits into brand and bounded form columns`() {
        val layout = TvLoginLayout.resolve(width = 960.dp, height = 540.dp, fontScale = 1f)

        assertTrue(layout.isSplit)
        assertFalse(layout.isLargeText)
        assertEquals(MarinerSpacing.authFormMaxWidth, layout.formColumnWidth)
        assertTrue(layout.brandColumnWidth <= MarinerSpacing.authFormMaxWidth)
        assertTrue(
            layout.brandColumnWidth + layout.sectionSpacing + layout.formColumnWidth <=
                960.dp - layout.horizontalMargin * 2
        )
        assertTrue(layout.markSize >= MarinerSpacing.minTouchTarget * 2)
        assertTrue(layout.markSize <= MarinerSpacing.minTouchTarget * 5)
    }

    @Test
    fun `four k viewport keeps the form bounded and scales the beacon`() {
        val layout = TvLoginLayout.resolve(width = 1920.dp, height = 1080.dp, fontScale = 1f)

        assertTrue(layout.isSplit)
        assertEquals(MarinerSpacing.authFormMaxWidth, layout.formColumnWidth)
        assertTrue(layout.markSize > 145.dp)
        assertTrue(layout.markSize <= MarinerSpacing.minTouchTarget * 5)
        assertTrue(
            layout.markSize * TvLoginLayout.BRAND_HEIGHT_FACTOR +
                layout.verticalMargin * 2 <= 1080.dp
        )
    }

    @Test
    fun `large text stays in the split composition and scales the beacon down`() {
        val comfortable = TvLoginLayout.resolve(960.dp, 540.dp, fontScale = 1f)
        val large = TvLoginLayout.resolve(960.dp, 540.dp, fontScale = 1.5f)

        assertTrue(large.isSplit)
        assertTrue(large.isLargeText)
        assertTrue(large.markSize < comfortable.markSize)
        assertTrue(large.markSize >= MarinerSpacing.minTouchTarget)
        assertEquals(MarinerSpacing.authFormMaxWidth, large.formColumnWidth)
    }

    @Test
    fun `narrow viewport falls back to one bounded column`() {
        val layout = TvLoginLayout.resolve(width = 480.dp, height = 600.dp, fontScale = 1f)

        assertFalse(layout.isSplit)
        assertEquals(
            480.dp - layout.horizontalMargin * 2,
            layout.formColumnWidth
        )
        assertTrue(layout.formColumnWidth <= MarinerSpacing.authFormMaxWidth)
    }

    @Test
    fun `portrait viewport keeps one bounded column`() {
        val layout = TvLoginLayout.resolve(width = 720.dp, height = 1080.dp, fontScale = 1f)

        assertFalse(layout.isSplit)
        assertEquals(MarinerSpacing.authFormMaxWidth, layout.formColumnWidth)
        assertTrue(layout.brandColumnWidth < 720.dp)
    }

    @Test
    fun `keyboard visible falls back to one bounded column with compact vertical margins`() {
        val clean = TvLoginLayout.resolve(width = 960.dp, height = 540.dp, fontScale = 1f)
        val keyboard = TvLoginLayout.resolve(
            width = 960.dp,
            height = 300.dp,
            fontScale = 1f,
            imeVisible = true
        )

        assertTrue(clean.isSplit)
        assertFalse(keyboard.isSplit)
        assertTrue(keyboard.imeVisible)
        assertTrue(keyboard.verticalMargin < clean.verticalMargin)
        assertEquals(MarinerSpacing.authFormMaxWidth, keyboard.formColumnWidth)
    }

    @Test
    fun `large text keyboard stays one bounded form column`() {
        val keyboard = TvLoginLayout.resolve(
            width = 960.dp,
            height = 300.dp,
            fontScale = 1.5f,
            imeVisible = true
        )

        assertFalse(keyboard.isSplit)
        assertTrue(keyboard.isLargeText)
        assertEquals(MarinerSpacing.authFormMaxWidth, keyboard.formColumnWidth)
    }

    @Test
    fun `density roles adjust gutters within shared spacing tokens`() {
        val compact = TvLoginLayout.resolve(960.dp, 540.dp, 1f, densityRole = "compact")
        val comfortable = TvLoginLayout.resolve(960.dp, 540.dp, 1f, densityRole = "comfortable")
        val spacious = TvLoginLayout.resolve(960.dp, 540.dp, 1f, densityRole = "spacious")

        assertTrue(compact.horizontalMargin < comfortable.horizontalMargin)
        assertTrue(comfortable.horizontalMargin < spacious.horizontalMargin)
    }
}
