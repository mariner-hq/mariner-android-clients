package blue.mariner.mariner.smartplaylists

import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onRoot
import blue.mariner.mariner.core.design.MarinerSpacing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

internal fun SemanticsNodeInteraction.assertPlaylistTarget(): SemanticsNodeInteraction =
    assertIsDisplayed()
        .assertWidthIsAtLeast(MarinerSpacing.minTouchTarget)
        .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)

internal fun ComposeTestRule.assertPlaylistColumn(node: SemanticsNodeInteraction) {
    val bounds = node.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
    val viewport = onRoot().fetchSemanticsNode().boundsInRoot
    assertEquals(viewport.center.x, bounds.center.x, 1f)
    assertTrue(bounds.width <= with(density) { MarinerSpacing.maxContentWidth.toPx() })
}
