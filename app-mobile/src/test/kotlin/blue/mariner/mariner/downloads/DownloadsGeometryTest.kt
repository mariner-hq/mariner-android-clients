package blue.mariner.mariner.downloads

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.LayoutDirection
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerTypography
import blue.mariner.mariner.navigation.DiscoveryNavigationState
import blue.mariner.mariner.navigation.DiscoveryShell
import blue.mariner.mariner.navigation.PrimaryDestination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
internal class DownloadsGeometryTest : DownloadsShellFixture() {
    private val recorder = DownloadsScreenRecorder()

    private fun setDownloadsInShell(
        rtl: Boolean = false,
        fontScale: Float = 1f,
        state: @Composable () -> DownloadsUiState
    ) {
        setShell {
            WithFontScale(fontScale) {
                MarinerTheme {
                    Box(Modifier.fillMaxSize().background(MarinerPalette.Background)) {
                        val content: @Composable () -> Unit = {
                            DiscoveryShell(
                                state = DiscoveryNavigationState(
                                    selected = PrimaryDestination.Downloads
                                ),
                                onSelectTab = {}
                            ) {
                                recorder.Screen(state())
                            }
                        }
                        if (rtl) {
                            CompositionLocalProvider(
                                LocalLayoutDirection provides LayoutDirection.Rtl,
                                content = content
                            )
                        } else {
                            content()
                        }
                    }
                }
            }
        }
    }

    private fun scrollToAction(description: String) {
        composeRule.onNodeWithTag("downloads-grid")
            .performScrollToNode(hasContentDescription(description))
        composeRule.waitForIdle()
    }

