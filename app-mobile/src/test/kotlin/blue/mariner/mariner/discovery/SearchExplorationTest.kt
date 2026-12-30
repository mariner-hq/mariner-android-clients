package blue.mariner.mariner.discovery

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import blue.mariner.mariner.R
import blue.mariner.mariner.shell.ProductionShellFixture
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-w360dp-h640dp")
internal class SearchExplorationTest : ProductionShellFixture() {
    @Test
    fun `shortcuts load on tap and back returns to the selected search scope`() {
        val scenario = launchHome()
        openSearch()
        composeRule.onNodeWithTag("search-scope-movies").performClick()
        composeRule.waitForIdle()

        fun visit(label: Int, empty: Int, path: String) {
            assertTrue("Unexpected prefetch: $path", server.requestsTo(path).isEmpty())
            composeRule.onNodeWithContentDescription(context.getString(label))
                .performScrollTo()
                .assertIsDisplayed()
                .performClick()
            harness.awaitSignedInText(context.getString(empty))
            composeRule.onNodeWithTag("nav-tab-Search").assertIsSelected()
            harness.pressBack(scenario)
            composeRule.onNodeWithTag("search-scope-movies").assertIsSelected()
            assertSingleRequest(path)
        }

        visit(R.string.home_openGenres, R.string.genres_emptyTitle, "/api/v1/genres")
        visit(R.string.home_openPeople, R.string.people_emptyTitle, "/api/v1/people")
        visit(
            R.string.home_openCollections,
            R.string.collections_emptyTitle,
            "/api/v1/collections"
        )
        assertTrue(server.requestsTo("/api/v1/search").isEmpty())
        harness.assertRequestContract()
    }
}
