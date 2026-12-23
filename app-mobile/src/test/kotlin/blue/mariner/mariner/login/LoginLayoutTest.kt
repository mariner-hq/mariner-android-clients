package blue.mariner.mariner.login

import androidx.compose.ui.unit.dp
import blue.mariner.mariner.core.design.MarinerSpacing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LoginLayoutTest {
    @Test
    fun `compact phone portrait stays one bounded column with scaled mark`() {
        val layout = LoginLayout.resolve(
            width = 320.dp,
            height = 568.dp,
            fontScale = 1f
        )

        assertFalse(layout.isHorizontal)
        assertFalse(layout.isLargeText)
        assertEquals(320.dp - MarinerSpacing.xl * 2, layout.contentColumnWidth)
        assertEquals(72.dp, layout.markSize)
    }

    @Test
    fun `short landscape phone splits into brand and bounded form columns`() {
        val layout = LoginLayout.resolve(
            width = 891.dp,
            height = 411.dp,
            fontScale = 1f
        )

        assertTrue(layout.isHorizontal)
        assertTrue(layout.brandColumnWidth <= MarinerSpacing.authBrandMaxWidth)
        assertTrue(layout.contentColumnWidth >= MarinerSpacing.authContentMinWidth)
        assertEquals(MarinerSpacing.authFormMaxWidth, layout.contentColumnWidth)
        assertTrue(
            layout.brandColumnWidth + layout.sectionSpacing + layout.contentColumnWidth <=
                891.dp - layout.horizontalMargin * 2
        )
    }

    @Test
    fun `tablet landscape also uses two panes when enough space exists`() {
        val layout = LoginLayout.resolve(
            width = 960.dp,
            height = 600.dp,
            fontScale = 1f
        )

        assertTrue(layout.isHorizontal)
        assertEquals(MarinerSpacing.authBrandMaxWidth, layout.brandColumnWidth)
        assertEquals(MarinerSpacing.authFormMaxWidth, layout.contentColumnWidth)
    }

    @Test
    fun `tablet portrait bounds the form column and centers it`() {
        val layout = LoginLayout.resolve(
            width = 600.dp,
            height = 960.dp,
            fontScale = 1f
        )

        assertFalse(layout.isHorizontal)
        assertEquals(MarinerSpacing.authFormMaxWidth, layout.contentColumnWidth)
        assertTrue(layout.contentColumnWidth < 600.dp)
        assertEquals(MarinerSpacing.authMarkMaxSize, layout.markSize)
    }

    @Test
    fun `narrow split width stays single column without exceeding available width`() {
        val layout = LoginLayout.resolve(
            width = 480.dp,
            height = 600.dp,
            fontScale = 1f
        )

        assertFalse(layout.isHorizontal)
        assertEquals(480.dp - MarinerSpacing.xl * 2, layout.contentColumnWidth)
    }

    @Test
    fun `large text falls back to one column even in wide landscape`() {
        val comfortable = LoginLayout.resolve(891.dp, 411.dp, fontScale = 1f)
        val large = LoginLayout.resolve(891.dp, 411.dp, fontScale = 1.5f)
        val accessibility = LoginLayout.resolve(891.dp, 411.dp, fontScale = 2f)

        assertTrue(comfortable.isHorizontal)
        assertFalse(large.isHorizontal)
        assertTrue(large.isLargeText)
        assertFalse(accessibility.isHorizontal)
        assertEquals(MarinerSpacing.authFormMaxWidth, large.contentColumnWidth)
        assertTrue(large.markSize >= MarinerSpacing.minTouchTarget)
    }

    @Test
    fun `keyboard visible keeps one bounded form column even in wide landscape`() {
        val visible = LoginLayout.resolve(891.dp, 300.dp, fontScale = 1f)
        val keyboard = LoginLayout.resolve(
            width = 891.dp,
            height = 300.dp,
            fontScale = 1f,
            imeVisible = true
        )

        assertTrue(visible.isHorizontal)
        assertFalse(keyboard.isHorizontal)
        assertEquals(MarinerSpacing.authFormMaxWidth, keyboard.contentColumnWidth)
    }

    @Test
    fun `density roles adjust gutters within shared spacing tokens`() {
        val compact = LoginLayout.resolve(600.dp, 960.dp, 1f, densityRole = "compact")
        val comfortable = LoginLayout.resolve(600.dp, 960.dp, 1f, densityRole = "comfortable")
        val spacious = LoginLayout.resolve(600.dp, 960.dp, 1f, densityRole = "spacious")

        assertTrue(compact.horizontalMargin < comfortable.horizontalMargin)
        assertTrue(comfortable.horizontalMargin < spacious.horizontalMargin)
        assertTrue(compact.sectionSpacing <= comfortable.sectionSpacing)
    }

    @Test
    fun `compact and large text stack the server summary action`() {
        val compact = LoginLayout.resolve(360.dp, 640.dp, 1f)
        val largeText = LoginLayout.resolve(
            width = 600.dp,
            height = 960.dp,
            fontScale = 2f
        )
        val tablet = LoginLayout.resolve(600.dp, 960.dp, 1f)
        val landscape = LoginLayout.resolve(891.dp, 411.dp, 1f)

        assertTrue(compact.serverSummaryStacked)
        assertTrue(largeText.serverSummaryStacked)
        assertFalse(tablet.serverSummaryStacked)
        assertFalse(landscape.serverSummaryStacked)
    }

    @Test
    fun `open keyboard keeps a compact normal summary inline to preserve submit space`() {
        val clean = LoginLayout.resolve(360.dp, 640.dp, 1f, imeVisible = false)
        val keyboard = LoginLayout.resolve(360.dp, 336.dp, 1f, imeVisible = true)
        val largeKeyboard = LoginLayout.resolve(360.dp, 336.dp, 2f, imeVisible = true)

        assertTrue(clean.serverSummaryStacked)
        assertFalse(keyboard.serverSummaryStacked)
        assertTrue(largeKeyboard.serverSummaryStacked)
    }
}
