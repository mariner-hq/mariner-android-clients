package blue.mariner.mariner.navigation

import android.content.Context
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.MarinerSpacing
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
            val expectedLabel = context.labelFor(destination)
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
        val expectedTitle = context.labelFor(expectedSelected)
        assertTrue(
            "$trace selected title missing: ${titleNode.accessibleLabels()}",
            titleNode.accessibleLabels().contains(expectedTitle)
        )
        assertTrue(
            "$trace title must share the navigation surface",
            composeRule.onNodeWithTag("primary-navigation-surface")
                .fetchSemanticsNode().boundsInRoot.intersect(title) == title
        )
        val selectedNode = composeRule.onNodeWithTag("nav-tab-${expectedSelected.name}")
            .assertIsSelected()
            .fetchSemanticsNode()
        val selected = selectedNode.boundsInRoot
        assertTrue(
            "$trace caption should sit under its selected icon: $title vs $selected",
            title.top >= selected.bottom - 1f &&
                selected.center.x in title.left..title.right
        )
        assertTrue(
            "$trace selected item label missing: ${selectedNode.accessibleLabels()}",
            selectedNode.accessibleLabels().contains(expectedTitle)
        )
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
            val expectedLabel = context.labelFor(destination)
            val accessibleTexts = itemNode.config
                .getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)
                ?.map { annotated: androidx.compose.ui.text.AnnotatedString -> annotated.text }
                .orEmpty()
            assertTrue(
                "$trace ${destination.name} accessible label missing: $accessibleTexts",
                accessibleTexts.contains(expectedLabel)
            )
            val layouts = mutableListOf<TextLayoutResult>()
            val label = composeRule.onNodeWithText(
                expectedLabel,
                useUnmergedTree = true
            ).assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                .fetchSemanticsNode().boundsInRoot
            val layout = layouts.single()
            // TextAlign.Center can keep a paragraph as wide as the parent even
            // when the Text node wraps its contents. Check the actual line.
            val lineWidth = layout.getLineRight(0) - layout.getLineLeft(0)
            assertTrue(
                "$trace clipped $expectedLabel: ${layout.size} line=$lineWidth",
                !layout.didOverflowHeight &&
                    !layout.isLineEllipsized(0) &&
                    layout.getLineEnd(0) == expectedLabel.length &&
                    lineWidth <= label.width + 1f
            )
            assertEquals(1, layout.lineCount)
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
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `phone bottom bar keeps full labels inside 48dp targets at default type`() {
        val selected = composeRule.setInteractiveShell()
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithTag("primary-navigation-bottom").assertIsDisplayed()
        composeRule.onNodeWithTag("primary-navigation-rail").assertDoesNotExist()
        assertNavLabelsContainedAndSingleLine("phone-bottom", root, railMode = false)
        composeRule.selectTab(PrimaryDestination.Downloads, selected)
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp")
    fun `compact default phone displays five full labels inside the tabs`() {
        val selected = composeRule.setInteractiveShell(initial = PrimaryDestination.Search)
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        assertNavLabelsContainedAndSingleLine("phone-compact", root, railMode = false)
        composeRule.onNodeWithTag("nav-tab-Search").assertIsSelected()
        composeRule.onNodeWithTag("primary-navigation-selected-title").assertDoesNotExist()
        assertEquals(PrimaryDestination.Search, selected())
        composeRule.selectTab(PrimaryDestination.Downloads, selected)
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp", fontScale = 2f)
    fun `compact landscape 200 percent rail keeps all labels single line and contained`() {
        val selected = composeRule.setInteractiveShell()
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithTag("primary-navigation-rail").assertIsDisplayed()
        composeRule.onNodeWithTag("primary-navigation-bottom").assertDoesNotExist()
        assertNavLabelsContainedAndSingleLine("landscape-200", root, railMode = true)
        composeRule.onNodeWithTag("nav-tab-Home").assertIsSelected()
        composeRule.selectTab(PrimaryDestination.Downloads, selected)
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp", fontScale = 2f)
    fun `phone 200 percent keeps native bottom bar with icon-only adaptive labels`() {
        val selected = composeRule.setInteractiveShell()
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        assertIconOnlyBottomBar("phone-200-bottom", root, PrimaryDestination.Home)
        composeRule.onNodeWithTag("nav-tab-Home").assertIsSelected()
        composeRule.selectTab(PrimaryDestination.Account, selected)
        val titleNode = composeRule.onNodeWithTag("primary-navigation-selected-title")
            .assertIsDisplayed()
            .fetchSemanticsNode()
        assertTrue(
            "selected title should follow selection: ${titleNode.accessibleLabels()}",
            titleNode.accessibleLabels().contains(context.labelFor(PrimaryDestination.Account))
        )
        val accountNode = composeRule.onNodeWithTag("nav-tab-Account")
            .fetchSemanticsNode()
        assertTrue(
            "selected item label should follow selection: ${accountNode.accessibleLabels()}",
            accountNode.accessibleLabels().contains(context.labelFor(PrimaryDestination.Account))
        )
        composeRule.showDownloadsTooltip(context.labelFor(PrimaryDestination.Downloads))
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp", fontScale = 2f)
    fun `phone 200 percent tooltip sits above selected title row`() {
        composeRule.setInteractiveShell()
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val title = composeRule.onNodeWithTag("primary-navigation-selected-title")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val downloads = context.labelFor(PrimaryDestination.Downloads)
        val tooltip = composeRule.showDownloadsTooltip(downloads)
        assertTrue(
            "tooltip overlaps selected title row: tooltip=$tooltip title=$title",
            tooltip.bottom <= title.top + 1f
        )
        assertTrue(
            "tooltip escapes top of screen: tooltip=$tooltip root=$root",
            tooltip.top >= root.top - 1f
        )
        assertTrue(
            "tooltip escapes horizontal bounds: tooltip=$tooltip root=$root",
            tooltip.left >= root.left - 1f && tooltip.right <= root.right + 1f
        )
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp", fontScale = 2f)
    fun `phone 200 percent selected visible title follows every destination tab`() {
        val selected = composeRule.setInteractiveShell()
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        PrimaryDestination.entries.forEach { destination ->
            if (selected() != destination) {
                composeRule.onNodeWithTag("nav-tab-${destination.name}").performClick()
                composeRule.waitForIdle()
            }
            assertEquals(destination, selected())
            assertIconOnlyBottomBar("all-tabs-${destination.name}", root, destination)
            val titleNode = composeRule.onNodeWithTag("primary-navigation-selected-title")
                .assertIsDisplayed()
                .fetchSemanticsNode()
            assertTrue(
                "all-tabs-${destination.name} selected title did not update: " +
                    titleNode.accessibleLabels(),
                titleNode.accessibleLabels().contains(context.labelFor(destination))
            )
        }
    }

    @Test
    @Config(qualifiers = "fr-w411dp-h891dp")
    fun `French labels use their measured space instead of five uniformly wide slots`() {
        val selected = composeRule.setInteractiveShell()
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        assertNavLabelsContainedAndSingleLine("french-full", root, railMode = false)
        composeRule.selectTab(PrimaryDestination.Downloads, selected)
    }

    @Test
    @Config(qualifiers = "fr-w360dp-h640dp")
    fun `localized compact width keeps bottom bar with adaptive semantic labels`() {
        val selected = composeRule.setInteractiveShell()
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        assertIconOnlyBottomBar("french-compact", root, PrimaryDestination.Home)
        composeRule.selectTab(PrimaryDestination.Account, selected)
    }

    @Test
    @Config(qualifiers = "ar-w360dp-h640dp", fontScale = 2f)
    fun `arabic rtl 200 percent keeps bottom bar with adaptive labels reachable`() {
        val selected = composeRule.setInteractiveShell(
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
        composeRule.selectTab(PrimaryDestination.Account, selected)
    }
}
