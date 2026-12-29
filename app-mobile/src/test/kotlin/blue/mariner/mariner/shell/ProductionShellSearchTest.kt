package blue.mariner.mariner.shell

import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import blue.mariner.mariner.R
import blue.mariner.mariner.core.testing.ShellFixtureServer
import blue.mariner.mariner.core.testing.ShellWireFixtures
import blue.mariner.mariner.navigation.PrimaryDestination
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-w360dp-h640dp")
internal class ProductionShellSearchTest : ProductionShellFixture() {
    @Test
    fun `search result navigation retains query scope results and scroll`() {
        searchForArrival()
        composeRule.onNodeWithTag("search-scope-all").assertIsSelected()
        val firstSearch = server.requestsTo("/api/v1/search").single()
        assertTrue(
            "Search must send q without an unsupported type filter: ${firstSearch.target}",
            firstSearch.target.contains("q=arrival") &&
                !firstSearch.target.contains("type=")
        )

        composeRule.onNodeWithTag("search-results")
            .performScrollToNode(hasText(ShellWireFixtures.ITEM_TITLE))
        composeRule.waitForIdle()
        composeRule.onNodeWithText(ShellWireFixtures.ITEM_TITLE)
            .assertIsDisplayed()
            .performClick()
        harness.awaitServerRequest("/api/v1/items/${ShellWireFixtures.ITEM_ID}")
        harness.awaitSignedInText(ShellWireFixtures.ITEM_TITLE)
        tapBack()
        assertRetainedResults()
        assertSingleRequest(
            "/api/v1/search",
            "Returning from detail must not repeat the settled search"
        )

        openLibrary()
        harness.selectTab(PrimaryDestination.Search)
        assertRetainedResults()
        harness.awaitMainLooperCondition {
            server.requestsTo("/api/v1/search").size == 1
        }

        val scopedSearch = switchScope("movies")
        assertTrue(
            "Movies scope must send the server movie type: ${scopedSearch.target}",
            scopedSearch.target.contains("q=arrival") &&
                scopedSearch.target.contains("type=movie")
        )
        harness.awaitMainLooperCondition {
            harness.showsText(context.getString(R.string.search_resultCount, 9L))
        }
        composeRule.onNodeWithTag("search-scope-movies").assertIsSelected()
        composeRule.onNode(hasSetTextAction() and hasText("arrival")).assertIsDisplayed()

        openLibrary()
        harness.selectTab(PrimaryDestination.Search)
        composeRule.onNode(hasSetTextAction() and hasText("arrival")).assertIsDisplayed()
        composeRule.onNodeWithTag("search-scope-movies").assertIsSelected()
        composeRule.onNodeWithText("Harbor Result 1").assertIsDisplayed()
        harness.awaitMainLooperCondition {
            server.requestsTo("/api/v1/search").size == 2
        }
        harness.assertRequestContract()
    }

    @Test
    fun `search people scope shows people without media paging or type filter`() {
        searchForArrival()

        val peopleSearch = switchScope("people")
        assertTrue(
            "People scope must request the unfiltered server search: ${peopleSearch.target}",
            peopleSearch.target.contains("q=arrival") &&
                !peopleSearch.target.contains("type=")
        )
        harness.awaitSignedInText(ShellWireFixtures.SEARCH_PERSON_NAME)
        composeRule.onNodeWithText(ShellWireFixtures.SEARCH_PERSON_NAME)
            .assertIsDisplayed()
            .assert(hasClickAction())
        composeRule.onNodeWithText(context.getString(R.string.search_resultCount, 1L))
            .assertIsDisplayed()
        composeRule.onNodeWithTag("search-load-more").assertDoesNotExist()
        assertTrue(
            "People scope must hide media results",
            composeRule.onAllNodesWithText("Harbor Result 1").fetchSemanticsNodes().isEmpty()
        )
        harness.assertRequestContract()
    }

    private fun searchForArrival() {
        launchHome()
        openSearch()
        composeRule.onNodeWithTag("search-field").performTextInput("arrival")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("search-submit").performClick()
        harness.awaitServerRequest("/api/v1/search")
        harness.awaitMainLooperCondition {
            harness.showsText(context.getString(R.string.search_resultCount, 10L))
        }
    }

    private fun assertRetainedResults() {
        harness.awaitMainLooperCondition {
            harness.showsText(ShellWireFixtures.ITEM_TITLE)
        }
        composeRule.onNode(hasSetTextAction() and hasText("arrival")).assertIsDisplayed()
        composeRule.onNodeWithTag("search-scope-all").assertIsSelected()
        composeRule.onNodeWithText(ShellWireFixtures.ITEM_TITLE).assertIsDisplayed()
    }

    private fun switchScope(scope: String): ShellFixtureServer.RequestRecord {
        composeRule.onNodeWithTag("search-scope-$scope").performClick()
        harness.awaitMainLooperCondition { server.requestsTo("/api/v1/search").size >= 2 }
        return server.requestsTo("/api/v1/search")[1]
    }
}
