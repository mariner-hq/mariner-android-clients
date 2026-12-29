package blue.mariner.mariner.shell

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.testing.ShellSeriesFixtures
import blue.mariner.mariner.core.testing.ShellWireFixtures
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-w360dp-h640dp")
internal class ProductionShellDetailTest : ProductionShellFixture() {
    @Test
    @Config(qualifiers = "en-w960dp-h600dp")
    fun `wide tablet item detail keeps title and primary action in first viewport`() {
        assertItemViewport("wide tablet", maxBackdropFraction = 0.5f)
        tapBack()
        harness.awaitHomeItem(ShellWireFixtures.ITEM_TITLE)
        harness.assertRequestContract()
    }

    @Test
    @Config(qualifiers = "en-w891dp-h411dp")
    fun `compact landscape item detail keeps title and primary action in first viewport`() {
        assertItemViewport("compact landscape", maxBackdropFraction = 0.55f)
        harness.assertRequestContract()
    }

    @Test
    fun `show detail navigates through season and episode and restores stacks on back`() {
        launchHome(ShellSeriesFixtures.SHOW_TITLE)
        openDetail(ShellSeriesFixtures.SHOW_TITLE)
        assertSingleRequest("/api/v1/shows/${ShellSeriesFixtures.SHOW_ID}")

        openSeason()
        assertSingleRequest("/api/v1/seasons/${ShellSeriesFixtures.SEASON_ID}")
        assertSingleRequest("/api/v1/seasons/${ShellSeriesFixtures.SEASON_ID}/items")

        harness.scrollToText(ShellSeriesFixtures.EPISODE_TITLE)
        openDetail(ShellSeriesFixtures.EPISODE_TITLE)
        assertSingleRequest("/api/v1/items/${ShellSeriesFixtures.EPISODE_ID}")

        tapBack()
        awaitSeason()
        assertSingleRequest(
            "/api/v1/seasons/${ShellSeriesFixtures.SEASON_ID}",
            "Returning to the season must not reload it"
        )
        tapBack()
        harness.awaitSignedInText(ShellSeriesFixtures.SHOW_TITLE)
        assertSingleRequest(
            "/api/v1/shows/${ShellSeriesFixtures.SHOW_ID}",
            "Returning to the show must not reload it"
        )
        tapBack()
        harness.awaitHomeItem(ShellWireFixtures.ITEM_TITLE)
        harness.assertRequestContract()
    }

    @Test
    @Config(qualifiers = "en-w960dp-h600dp")
    fun `wide tablet show detail keeps title action and season selection reachable`() {
        assertShowViewport("wide tablet")
        openSeason()
        assertSingleRequest("/api/v1/shows/${ShellSeriesFixtures.SHOW_ID}")
        assertSingleRequest("/api/v1/seasons/${ShellSeriesFixtures.SEASON_ID}")
        harness.assertRequestContract()
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `compact landscape show detail keeps rail back and action in first viewport`() {
        assertShowViewport("compact landscape")
        assertSingleRequest("/api/v1/shows/${ShellSeriesFixtures.SHOW_ID}")
        harness.assertRequestContract()
    }

    private fun assertItemViewport(device: String, maxBackdropFraction: Float) {
        launchHome()
        openDetail()
        val density = context.resources.displayMetrics.density
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val title = displayedBounds("item-detail-title")
        val play = displayedBounds("item-detail-play")
        val backdrop = displayedBounds("item-detail-backdrop")
        assertTrue(
            "$device backdrop must stay bounded: $backdrop vs $root",
            backdrop.height <= root.height * maxBackdropFraction
        )
        assertTrue(
            "$device play target too small: $play",
            play.height >= MarinerSpacing.minTouchTarget.value * density - 1f
        )
        assertTrue("title outside first viewport: $title", title.bottom <= root.bottom + 1f)
        assertTrue("play outside first viewport: $play", play.bottom <= root.bottom + 1f)
        assertSingleRequest("/api/v1/items/${ShellWireFixtures.ITEM_ID}")
    }

    private fun assertShowViewport(device: String) {
        launchHome(ShellSeriesFixtures.SHOW_TITLE)
        openDetail(ShellSeriesFixtures.SHOW_TITLE)
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithTag("primary-navigation-rail").assertIsDisplayed()
        val title = displayedBounds("show-detail-title")
        val action = displayedBounds("show-detail-addToCollection")
        val back = displayedBounds("show-detail-back")
        listOf(title, action, back).forEach { bounds ->
            assertTrue(
                "$device show control outside first viewport: $bounds vs $root",
                bounds.top >= root.top - 1f &&
                    bounds.bottom <= root.bottom + 1f &&
                    bounds.left >= root.left - 1f &&
                    bounds.right <= root.right + 1f
            )
        }
    }

    private fun openSeason() {
        harness.scrollToText(ShellSeriesFixtures.SEASON_TITLE)
        composeRule.onNodeWithText(ShellSeriesFixtures.SEASON_TITLE)
            .assertIsDisplayed()
            .performClick()
        awaitSeason()
    }

    private fun awaitSeason() {
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodes(hasTestTag("season-detail-scroll"))
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun displayedBounds(tag: String): Rect = composeRule.onNodeWithTag(tag)
        .assertIsDisplayed()
        .fetchSemanticsNode().boundsInRoot
}
