package blue.mariner.mariner.navigation

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import org.junit.Assert.assertEquals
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
        var state by mutableStateOf(DiscoveryNavigationState())
        composeRule.setContent {
            MarinerTheme {
                DiscoveryShell(
                    state = state,
                    onSelectTab = { tab -> state = state.copy(selected = tab) }
                ) {
                    Box(modifier = Modifier.fillMaxSize()) { Text("destination content") }
                }
            }
        }
        composeRule.onNodeWithTag("primary-navigation-bottom").assertIsDisplayed()
        composeRule.onNodeWithTag("primary-navigation-rail").assertDoesNotExist()
        PrimaryDestination.entries.forEach { destination ->
            composeRule.onNodeWithTag("nav-tab-${destination.name}")
                .assertIsDisplayed()
                .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        }
        composeRule.onNodeWithTag("nav-tab-Home").assertIsSelected()
        composeRule.onNodeWithTag("primary-navigation-selected-title").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_title)).assertIsDisplayed()
        composeRule.onNodeWithTag("nav-tab-Search").performClick()
        composeRule.waitForIdle()
        assertEquals(PrimaryDestination.Search, state.selected)
        composeRule.onNodeWithTag("nav-tab-Search").assertIsSelected()
        composeRule.onNodeWithText(context.getString(R.string.search_title)).assertIsDisplayed()
        composeRule.onNodeWithText("destination content").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-w599dp-h800dp")
    fun `below 600dp keeps bottom bar`() {
        composeRule.setContent {
            MarinerTheme {
                DiscoveryShell(
                    state = DiscoveryNavigationState(),
                    onSelectTab = {}
                ) {
                    Text("content")
                }
            }
        }
        composeRule.onNodeWithTag("primary-navigation-bottom").assertIsDisplayed()
        composeRule.onNodeWithTag("primary-navigation-rail").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "en-w600dp-h960dp")
    fun `tablet width replaces bottom bar with persistent rail`() {
        var state by mutableStateOf(DiscoveryNavigationState())
        composeRule.setContent {
            MarinerTheme {
                DiscoveryShell(
                    state = state,
                    onSelectTab = { tab -> state = state.copy(selected = tab) }
                ) {
                    Text("tablet content")
                }
            }
        }
        composeRule.onNodeWithTag("primary-navigation-rail").assertIsDisplayed()
        composeRule.onNodeWithTag("primary-navigation-bottom").assertDoesNotExist()
        PrimaryDestination.entries.forEach { destination ->
            composeRule.onNodeWithTag("nav-tab-${destination.name}")
                .assertIsDisplayed()
                .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        }
        composeRule.onNodeWithTag("nav-tab-Library").performClick()
        composeRule.waitForIdle()
        assertEquals(PrimaryDestination.Library, state.selected)
        composeRule.onNodeWithText(context.getString(R.string.navigation_library))
            .assertIsDisplayed()
        composeRule.onNodeWithTag("nav-tab-Library").assertIsSelected()
    }

    @Test
    @Config(qualifiers = "ar-w360dp-h640dp", fontScale = 2f)
    fun `compact arabic large type keeps all destinations reachable inside bounds`() {
        var state by mutableStateOf(DiscoveryNavigationState())
        composeRule.setContent {
            MarinerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    DiscoveryShell(
                        state = state,
                        onSelectTab = { tab -> state = state.copy(selected = tab) }
                    ) {
                        Text("content")
                    }
                }
            }
        }
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        PrimaryDestination.entries.forEach { destination ->
            val node = composeRule.onNodeWithTag("nav-tab-${destination.name}")
                .assertIsDisplayed()
                .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
                .fetchSemanticsNode()
            val bounds = node.boundsInRoot
            assertTrue(bounds.left >= root.left - 1f && bounds.right <= root.right + 1f)
            val expectedLabel = context.getString(
                when (destination) {
                    PrimaryDestination.Home -> R.string.home_title
                    PrimaryDestination.Search -> R.string.search_title
                    PrimaryDestination.Library -> R.string.navigation_library
                    PrimaryDestination.Downloads -> R.string.downloads_title
                    PrimaryDestination.Account -> R.string.account_title
                }
            )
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
        composeRule.onNodeWithTag("nav-tab-Account").performClick()
        composeRule.waitForIdle()
        assertEquals(PrimaryDestination.Account, state.selected)
        composeRule.onNodeWithTag("nav-tab-Account").assertIsSelected()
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
        var state by mutableStateOf(DiscoveryNavigationState())
        composeRule.setContent {
            MarinerTheme {
                DiscoveryShell(
                    state = state,
                    onSelectTab = { tab -> state = state.copy(selected = tab) }
                ) {
                    Text("landscape content")
                }
            }
        }
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithTag("primary-navigation-rail").assertIsDisplayed()
        PrimaryDestination.entries.forEach { destination ->
            val bounds = composeRule.onNodeWithTag("nav-tab-${destination.name}")
                .assertIsDisplayed()
                .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
                .fetchSemanticsNode().boundsInRoot
            assertTrue(bounds.top >= root.top - 1f && bounds.bottom <= root.bottom + 1f)
        }
        composeRule.onNodeWithTag("nav-tab-Downloads").performClick()
        composeRule.waitForIdle()
        assertEquals(PrimaryDestination.Downloads, state.selected)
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
