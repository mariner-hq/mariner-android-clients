package blue.mariner.mariner.downloads

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.design.MarinerTypography
import blue.mariner.mariner.navigation.DiscoveryNavigationState
import blue.mariner.mariner.navigation.DiscoveryShell
import blue.mariner.mariner.navigation.PrimaryDestination
import blue.mariner.mariner.visual.applyInsets
import org.junit.After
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
class DownloadsGeometryTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val density: Float = context.resources.displayMetrics.density

    @After
    fun reset() {
        MarinerThemeRuntime.reset()
    }

    private fun setDownloadsInShell(
        rtl: Boolean = false,
        fontScale: Float = 1f,
        content: @Composable () -> Unit
    ) {
        composeRule.setContent {
            val currentDensity = LocalDensity.current
            val body: @Composable () -> Unit = {
                MarinerTheme {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MarinerPalette.Background)
                    ) {
                        val screen: @Composable () -> Unit = {
                            DiscoveryShell(
                                state = DiscoveryNavigationState(
                                    selected = PrimaryDestination.Downloads
                                ),
                                onSelectTab = {}
                            ) {
                                content()
                            }
                        }
                        if (rtl) {
                            CompositionLocalProvider(
                                LocalLayoutDirection provides LayoutDirection.Rtl
                            ) {
                                screen()
                            }
                        } else {
                            screen()
                        }
                    }
                }
            }
            if (fontScale != 1f) {
                CompositionLocalProvider(
                    LocalDensity provides Density(
                        density = currentDensity.density,
                        fontScale = fontScale
                    )
                ) {
                    body()
                }
            } else {
                body()
            }
        }
        composeRule.waitForIdle()
        composeRule.applyInsets()
    }

    @Composable
    private fun TestDownloadsScreen(
        state: DownloadsUiState,
        onPlayLocal: (String) -> Unit = {},
        onCancel: (String) -> Unit = {},
        onRetryItem: (String) -> Unit = {},
        onDelete: (String) -> Unit = {}
    ) {
        DownloadsScreen(
            state = state,
            onBack = null,
            onRefresh = {},
            onRetry = {},
            onCancel = onCancel,
            onRetryItem = onRetryItem,
            onDelete = onDelete,
            onConfirmDelete = {},
            onDismissDelete = {},
            onPlayLocal = onPlayLocal,
            onDismissActionError = {}
        )
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `phone portrait keeps summary artwork progress and actions inside safe bounds`() {
        val played = mutableListOf<String>()
        val cancelled = mutableListOf<String>()
        setDownloadsInShell {
            TestDownloadsScreen(
                state = previewDownloadsMixedState(),
                onPlayLocal = { played += it },
                onCancel = { cancelled += it }
            )
        }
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
        val cancelDescription = context.getString(
            R.string.downloads_actionCancelSaveDescription,
            "Night Ferry Across the Harbor"
        )
        val cancel = composeRule.onNodeWithContentDescription(cancelDescription)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "cancel action should stay above the bottom navigation inset: $cancel vs $root",
            cancel.bottom <= root.bottom - 24f * density + 1f
        )
        composeRule.onNodeWithContentDescription(cancelDescription).performClick()
        assertEquals(listOf("downloading-1"), cancelled)

        val detailsDescription = context.getString(
            R.string.downloads_actionDetailsDescription,
            "Night Ferry Across the Harbor"
        )
        composeRule.onNodeWithContentDescription(detailsDescription)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)

        val playDescription = context.getString(
            R.string.downloads_actionPlayDescription,
            "Harbor Lights"
        )
        composeRule.onNodeWithTag("downloads-grid")
            .performScrollToNode(hasContentDescription(playDescription))
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(playDescription)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(listOf("ready-2"), played)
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
        val cancelled = mutableListOf<String>()
        setDownloadsInShell {
            TestDownloadsScreen(
                state = previewDownloadsMixedState(),
                onCancel = { cancelled += it }
            )
        }
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val statusBottom = root.top + 24f * density
        val navigationTop = root.bottom - 24f * density
        val rail = composeRule.onNodeWithTag("primary-navigation-rail")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithTag("primary-navigation-bottom").assertDoesNotExist()
        composeRule.onNodeWithTag("nav-tab-Downloads").assertIsSelected()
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
        composeRule.onNodeWithText("Night Ferry Across the Harbor").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.downloads_progressAccessibility, 62)
        ).assertIsDisplayed()
        val cancelDescription = context.getString(
            R.string.downloads_actionCancelSaveDescription,
            "Night Ferry Across the Harbor"
        )
        composeRule.onNodeWithTag("downloads-grid")
            .performScrollToNode(hasContentDescription(cancelDescription))
        composeRule.waitForIdle()
        val cancel = composeRule.onNodeWithContentDescription(cancelDescription)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "cancel action clipped by bottom inset: $cancel vs $navigationTop",
            cancel.bottom <= navigationTop + 1f
        )
        composeRule.onNodeWithContentDescription(cancelDescription).performClick()
        assertEquals(listOf("downloading-1"), cancelled)
    }

    @Test
    @Config(qualifiers = "en-w960dp-h600dp")
    fun `wide tablet uses rail and multi column cards inside safe bounds`() {
        val played = mutableListOf<String>()
        setDownloadsInShell {
            TestDownloadsScreen(
                state = previewDownloadsPopulatedState(),
                onPlayLocal = { played += it }
            )
        }
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val statusBottom = root.top + 24f * density
        val rail = composeRule.onNodeWithTag("primary-navigation-rail")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithTag("primary-navigation-bottom").assertDoesNotExist()
        composeRule.onNodeWithTag("nav-tab-Downloads").assertIsSelected()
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
        val playDescription = context.getString(
            R.string.downloads_actionPlayDescription,
            "Harbor Lights"
        )
        composeRule.onNodeWithContentDescription(playDescription)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(listOf("ready-0"), played)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp", fontScale = 2f)
    fun `arabic rtl large text wraps cards and stacks full width actions inside bounds`() {
        val title = "أفلام الميناء القديمة والقصص الطويلة جداً لعائلة البحارة"
        setDownloadsInShell(rtl = true, fontScale = 2f) {
            TestDownloadsScreen(state = previewDownloadsMixedState(arabic = true))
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
        val cancelDescription = context.getString(
            R.string.downloads_actionCancelSaveDescription,
            title
        )
        composeRule.onNodeWithTag("downloads-grid")
            .performScrollToNode(hasContentDescription(cancelDescription))
        composeRule.waitForIdle()
        val cancel = composeRule.onNodeWithContentDescription(cancelDescription)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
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
