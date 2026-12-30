package blue.mariner.mariner.navigation

import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DiscoveryShellTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    @Config(qualifiers = "en-w360dp-h640dp")
    fun `compact width uses bottom navigation for all five destinations`() {
        val selected = composeRule.setInteractiveShell()
        composeRule.onNodeWithTag("primary-navigation-bottom").assertIsDisplayed()
        composeRule.onNodeWithTag("primary-navigation-rail").assertDoesNotExist()
        PrimaryDestination.entries.forEach { destination ->
            composeRule.onNodeWithTag("nav-tab-${destination.name}")
                .assertIsDisplayed()
                .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        }
        composeRule.onNodeWithTag("nav-tab-Home").assertIsSelected()
        composeRule.onNodeWithTag("primary-navigation-selected-title").assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.home_title)).assertIsDisplayed()
        composeRule.selectTab(PrimaryDestination.Search, selected)
        composeRule.onNodeWithText(context.getString(R.string.search_title)).assertIsDisplayed()
        composeRule.onNodeWithText("destination content").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-w599dp-h800dp")
    fun `below 600dp keeps bottom bar`() {
        composeRule.setInteractiveShell { Text("content") }
        composeRule.onNodeWithTag("primary-navigation-bottom").assertIsDisplayed()
        composeRule.onNodeWithTag("primary-navigation-rail").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "en-w600dp-h960dp")
    fun `tablet width replaces bottom bar with persistent rail`() {
        val selected = composeRule.setInteractiveShell { Text("tablet content") }
        composeRule.onNodeWithTag("primary-navigation-rail").assertIsDisplayed()
        composeRule.onNodeWithTag("primary-navigation-bottom").assertDoesNotExist()
        PrimaryDestination.entries.forEach { destination ->
            composeRule.onNodeWithTag("nav-tab-${destination.name}")
                .assertIsDisplayed()
                .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        }
        composeRule.selectTab(PrimaryDestination.Library, selected)
        composeRule.onNodeWithText(context.getString(R.string.navigation_library))
            .assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar-w360dp-h640dp", fontScale = 2f)
    fun `compact arabic large type keeps all destinations reachable inside bounds`() {
        val selected = composeRule.setInteractiveShell(rtl = true) { Text("content") }
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        PrimaryDestination.entries.forEach { destination ->
            val node = composeRule.onNodeWithTag("nav-tab-${destination.name}")
                .assertIsDisplayed()
                .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
                .fetchSemanticsNode()
            val bounds = node.boundsInRoot
            assertTrue(bounds.left >= root.left - 1f && bounds.right <= root.right + 1f)
            val expectedLabel = context.labelFor(destination)
            assertTrue(
                "Missing semantic label for ${destination.name}: " +
                    node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty(),
                node.config.getOrNull(SemanticsProperties.ContentDescription)
                    .orEmpty()
                    .contains(expectedLabel)
            )
        }
        val homeTitle = composeRule.onNodeWithTag("primary-navigation-selected-title")
            .assertIsDisplayed()
        assertTrue(
            "Missing selected Home title",
            homeTitle.fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)
                .orEmpty()
                .any { it.text == context.getString(R.string.home_title) }
        )
        composeRule.selectTab(PrimaryDestination.Account, selected)
        val accountNode = composeRule.onNodeWithTag("nav-tab-Account")
            .fetchSemanticsNode()
        assertTrue(
            "Missing selected Account label",
            accountNode.config.getOrNull(SemanticsProperties.ContentDescription)
                .orEmpty()
                .contains(context.getString(R.string.account_title))
        )
        composeRule.onNodeWithTag("primary-navigation-selected-title")
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.account_title))
            .assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp", fontScale = 2f)
    fun `compact landscape rail large type keeps all destinations reachable`() {
        val selected = composeRule.setInteractiveShell { Text("landscape content") }
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithTag("primary-navigation-rail").assertIsDisplayed()
        PrimaryDestination.entries.forEach { destination ->
            val bounds = composeRule.onNodeWithTag("nav-tab-${destination.name}")
                .assertIsDisplayed()
                .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
                .fetchSemanticsNode().boundsInRoot
            assertTrue(bounds.top >= root.top - 1f && bounds.bottom <= root.bottom + 1f)
        }
        composeRule.selectTab(PrimaryDestination.Downloads, selected)
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp")
    fun `immersive playback and live party destinations hide primary navigation`() {
        var state by mutableStateOf(
            DiscoveryNavigationState(
                tabStacks = DiscoveryNavigationState.defaultTabStacks() +
                    (
                        PrimaryDestination.Home to listOf(
                            DiscoveryDestination.Home,
                            DiscoveryDestination.Playback("item-1", "Arrival")
                        )
                        )
            )
        )
        composeRule.setContent {
            MarinerTheme {
                DiscoveryShell(
                    state = state,
                    onSelectTab = { tab -> state = state.copy(selected = tab) }
                ) {
                    Text("full screen content")
                }
            }
        }
        composeRule.onNodeWithTag("primary-navigation-bottom").assertDoesNotExist()
        composeRule.onNodeWithTag("primary-navigation-rail").assertDoesNotExist()
        composeRule.onNodeWithText("full screen content").assertIsDisplayed()

        state = DiscoveryNavigationState(
            tabStacks = DiscoveryNavigationState.defaultTabStacks() +
                (
                    PrimaryDestination.Home to listOf(
                        DiscoveryDestination.Home,
                        DiscoveryDestination.PartyLive("party-1")
                    )
                    )
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("primary-navigation-bottom").assertDoesNotExist()
    }
}