    private fun action(description: String) = composeRule.onNodeWithContentDescription(description)
        .assertIsDisplayed()
        .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)

    private fun assertRail(): Rect {
        val rail = composeRule.onNodeWithTag("primary-navigation-rail")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithTag("primary-navigation-bottom").assertDoesNotExist()
        composeRule.onNodeWithTag("nav-tab-Downloads").assertIsSelected()
        return rail
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `phone portrait keeps summary artwork progress and actions inside safe bounds`() {
        setDownloadsInShell { previewDownloadsMixedState() }
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val statusBottom = root.top + 24f * density
        val summary = composeRule.onNode(
            hasText(context.getString(R.string.downloads_summaryFormat, 1, 6)) and
                SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
        ).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(
            "summary outside safe horizontal bounds: $summary vs $root",
            summary.left >= root.left + 16f * density - 1f &&
                summary.right <= root.right - 16f * density + 1f &&
                summary.top >= statusBottom - 1f
        )
        val cards = composeRule.onAllNodesWithTag("download-item-card")
            .fetchSemanticsNodes()
            .map { it.boundsInRoot }
        assertTrue("expected composed download cards", cards.isNotEmpty())
        val first = cards.first()
        assertTrue(
            "first card clipped by viewport: $first vs root=$root",
            first.left >= root.left + 16f * density - 1f &&
                first.right <= root.right - 16f * density + 1f &&
                first.top >= statusBottom - 1f &&
                first.bottom <= root.bottom - 24f * density + 1f
        )
        val tile = composeRule.onAllNodesWithTag("download-artwork-tile")[0]
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "artwork tile should anchor the row as a portrait poster: $tile",
            tile.left >= first.left - 1f &&
                tile.right <= first.right + 1f &&
                tile.height > tile.width
        )
        assertHasPlaceholder(context.getString(R.string.home_noPosterDescription))
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.downloads_progressAccessibility, 62)
        ).assertIsDisplayed()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
        val cancelDescription = cancelSaveDescription(ferryTitle)
        val cancel = action(cancelDescription)
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "cancel action should stay above the bottom navigation inset: $cancel vs $root",
            cancel.bottom <= root.bottom - 24f * density + 1f
        )
        composeRule.onNodeWithContentDescription(cancelDescription).performClick()
        assertEquals(listOf("downloading-1"), recorder.cancelled)

        action(detailsDescription(ferryTitle))

        val play = playDescription(harborTitle)
        scrollToAction(play)
        action(play).performClick()
        assertEquals(listOf("ready-2"), recorder.played)
    }

    private fun assertHasPlaceholder(description: String) {
        val nodes = composeRule.onAllNodes(
            hasContentDescription(description)
        ).fetchSemanticsNodes()
        assertTrue("expected Port Light artwork placeholder", nodes.isNotEmpty())
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `compact landscape with insets keeps first card and actions reachable above rail inset`() {
        setDownloadsInShell { previewDownloadsMixedState() }
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val statusBottom = root.top + 24f * density
        val navigationTop = root.bottom - 24f * density
        val rail = assertRail()
        composeRule.onNode(
            hasText(context.getString(R.string.downloads_title)) and
                SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
        ).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.downloads_refresh))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText(context.getString(R.string.downloads_summaryFormat, 1, 6))
            .assertIsDisplayed()
        val first = composeRule.onAllNodesWithTag("download-item-card")[0]
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "first card clipped by rail, status or navigation insets: $first vs root=$root rail=$rail",
            first.left >= rail.right + 16f * density - 1f &&
                first.right <= root.right - 16f * density + 1f &&
                first.top >= statusBottom - 1f
        )
        composeRule.onNodeWithText(ferryTitle).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.downloads_progressAccessibility, 62)
        ).assertIsDisplayed()
        val cancelDescription = cancelSaveDescription(ferryTitle)
        scrollToAction(cancelDescription)
        val cancel = action(cancelDescription)
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "cancel action clipped by bottom inset: $cancel vs $navigationTop",
            cancel.bottom <= navigationTop + 1f
        )
        composeRule.onNodeWithContentDescription(cancelDescription).performClick()
        assertEquals(listOf("downloading-1"), recorder.cancelled)
    }

    @Test
    @Config(qualifiers = "en-w960dp-h600dp")
    fun `wide tablet uses rail and multi column cards inside safe bounds`() {
        setDownloadsInShell { previewDownloadsPopulatedState() }
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val statusBottom = root.top + 24f * density
        val rail = assertRail()
        composeRule.onNodeWithText(context.getString(R.string.downloads_summaryFormat, 4, 4))
            .assertIsDisplayed()
        val cards = composeRule.onAllNodesWithTag("download-item-card")
            .fetchSemanticsNodes()
            .take(2)
            .map { it.boundsInRoot }
        assertEquals(2, cards.size)
        assertEquals(cards[0].top, cards[1].top, 2f)
        assertTrue(
            "wide tablet cards should form multiple columns: $cards",
            cards[0].left < cards[1].left && cards[0].width < root.width * 0.5f
        )
        cards.forEach { bounds ->
            assertTrue(
                "tablet card clipped by rail or insets: $bounds vs rail=$rail root=$root",
                bounds.left >= rail.right - 1f &&
                    bounds.right <= root.right - 24f * density + 1f &&
                    bounds.top >= statusBottom - 1f &&
                    bounds.bottom <= root.bottom - 24f * density + 1f
            )
        }
        action(playDescription(harborTitle)).performClick()
        assertEquals(listOf("ready-0"), recorder.played)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp", fontScale = 2f)
    fun `arabic rtl large text wraps cards and stacks full width actions inside bounds`() {
        val title = "أفلام الميناء القديمة والقصص الطويلة جداً لعائلة البحارة"
        setDownloadsInShell(rtl = true, fontScale = 2f) {
            previewDownloadsMixedState(arabic = true)
        }
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val statusBottom = root.top + 24f * density
        val summary = composeRule.onNodeWithTag("downloads-summary")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Arabic summary clipped: $summary vs $root",
            summary.left >= root.left - 1f && summary.right <= root.right + 1f
        )
        val card = composeRule.onAllNodesWithTag("download-item-card")[0]
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "large text card should use one readable column: $card vs root=$root",
            card.left >= root.left + 16f * density - 1f &&
                card.right <= root.right - 16f * density + 1f &&
                card.top >= statusBottom - 1f &&
                card.width >= root.width * 0.8f
        )
        val titleNode = composeRule.onNodeWithText(title, useUnmergedTree = true)
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val lineHeight = MarinerTypography.titleLarge.lineHeight.value * density * 2f
        assertTrue(
            "Arabic title should wrap: $titleNode",
            titleNode.height >= lineHeight * 1.8f
        )
        assertTrue(
            "Arabic title clipped by card: $titleNode vs card=$card",
            titleNode.left >= card.left - 1f &&
                titleNode.right <= card.right + 1f &&
                titleNode.bottom <= card.bottom + 1f
        )
        val cancelDescription = cancelSaveDescription(title)
        scrollToAction(cancelDescription)
        val cancel = action(cancelDescription)
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Arabic large text action should stay an unclipped pill inside the card: " +
                "cancel=$cancel card=$card",
            cancel.left >= card.left - 1f &&
                cancel.right <= card.right + 1f &&
                cancel.width >= MarinerSpacing.minTouchTarget.value * density - 1f &&
                cancel.width < card.width &&
                cancel.height >= MarinerSpacing.minTouchTarget.value * density - 1f
        )
    }
}
