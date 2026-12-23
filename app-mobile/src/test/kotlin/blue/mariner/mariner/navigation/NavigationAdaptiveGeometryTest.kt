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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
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
class NavigationAdaptiveGeometryTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val density: Float = context.resources.displayMetrics.density

    private fun labelFor(destination: PrimaryDestination): String = context.getString(
        when (destination) {
            PrimaryDestination.Home -> R.string.home_title
            PrimaryDestination.Search -> R.string.search_title
            PrimaryDestination.Library -> R.string.navigation_library
            PrimaryDestination.Downloads -> R.string.downloads_title
            PrimaryDestination.Account -> R.string.account_title
        }
    )

    private fun SemanticsNode.accessibleLabels(): List<String> {
        val texts = config
            .getOrNull(SemanticsProperties.Text)
            ?.map { annotated -> annotated.text }
            .orEmpty()
        val descriptions = config
            .getOrNull(SemanticsProperties.ContentDescription)
            .orEmpty()
        return texts + descriptions
    }

    private fun assertIconOnlyBottomBar(
        trace: String,
        root: Rect,
        expectedSelected: PrimaryDestination
    ) {
        val minTargetPx = MarinerSpacing.minTouchTarget.value * density
        composeRule.onNodeWithTag("primary-navigation-bottom").assertIsDisplayed()
        composeRule.onNodeWithTag("primary-navigation-rail").assertDoesNotExist()
        val content = composeRule.onNodeWithTag("destination-content")
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "$trace phone content lost width to a rail: content=$content root=$root",
            content.width >= root.width - 1f
        )
        PrimaryDestination.entries.forEach { destination ->
            val itemNode = composeRule.onNodeWithTag("nav-tab-${destination.name}")
                .assertIsDisplayed()
                .fetchSemanticsNode()
            val item = itemNode.boundsInRoot
            val expectedLabel = labelFor(destination)
            val labels = itemNode.accessibleLabels()
            assertTrue(
                "$trace ${destination.name} accessible label missing: $labels",
                labels.contains(expectedLabel)
            )
            val visibleTexts = itemNode.config
                .getOrNull(SemanticsProperties.Text)
                .orEmpty()
            assertTrue(
                "$trace ${destination.name} icon-only item still renders text: $visibleTexts",
                visibleTexts.isEmpty()
            )
            println("$trace ${destination.name} item=$item labels=$labels root=$root")
            assertTrue(
                "$trace ${destination.name} item width ${item.width}dp < 48dp",
                item.width >= minTargetPx - 1f
            )
            assertTrue(
                "$trace ${destination.name} item height ${item.height}dp < 48dp",
                item.height >= minTargetPx - 1f
            )
            assertTrue(
                "$trace ${destination.name} item outside root: $item vs $root",
                item.left >= root.left - 1f &&
                    item.right <= root.right + 1f &&
                    item.top >= root.top - 1f &&
                    item.bottom <= root.bottom + 1f
            )
        }
        val titleNode = composeRule.onNodeWithTag("primary-navigation-selected-title")
            .assertIsDisplayed()
            .fetchSemanticsNode()
        val title = titleNode.boundsInRoot
        assertTrue(
            "$trace selected title missing: ${titleNode.accessibleLabels()}",
            titleNode.accessibleLabels().contains(labelFor(expectedSelected))
        )
        assertTrue(
            "$trace selected title escapes root: title=$title root=$root",
            title.left >= root.left - 1f &&
                title.right <= root.right + 1f &&
                title.top >= root.top - 1f &&
                title.bottom <= root.bottom + 1f
        )
    }

    private fun setShell(
        rtl: Boolean = false,
        initial: PrimaryDestination = PrimaryDestination.Home
    ): () -> PrimaryDestination {
        var state by mutableStateOf(DiscoveryNavigationState(selected = initial))
        composeRule.setContent {
            MarinerTheme {
                CompositionLocalProvider(
                    LocalLayoutDirection provides if (rtl) {
                        LayoutDirection.Rtl
                    } else {
                        LayoutDirection.Ltr
                    }
                ) {
                    DiscoveryShell(
                        state = state,
                        onSelectTab = { tab ->
                            state = state.copy(selected = tab)
                        }
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("destination-content")
                        ) {
                            Text("destination content")
                        }
                    }
                }
            }
        }
        return { state.selected }
    }

    private fun assertNavLabelsContainedAndSingleLine(
        trace: String,
        root: Rect,
        railMode: Boolean
    ) {
        val minTargetPx = MarinerSpacing.minTouchTarget.value * density
        val heights = mutableListOf<Float>()
        PrimaryDestination.entries.forEach { destination ->
            val itemNode = composeRule.onNodeWithTag("nav-tab-${destination.name}")
                .assertIsDisplayed()
                .fetchSemanticsNode()
            val item = itemNode.boundsInRoot
            val expectedLabel = labelFor(destination)
            val accessibleTexts = itemNode.config
                .getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)
                ?.map { annotated: androidx.compose.ui.text.AnnotatedString -> annotated.text }
                .orEmpty()
            assertTrue(
                "$trace ${destination.name} accessible label missing: $accessibleTexts",
                accessibleTexts.contains(expectedLabel)
            )
            val label = composeRule.onNodeWithText(
                expectedLabel,
                useUnmergedTree = true
            ).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            heights += label.height
            println("$trace ${destination.name} item=$item label=$label root=$root")
            assertTrue(
                "$trace ${destination.name} item width ${item.width}dp < 48dp",
                item.width >= minTargetPx - 1f
            )
            assertTrue(
                "$trace ${destination.name} item height ${item.height}dp < 48dp",
                item.height >= minTargetPx - 1f
            )
            assertTrue(
                "$trace ${destination.name} item outside root: $item vs $root",
                item.left >= root.left - 1f &&
                    item.right <= root.right + 1f &&
                    item.top >= root.top - 1f &&
                    item.bottom <= root.bottom + 1f
            )
            assertTrue(
                "$trace ${destination.name} label escapes item: $label vs $item",
                label.left >= item.left - 1f &&
                    label.right <= item.right + 1f &&
                    label.top >= item.top - 1f &&
                    label.bottom <= item.bottom + 1f
            )
            if (railMode) {
                assertTrue(
                    "$trace ${destination.name} rail item below status: $item",
                    item.top >= root.top - 1f
                )
            }
        }
        val spread = heights.max() - heights.min()
        assertTrue(
            "$trace nav labels wrapped or clipped: heights=$heights",
            spread <= 1.5f
        )
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp")
    fun `phone bottom bar keeps full labels inside 48dp targets at default type`() {
        val selected = setShell()
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithTag("primary-navigation-bottom").assertIsDisplayed()
        composeRule.onNodeWithTag("primary-navigation-rail").assertDoesNotExist()
        assertNavLabelsContainedAndSingleLine("phone-bottom", root, railMode = false)
        composeRule.onNodeWithTag("nav-tab-Downloads").performClick()
        composeRule.waitForIdle()
        assertEquals(PrimaryDestination.Downloads, selected())
        composeRule.onNodeWithTag("nav-tab-Downloads").assertIsSelected()
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp", fontScale = 2f)
    fun `compact landscape 200 percent rail keeps all labels single line and contained`() {
        val selected = setShell(initial = PrimaryDestination.Home)
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithTag("primary-navigation-rail").assertIsDisplayed()
        composeRule.onNodeWithTag("primary-navigation-bottom").assertDoesNotExist()
        assertNavLabelsContainedAndSingleLine("landscape-200", root, railMode = true)
        composeRule.onNodeWithTag("nav-tab-Home").assertIsSelected()
        composeRule.onNodeWithTag("nav-tab-Downloads").performClick()
        composeRule.waitForIdle()
        assertEquals(PrimaryDestination.Downloads, selected())
        composeRule.onNodeWithTag("nav-tab-Downloads").assertIsSelected()
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp", fontScale = 2f)
    fun `phone 200 percent keeps native bottom bar with icon-only adaptive labels`() {
        val selected = setShell(initial = PrimaryDestination.Home)
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        assertIconOnlyBottomBar("phone-200-bottom", root, PrimaryDestination.Home)
        composeRule.onNodeWithTag("nav-tab-Home").assertIsSelected()
        composeRule.onNodeWithTag("nav-tab-Account").performClick()
        composeRule.waitForIdle()
        assertEquals(PrimaryDestination.Account, selected())
        composeRule.onNodeWithTag("nav-tab-Account").assertIsSelected()
        val titleNode = composeRule.onNodeWithTag("primary-navigation-selected-title")
            .fetchSemanticsNode()
        assertTrue(
            "selected title should follow selection: ${titleNode.accessibleLabels()}",
            titleNode.accessibleLabels().contains(labelFor(PrimaryDestination.Account))
        )
        composeRule.onNodeWithTag("nav-tab-Downloads").performTouchInput { longClick() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(labelFor(PrimaryDestination.Downloads)).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "fr-w360dp-h640dp")
    fun `localized compact width keeps bottom bar with adaptive semantic labels`() {
        val selected = setShell(initial = PrimaryDestination.Home)
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        assertIconOnlyBottomBar("french-compact", root, PrimaryDestination.Home)
        composeRule.onNodeWithTag("nav-tab-Account").performClick()
        composeRule.waitForIdle()
        assertEquals(PrimaryDestination.Account, selected())
    }

    @Test
    @Config(qualifiers = "ar-w360dp-h640dp", fontScale = 2f)
    fun `arabic rtl 200 percent keeps bottom bar with adaptive labels reachable`() {
        val selected = setShell(
            rtl = true,
            initial = PrimaryDestination.Home
        )
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        assertIconOnlyBottomBar("arabic-200-bottom", root, PrimaryDestination.Home)
        val home = composeRule.onNodeWithTag("nav-tab-Home")
            .fetchSemanticsNode().boundsInRoot
        val account = composeRule.onNodeWithTag("nav-tab-Account")
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "RTL bottom bar should start Home on the right: home=$home account=$account",
            home.right >= account.right
        )
        composeRule.onNodeWithTag("nav-tab-Account").performClick()
        composeRule.waitForIdle()
        assertEquals(PrimaryDestination.Account, selected())
        composeRule.onNodeWithTag("nav-tab-Account").assertIsSelected()
    }
}
