package blue.mariner.mariner.shell

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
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
internal class ProductionShellNavigationTest : ProductionShellFixture() {
    @Test
    fun `primary destinations retain per tab stacks search query and single home load`() {
        val scenario = launchHome()
        harness.assertPrimaryDestinationsVisible()

        openDetail()
        enterSearchQuery()

        openLibrary()
        harness.scrollToText(context.getString(R.string.favorites_title))
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_openFavorites),
            substring = true
        ).performClick()
        harness.awaitSignedInText(context.getString(R.string.favorites_title))
        harness.pressBack(scenario)
        composeRule.onNodeWithTag("library-hub").assertIsDisplayed()

        harness.selectTab(PrimaryDestination.Home)
        harness.awaitSignedInText(ShellWireFixtures.ITEM_TITLE)
        harness.selectTab(PrimaryDestination.Search)
        composeRule.onNode(hasSetTextAction() and hasText("arrival")).assertIsDisplayed()
        harness.selectTab(PrimaryDestination.Downloads)
        harness.awaitSignedInText(context.getString(R.string.downloads_emptyTitle))
        harness.selectTab(PrimaryDestination.Library)
        composeRule.onNodeWithTag("nav-tab-Library").assertIsSelected()

        assertSingleRequest(
            "/api/v1/home",
            "Home should load once across destinations and tab switches"
        )
        harness.assertRequestContract()
    }

    @Test
    fun `library hub routes to browse and all destinations with one home load`() {
        val scenario = launchHome()
        openLibrary()
        composeRule.onNodeWithTag("library-hub").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_refreshDescription)
        ).assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText("Movies")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        harness.awaitSignedInText(context.getString(R.string.browse_emptyTitle))
        assertSingleRequest("/api/v1/browse")
        harness.pressBack(scenario)
        composeRule.onNodeWithTag("library-hub").assertIsDisplayed()
        harness.awaitSignedInText("Movies")

        fun visit(labelRes: Int, emptyRes: Int) {
            val label = context.getString(labelRes)
            composeRule.onNodeWithTag("library-hub").performScrollToNode(hasText(label))
            composeRule.onNodeWithText(label)
                .assertIsDisplayed()
                .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
                .performClick()
            harness.awaitSignedInText(context.getString(emptyRes))
            harness.pressBack(scenario)
            composeRule.onNodeWithTag("library-hub").assertIsDisplayed()
        }

        listOf(
            R.string.favorites_title to R.string.favorites_emptyTitle,
            R.string.collections_title to R.string.collections_emptyTitle,
            R.string.genres_title to R.string.genres_emptyTitle,
            R.string.people_title to R.string.people_emptyTitle,
            R.string.party_title to R.string.party_emptyTitle
        ).forEach { (label, empty) ->
            visit(label, empty)
            assertSingleRequest(
                "/api/v1/home",
                "Unexpected reload after ${context.getString(label)}: ${server.requestTargets()}"
            )
        }
        // Smart playlists also request Home to resolve library names in rules.
        visit(R.string.smartPlaylists_title, R.string.smartPlaylists_emptyTitle)
        assertTrue(
            "Library hub must not eagerly fetch artwork: ${server.requestTargets()}",
            server.requestTargets().none { it.contains("/images/") }
        )
        harness.assertRequestContract()
    }

    @Test
    fun `browse opens detail and restores page and tab state without duplicate loads`() {
        server.publishBrowseResponse(ShellWireFixtures.POPULATED_LIBRARY_ENTRIES_JSON)
        val scenario = launchHome()
        openLibrary()
        composeRule.onNodeWithText("Movies")
            .assertIsDisplayed()
            .performClick()
        harness.awaitSignedInText(ShellWireFixtures.SILENT_ORBIT_TITLE)
        assertSingleRequest("/api/v1/browse")

        composeRule.onNodeWithText(ShellWireFixtures.ITEM_TITLE).performClick()
        harness.awaitServerRequest("/api/v1/items/${ShellWireFixtures.ITEM_ID}")
        harness.awaitSignedInText(ShellWireFixtures.ITEM_TITLE)
        assertSingleRequest("/api/v1/items/${ShellWireFixtures.ITEM_ID}")
        tapBack()
        harness.awaitSignedInText(ShellWireFixtures.SILENT_ORBIT_TITLE)
        composeRule.onNodeWithText(ShellWireFixtures.ITEM_TITLE).assertIsDisplayed()
        assertSingleRequest(
            "/api/v1/browse",
            "Back from detail must not reload the settled browse page"
        )

        harness.selectTab(PrimaryDestination.Home)
        harness.awaitHomeItem(ShellWireFixtures.ITEM_TITLE)
        harness.selectTab(PrimaryDestination.Library)
        harness.awaitSignedInText(ShellWireFixtures.SILENT_ORBIT_TITLE)
        composeRule.onNodeWithTag("nav-tab-Library").assertIsSelected()
        assertSingleRequest(
            "/api/v1/browse",
            "Switching tabs must retain the browse page without another request"
        )

        scenario.recreate()
        composeRule.waitForIdle()
        harness.idleMainLooper()
        harness.awaitSignedInText(ShellWireFixtures.SILENT_ORBIT_TITLE)
        assertSingleRequest(
            "/api/v1/browse",
            "Recreation must restore the browse page without another request"
        )
        harness.assertRequestContract()
    }

    @Test
    @Config(qualifiers = "en-w960dp-h600dp")
    fun `wide tablet library hub keeps rail cover card and discover targets in bounds`() {
        launchHome()
        openLibrary()
        val density = context.resources.displayMetrics.density
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val rail = composeRule.onNodeWithTag("primary-navigation-rail")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithTag("nav-tab-Library").assertIsSelected()
        val title = composeRule.onNode(
            heading(context.getString(R.string.navigation_library))
        ).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val card = composeRule.onNodeWithTag("library-cover")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "wide tablet library title outside bounds: $title vs $root",
            title.top >= root.top - 1f &&
                title.bottom <= root.bottom + 1f &&
                title.left >= rail.right - 1f &&
                title.right <= root.right + 1f
        )
        assertTrue(
            "wide tablet library card outside rail-safe bounds: $card vs rail=$rail",
            card.left >= rail.right - 1f &&
                card.right <= root.right - 24f * density + 1f &&
                card.top >= root.top - 1f &&
                card.bottom <= root.bottom + 1f
        )
        composeRule.onNodeWithTag("library-hub")
            .performScrollToNode(hasText(context.getString(R.string.favorites_title)))
        val favorite = composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_openFavorites),
            substring = true
        ).assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "wide tablet discover tile outside bounds: $favorite vs $root",
            favorite.left >= rail.right - 1f &&
                favorite.right <= root.right + 1f &&
                favorite.top >= root.top - 1f &&
                favorite.bottom <= root.bottom + 1f
        )
        assertSingleRequest("/api/v1/home")
        harness.assertRequestContract()
    }

    @Test
    fun `back pops active stack returns home and reselect pops active tab root`() {
        val scenario = launchHome()

        harness.selectTab(PrimaryDestination.Search)
        harness.awaitSignedInText(context.getString(R.string.search_initialTitle))
        harness.pressBack(scenario)
        harness.assertHomeTitleVisible()

        openDetail()
        harness.selectTab(PrimaryDestination.Home)
        harness.awaitHomeItem(ShellWireFixtures.ITEM_TITLE)
        harness.assertHomeTitleVisible()
        composeRule.onNodeWithText(context.getString(R.string.detail_itemTitle))
            .assertDoesNotExist()
        harness.assertRequestContract()
    }

    @Test
    fun `selected destination and retained state survive activity recreation`() {
        val scenario = launchHome()

        enterSearchQuery()
        openLibrary()

        scenario.recreate()
        composeRule.waitForIdle()
        harness.idleMainLooper()
        composeRule.onNodeWithTag("nav-tab-Library").assertIsSelected()
        harness.awaitSignedInText("Movies")
        harness.selectTab(PrimaryDestination.Search)
        composeRule.onNode(hasSetTextAction() and hasText("arrival")).assertIsDisplayed()
        assertSingleRequest(
            "/api/v1/home",
            "Recreation should retain the shared Home load"
        )
        harness.assertRequestContract()
    }

    private fun enterSearchQuery() {
        openSearch()
        composeRule.onNode(hasSetTextAction()).performTextInput("arrival")
        composeRule.waitForIdle()
    }
}
