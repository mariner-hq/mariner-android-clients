package blue.mariner.mariner.discovery

import android.accessibilityservice.AccessibilityServiceInfo
import android.view.View
import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTypography
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
internal class BrowseGeometryTest : BrowseGeometryFixture() {
    private fun assertControlsAreTargets() {
        composeRule.onNodeWithTag("browse-refresh")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithContentDescription(context.getString(R.string.browse_filters))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithContentDescription(context.getString(R.string.browse_sort))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithContentDescription(context.getString(R.string.browse_gridView))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .assertIsSelected()
        composeRule.onNodeWithContentDescription(context.getString(R.string.browse_listView))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `phone portrait renders a dense three column poster grid inside safe bounds`() {
        val openedItems = mutableListOf<String>()
        var backs = 0
        setBrowseInShell(
            state = { browseState() },
            onBack = { backs += 1 },
            onOpenItem = { openedItems += it }
        )
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val statusBottom = root.top + 24f * density
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, backs)
        composeRule.onNodeWithText("Harbor Films").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.home_libraryTypeMovie))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_itemCount, 12))
            .assertIsDisplayed()
        assertControlsAreTargets()

        val cards = composeRule.onAllNodesWithTag("browse-poster-card")
            .fetchSemanticsNodes()
            .take(3)
            .map { it.boundsInRoot }
        assertEquals(3, cards.size)
        assertEquals(cards[0].top, cards[1].top, 2f)
        assertEquals(cards[0].top, cards[2].top, 2f)
        assertTrue(
            "phone portrait should form three poster columns: $cards",
            cards[0].left < cards[1].left && cards[1].left < cards[2].left
        )
        cards.forEach { bounds ->
            assertTrue(
                "poster card clipped by safe bounds: $bounds vs root=$root",
                bounds.left >= root.left + 16f * density - 1f &&
                    bounds.right <= root.right - 16f * density + 1f &&
                    bounds.top >= statusBottom - 1f &&
                    bounds.bottom <= root.bottom - 1f
            )
            assertTrue(
                "poster cards should be dense artwork tiles: $bounds",
                bounds.width < root.width * 0.34f &&
                    bounds.height >= MarinerSpacing.minTouchTarget.value * density * 3f
            )
        }
        composeRule.onNodeWithText("Arrival").performClick()
        assertEquals(listOf("movie-1"), openedItems)
        composeRule.onNodeWithTag("browse-grid")
            .performScrollToNode(hasText("Harbor Film 12"))
        composeRule.onNodeWithText("Harbor Film 12").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-w320dp-h800dp")
    fun `compact phone wraps long titles inside narrow poster cards`() {
        val longTitle = "The Extraordinary Chronicle of the Northern Lighthouse " +
            "Keepers and Their Families"
        setBrowseInShell(
            state = { browseState(entries = populatedEntries(longTitle = longTitle)) }
        )
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithTag("browse-grid")
            .performScrollToNode(hasText(longTitle))
        composeRule.waitForIdle()
        val card = composeRule.onAllNodesWithTag("browse-poster-card")[0]
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val title = composeRule.onNodeWithText(longTitle, useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val lineHeight = MarinerTypography.titleMedium.lineHeight.value * density
        assertTrue(
            "long poster title should wrap to multiple lines: $title",
            title.height >= lineHeight * 1.8f
        )
        assertTrue(
            "long poster title escapes card bounds: $title vs $card",
            title.left >= card.left - 1f &&
                title.right <= card.right + 1f &&
                title.bottom <= card.bottom + 1f
        )
        assertTrue(
            "compact poster card escapes safe bounds: $card vs $root",
            card.left >= root.left + 16f * density - 1f &&
                card.right <= root.right - 16f * density + 1f &&
                card.top >= root.top + 24f * density - 1f
        )
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `list layout renders compact artwork rows and opens entries`() {
        val openedItems = mutableListOf<String>()
        setBrowseInShell(
            state = { browseState(query = DiscoveryQueryUi(layout = DiscoveryLayout.List)) },
            onOpenItem = { openedItems += it }
        )
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithTag("browse-list").assertIsDisplayed()
        composeRule.onNodeWithTag("browse-grid").assertDoesNotExist()
        composeRule.onNodeWithContentDescription(context.getString(R.string.browse_listView))
            .assertIsSelected()
        val row = composeRule.onAllNodesWithTag("browse-list-row")[0]
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "list row clipped by safe bounds: $row vs root=$root",
            row.left >= root.left + 16f * density - 1f &&
                row.right <= root.right - 16f * density + 1f &&
                row.height >= MarinerSpacing.minTouchTarget.value * density
        )
        val artwork = composeRule.onAllNodesWithTag(
            "browse-entry-artwork",
            useUnmergedTree = true
        )[0]
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "list artwork should be a compact portrait thumbnail: $artwork vs row=$row",
            artwork.left >= row.left - 1f &&
                artwork.right <= row.right + 1f &&
                artwork.top >= row.top - 1f &&
                artwork.bottom <= row.bottom + 1f &&
                artwork.height > artwork.width
        )
        composeRule.onNodeWithText("Arrival").performClick()
        assertEquals(listOf("movie-1"), openedItems)
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `compact landscape with insets shows rail controls and first poster row`() {
        val openedItems = mutableListOf<String>()
        setBrowseInShell(
            state = { browseState() },
            onOpenItem = { openedItems += it }
        )
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val rail = composeRule.onNodeWithTag("primary-navigation-rail")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithTag("nav-tab-Library").assertIsSelected()
        assertControlsAreTargets()
        val statusBottom = root.top + 24f * density
        val navigationTop = root.bottom - 24f * density
        val header = composeRule.onNodeWithTag("browse-header")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val singleRowHeaderMaxHeight =
            (MarinerSpacing.minTouchTarget.value + MarinerSpacing.xs.value * 2f) * density
        assertTrue(
            "compact landscape header should be one unified row: $header",
            header.top >= statusBottom - 1f &&
                header.height <= singleRowHeaderMaxHeight + 1f
        )
        val artwork = composeRule.onAllNodesWithTag(
            "browse-entry-artwork",
            useUnmergedTree = true
        )[0]
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "first compact landscape poster artwork clipped by insets or rail: $artwork",
            artwork.left >= rail.right + 16f * density - 1f &&
                artwork.right <= root.right - 16f * density + 1f &&
                artwork.top >= statusBottom - 1f &&
                artwork.bottom <= navigationTop + 1f
        )
        val firstTitle = composeRule.onNodeWithText("Arrival")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val titleLineHeight = MarinerTypography.titleMedium.lineHeight.value * density
        assertTrue(
            "compact landscape first result title must be readable above the " +
                "navigation inset: title=$firstTitle navigationTop=$navigationTop",
            firstTitle.height >= titleLineHeight * 0.9f &&
                firstTitle.top >= statusBottom - 1f &&
                firstTitle.bottom <= navigationTop + 1f
        )
        val cards = composeRule.onAllNodesWithTag("browse-poster-card")
            .fetchSemanticsNodes()
            .take(4)
            .map { it.boundsInRoot }
        assertEquals(4, cards.size)
        assertEquals(cards[0].top, cards[1].top, 2f)
        assertTrue(
            "compact landscape should keep four dense poster columns: $cards",
            cards[0].left < cards[1].left &&
                cards[1].left < cards[2].left &&
                cards[2].left < cards[3].left
        )
        assertTrue(
            "compact landscape first selectable card must fit above the navigation inset: " +
                "${cards[0]} navigationTop=$navigationTop",
            cards[0].top >= statusBottom - 1f &&
                cards[0].bottom <= navigationTop + 1f
        )
        composeRule.onNodeWithText("Arrival").performClick()
        assertEquals(listOf("movie-1"), openedItems)
        composeRule.onAllNodesWithTag("browse-poster-card")[0].performClick()
        assertEquals(listOf("movie-1", "movie-1"), openedItems)
    }

    @Test
    @Config(qualifiers = "en-w600dp-h960dp")
    fun `tablet portrait uses rail and adaptive poster columns`() {
        setBrowseInShell(state = { browseState() })
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val rail = composeRule.onNodeWithTag("primary-navigation-rail")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithTag("primary-navigation-bottom").assertDoesNotExist()
        assertControlsAreTargets()
        val cards = composeRule.onAllNodesWithTag("browse-poster-card")
            .fetchSemanticsNodes()
            .take(4)
            .map { it.boundsInRoot }
        assertEquals(4, cards.size)
        assertEquals(cards[0].top, cards[1].top, 2f)
        assertTrue(
            "tablet portrait should show adaptive poster columns: $cards",
            cards[0].left < cards[1].left &&
                cards[1].left < cards[2].left &&
                cards[2].left < cards[3].left
        )
        cards.forEach { bounds ->
            assertTrue(
                "tablet poster card clipped by rail or insets: $bounds vs rail=$rail root=$root",
                bounds.left >= rail.right + 16f * density - 1f &&
                    bounds.right <= root.right - 16f * density + 1f &&
                    bounds.top >= root.top + 24f * density - 1f &&
                    bounds.bottom <= root.bottom - 24f * density + 1f
            )
        }
    }

    @Test
    @Config(qualifiers = "en-w960dp-h600dp")
    fun `wide tablet landscape keeps dense poster grid and list toggle reachable`() {
        var layout: DiscoveryLayout? = null
        setBrowseInShell(
            state = { browseState() },
            onLayoutChange = { layout = it }
        )
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val rail = composeRule.onNodeWithTag("primary-navigation-rail")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertControlsAreTargets()
        composeRule.onNodeWithContentDescription(context.getString(R.string.browse_listView))
            .performClick()
        assertEquals(DiscoveryLayout.List, layout)
        val cards = composeRule.onAllNodesWithTag("browse-poster-card")
            .fetchSemanticsNodes()
            .take(2)
            .map { it.boundsInRoot }
        assertEquals(2, cards.size)
        assertEquals(cards[0].top, cards[1].top, 2f)
        assertTrue(
            "wide tablet poster cards should be dense: $cards",
            cards[0].left < cards[1].left &&
                cards[0].width < root.width * 0.2f
        )
        cards.forEach { bounds ->
            assertTrue(
                "wide tablet poster clipped by rail or insets: $bounds vs rail=$rail root=$root",
                bounds.left >= rail.right + 24f * density - 1f &&
                    bounds.right <= root.right - 24f * density + 1f &&
                    bounds.top >= root.top + 24f * density - 1f &&
                    bounds.bottom <= root.bottom - 24f * density + 1f
            )
        }
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp", fontScale = 2f)
    fun `Arabic RTL at 200 percent text uses accessible horizontal cards and wrapped titles`() {
        val longTitle = "أفلام الميناء القديمة والقصص الطويلة جداً لعائلة البحارة"
        setBrowseInShell(
            state = {
                browseState(entries = populatedEntries(arabic = true, longTitle = longTitle))
            },
            rtl = true,
            fontScale = 2f
        )
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithTag("browse-poster-card").assertDoesNotExist()
        composeRule.onNodeWithContentDescription(context.getString(R.string.browse_filters))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithContentDescription(context.getString(R.string.browse_sort))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithContentDescription(context.getString(R.string.browse_gridView))
            .assertIsDisplayed()
            .assertIsSelected()
        composeRule.onNodeWithContentDescription(context.getString(R.string.browse_listView))
            .assertIsDisplayed()
        composeRule.onNodeWithTag("browse-refresh")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)

        val card = composeRule.onAllNodesWithTag("browse-accessible-card")[0]
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "large text browse cards should use one readable column: $card vs root=$root",
            card.width >= root.width * 0.8f &&
                card.left >= root.left + 16f * density - 1f &&
                card.right <= root.right - 16f * density + 1f
        )
        composeRule.onNodeWithTag("browse-grid")
            .performScrollToNode(hasText(longTitle))
        composeRule.waitForIdle()
        val title = composeRule.onNodeWithText(longTitle, useUnmergedTree = true)
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val lineHeight = MarinerTypography.titleMedium.lineHeight.value * density * 2f
        assertTrue(
            "Arabic long title should wrap at 200 percent text: $title",
            title.height >= lineHeight * 1.8f
        )
        assertTrue(
            "Arabic title clipped by its accessible card: $title vs card=$card",
            title.left >= card.left - 1f && title.right <= card.right + 1f
        )
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `layout toggle exposes mutually exclusive radio semantics and switches selection`() {
        var state by mutableStateOf(browseState())
        val changes = mutableListOf<DiscoveryLayout>()
        setBrowseInShell(
            state = { state },
            onLayoutChange = { layout ->
                changes += layout
                state = state.copy(query = state.query.copy(layout = layout))
            }
        )
        fun assertChoice(label: String, selected: Boolean) {
            composeRule.onNodeWithContentDescription(label)
                .assertIsDisplayed()
                .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
                .assertHasClickAction()
                .assert(
                    SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
                )
                .assert(
                    SemanticsMatcher.expectValue(SemanticsProperties.Selected, selected)
                )
        }
        val gridLabel = context.getString(R.string.browse_gridView)
        val listLabel = context.getString(R.string.browse_listView)
        assertChoice(gridLabel, selected = true)
        assertChoice(listLabel, selected = false)
        composeRule.onNodeWithContentDescription(listLabel).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(DiscoveryLayout.List), changes)
        assertChoice(gridLabel, selected = false)
        assertChoice(listLabel, selected = true)
        composeRule.onNodeWithContentDescription(gridLabel).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(DiscoveryLayout.List, DiscoveryLayout.Grid), changes)
        assertChoice(gridLabel, selected = true)
        assertChoice(listLabel, selected = false)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w360dp-h640dp", fontScale = 2f)
    fun `scrolled artwork cannot shrink platform layout targets at double size`() {
        val manager = shadowOf(context.getSystemService(AccessibilityManager::class.java))
        manager.setEnabled(true)
        manager.setEnabledAccessibilityServiceList(listOf(AccessibilityServiceInfo()))
        try {
            var host: View? = null
            setBrowseInShell(
                onHost = { host = it },
                state = { browseState(entries = populatedEntries(count = 24, arabic = true)) },
                rtl = true,
                fontScale = 2f
            )
            val grid = composeRule.onNodeWithTag("browse-grid")
            grid.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 32f * density) }
            composeRule.waitForIdle()
            val provider = requireNotNull(host?.accessibilityNodeProvider)
            for (id in listOf(R.string.browse_gridView, R.string.browse_listView)) {
                val label = context.getString(id)
                val node = composeRule.onNodeWithContentDescription(label).fetchSemanticsNode()
                val button = requireNotNull(provider.createAccessibilityNodeInfo(node.id))
                assertEquals(label, button.contentDescription)
                val bounds = android.graphics.Rect().also(button::getBoundsInScreen)
                assertTrue("clipped $label: $bounds", bounds.height() >= 48f * density - 1f)
            }
        } finally {
            manager.setEnabledAccessibilityServiceList(emptyList())
            manager.setEnabled(false)
        }
    }
}
