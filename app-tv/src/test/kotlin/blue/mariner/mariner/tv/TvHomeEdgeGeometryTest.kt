package blue.mariner.mariner.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.tv.discovery.TvEntryKind
import blue.mariner.mariner.tv.home.TV_HOME_PLAY_TEST_TAG
import blue.mariner.mariner.tv.home.TvHomeCardUi
import blue.mariner.mariner.tv.home.TvHomeCardVisibleBounds
import blue.mariner.mariner.tv.home.TvHomeContentUi
import blue.mariner.mariner.tv.home.TvHomeRowClip
import blue.mariner.mariner.tv.home.TvHomeRowUi
import blue.mariner.mariner.tv.home.TvHomeSpotlightSource
import blue.mariner.mariner.tv.home.TvHomeSpotlightUi
import blue.mariner.mariner.tv.home.TvHomeState
import blue.mariner.mariner.tv.home.TvHomeUiState
import blue.mariner.mariner.tv.home.tvHomeCardVisibleBounds
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "ar-rEG-ldrtl-w962dp-h541dp-213dpi", fontScale = 1.5f)
class TvHomeEdgeGeometryTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @After
    fun reset() {
        MarinerThemeRuntime.reset()
    }

    private fun card(
        id: String,
        title: String,
        progress: Float? = null,
        metadata: String? = "2016"
    ) = TvHomeCardUi(
        id = id,
        title = title,
        kind = TvEntryKind.Item,
        subtitle = "2016",
        metadata = metadata,
        progress = progress,
        hasArtwork = false
    )

    private fun state(): TvHomeUiState = TvHomeUiState(
        displayName = "أليكس",
        state = TvHomeState.Loaded(
            TvHomeContentUi(
                spotlight = TvHomeSpotlightUi(
                    id = "item-2",
                    title = "The Silent Orbit",
                    kind = TvEntryKind.Item,
                    source = TvHomeSpotlightSource.ContinueWatching,
                    metadata = "2016",
                    progress = 0.17f,
                    remainingMinutes = 10,
                    playable = true,
                    hasArtwork = false
                ),
                rows = listOf(
                    TvHomeRowUi(
                        key = "featured",
                        title = context.getString(R.string.tvHome_featured),
                        cards = listOf(
                            card("f1", "Arrival"),
                            card("f2", "Missing Film"),
                            card("f3", "The Silent Orbit")
                        )
                    ),
                    TvHomeRowUi(
                        key = "continue",
                        title = context.getString(R.string.tvHome_continueWatching),
                        cards = listOf(
                            card(
                                "c1",
                                "The Last Lighthouse",
                                progress = 0.10f,
                                metadata = context.getString(R.string.tvHome_progress, 10)
                            ),
                            card(
                                "c2",
                                "The Glass Harbor",
                                progress = 0.33f,
                                metadata = context.getString(R.string.tvHome_progress, 33)
                            ),
                            card(
                                "c3",
                                "The Winter Signal",
                                progress = 0.07f,
                                metadata = context.getString(R.string.tvHome_progress, 7)
                            ),
                            card(
                                "c4",
                                "The Amber Coast",
                                progress = 0.05f,
                                metadata = context.getString(R.string.tvHome_progress, 5)
                            )
                        )
                    ),
                    TvHomeRowUi(
                        key = "up-next",
                        title = context.getString(R.string.tvHome_upNext),
                        cards = listOf(
                            card("u1", "The Long Meridian"),
                            card("u2", "The Second Sun"),
                            card("u3", "The Hidden Atlas")
                        )
                    ),
                    TvHomeRowUi(
                        key = "favorites",
                        title = context.getString(R.string.tvHome_favorites),
                        cards = listOf(
                            card("v1", "The Quiet Harbor"),
                            card("v2", "The Long Meridian"),
                            card("v3", "The Hidden Atlas"),
                            card("v4", "The Second Sun")
                        )
                    )
                ),
                hasLibraries = true
            )
        )
    )

    private fun setHome(
        direction: LayoutDirection = LayoutDirection.Rtl,
        onOpenItem: (String) -> Unit = {}
    ) {
        composeRule.setSettledHome {
            MarinerTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    CompositionLocalProvider(LocalLayoutDirection provides direction) {
                        HomeTestShell { HomeTestScreen(state(), onOpenItem) }
                    }
                }
            }
        }
    }

    private fun safeHorizontalRange(nodes: List<PlatformNodeFixture>): Pair<Int, Int> {
        val rootBounds =
            nodes.maxByOrNull { it.bounds.width().toLong() * it.bounds.height() }?.bounds
                ?: error("root bounds missing")
        val inset = (rootBounds.width() * 0.05f).toInt()
        return rootBounds.left + inset to rootBounds.right - inset
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w962dp-h546dp-213dpi", fontScale = 1.5f)
    fun `rtl 150 percent bottom peek keeps interactive target inside horizontal safe viewport`() {
        setHome()
        val nodes = platformNodes(composeRule.activity.window.decorView)
        val (safeLeft, safeRight) = safeHorizontalRange(nodes)
        assertEquals(64, safeLeft)
        assertEquals(1216, safeRight)
        val viewportBottom = nodes.maxOf { it.bounds.bottom }
        val peekLabel = context.getString(R.string.tvHome_openCard, "The Amber Coast")
        val labeledPeek = nodes.firstOrNull {
            it.contentDescription == peekLabel &&
                it.bounds.top < viewportBottom &&
                it.bounds.bottom >= viewportBottom
        } ?: error("peeking Amber Coast card must remain visible as a decorative peek")
        assertTrue(
            "peeking card must keep natural bottom artwork peek: $labeledPeek",
            labeledPeek.bounds.top < viewportBottom
        )
        assertEquals(
            "labeled peek card must be clipped at the horizontal safe edge: $labeledPeek",
            safeLeft,
            labeledPeek.bounds.left
        )
        val interactivePeek = nodes.filter { node ->
            (node.clickable || node.focusable) &&
                node.bounds.top < viewportBottom &&
                node.bounds.bottom >= viewportBottom &&
                node.bounds.intersect(labeledPeek.bounds)
        }
        assertTrue("peeking card must keep an interactive target", interactivePeek.isNotEmpty())
        interactivePeek.forEach { node ->
            assertEquals(
                "interactive peek target must match its labeled visible art: $node vs $labeledPeek",
                labeledPeek.bounds.left,
                node.bounds.left
            )
            assertEquals(
                "interactive peek target must match visible art width: $node vs $labeledPeek",
                labeledPeek.bounds.right,
                node.bounds.right
            )
            assertTrue("interactive peek target must be enabled: $node", node.enabled)
            assertFalse("unfocused peek must not steal focus: $node", node.focused)
        }
        nodes.filter { it.clickable || it.focusable }.forEach { node ->
            if (node.bounds.intersect(0, 0, 1280, viewportBottom)) {
                assertTrue(
                    "interactive bounds must not extend past horizontal safe left: $node",
                    node.bounds.left >= safeLeft - 1
                )
                assertTrue(
                    "interactive bounds must not extend past horizontal safe right: $node",
                    node.bounds.right <= safeRight + 1
                )
            }
        }
    }

    @Test
    fun `rtl 150 percent focused last progress card lands fully safe and activates`() {
        var opened: String? = null
        setHome(onOpenItem = { opened = it })
        composeRule.onNodeWithText(context.getString(R.string.tvHome_featured))
            .assertExists()
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsFocused()
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG)
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Arrival").assertIsFocused()
        composeRule.onNodeWithText("Arrival").performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("The Last Lighthouse").assertIsFocused()
        val openLabel = context.getString(R.string.tvHome_openCard, "The Amber Coast")
        val shelfNodes = platformNodes(composeRule.activity.window.decorView)
        val (shelfSafeLeft, _) = safeHorizontalRange(shelfNodes)
        val labeledPeek = shelfNodes.firstOrNull { it.contentDescription == openLabel }
            ?: error("horizontal Amber Coast peek must stay visible")
        val caption = composeRule.onNodeWithText("The Amber Coast", useUnmergedTree = true)
            .fetchSemanticsNode()
        assertTrue(caption.positionInRoot.x >= shelfSafeLeft - 1f)
        assertTrue(caption.size.width <= labeledPeek.bounds.width() + 1)
        val progress = composeRule.onNodeWithText(
            context.getString(R.string.tvHome_progress, 5),
            useUnmergedTree = true
        ).fetchSemanticsNode()
        assertTrue(
            "Progress text starts outside visible artwork: ${progress.positionInRoot}",
            progress.positionInRoot.x >= labeledPeek.bounds.left - 1f
        )
        assertTrue(
            progress.positionInRoot.x + progress.size.width <= labeledPeek.bounds.right + 1f
        )
        assertEquals(
            "horizontal shelf peek must clip its labeled art at the safe edge: $labeledPeek",
            shelfSafeLeft,
            labeledPeek.bounds.left
        )
        val peekTargets = shelfNodes.filter { node ->
            (node.clickable || node.focusable) && node.bounds.intersect(labeledPeek.bounds)
        }
        assertTrue(
            "horizontal shelf peek must keep an interactive target",
            peekTargets.isNotEmpty()
        )
        peekTargets.forEach { node ->
            assertEquals(
                "horizontal peek target must match visible art: $node vs $labeledPeek",
                labeledPeek.bounds,
                node.bounds
            )
            assertTrue("horizontal peek target must remain enabled: $node", node.enabled)
        }
        listOf("The Last Lighthouse", "The Glass Harbor", "The Winter Signal").forEach { title ->
            composeRule.onNodeWithText(title).performKeyInput { pressKey(Key.DirectionLeft) }
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithText("The Amber Coast").assertIsFocused()
        val nodes = platformNodes(composeRule.activity.window.decorView)
        val firstLabel = context.getString(R.string.tvHome_openCard, "The Last Lighthouse")
        val firstCard = nodes.first { it.contentDescription == firstLabel }
        val year = composeRule.onNode(
            hasText("2016") and hasAnyAncestor(hasContentDescription(firstLabel)),
            useUnmergedTree = true
        ).fetchSemanticsNode()
        assertTrue(
            "Year must stay within the visible part of $firstCard",
            year.positionInRoot.x + year.size.width <= firstCard.bounds.right + 1f
        )
        val (safeLeft, safeRight) = safeHorizontalRange(nodes)
        val focused = nodes.filter { it.focused && (it.clickable || it.focusable) }
        assertTrue("focused last card must expose one focused action", focused.isNotEmpty())
        focused.forEach { node ->
            assertTrue(
                "focused last card must land within horizontal safe bounds: $node",
                node.bounds.left >= safeLeft - 1 && node.bounds.right <= safeRight + 1
            )
            assertTrue(
                "focused last card must remain fully visible vertically: $node",
                node.bounds.top >= 0 && node.bounds.bottom <= 720
            )
            assertTrue("focused last card action must stay enabled: $node", node.enabled)
        }
        val labeled = nodes.firstOrNull { it.contentDescription == openLabel }
            ?: error("focused last card label missing")
        assertTrue(
            "focused last card label and target must match horizontally: " +
                "label=$labeled focused=$focused",
            focused.all {
                it.bounds.left == labeled.bounds.left &&
                    it.bounds.right == labeled.bounds.right
            }
        )
        composeRule.onNodeWithContentDescription(openLabel).performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        composeRule.waitForIdle()
        assertEquals("c4", opened)
    }

    @Test
    @Config(qualifiers = "en-w920dp-h541dp-213dpi")
    fun `scrolling to the last card keeps the leading year inside the shelf`() {
        setHome(LayoutDirection.Ltr)
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG)
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithText("Arrival").performKeyInput { pressKey(Key.DirectionDown) }
        listOf("The Last Lighthouse", "The Glass Harbor", "The Winter Signal").forEach { title ->
            composeRule.onNodeWithText(title).performKeyInput { pressKey(Key.DirectionRight) }
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithText("The Amber Coast").assertIsFocused()
        val firstLabel = context.getString(R.string.tvHome_openCard, "The Last Lighthouse")
        val firstCard = composeRule.onNodeWithContentDescription(firstLabel).fetchSemanticsNode()
        val year = composeRule.onNode(
            hasText("2016") and hasAnyAncestor(hasContentDescription(firstLabel)),
            useUnmergedTree = true
        ).fetchSemanticsNode()
        assertTrue(
            "Year at ${year.positionInRoot.x} crosses shelf edge ${firstCard.boundsInRoot.left}",
            year.positionInRoot.x >= firstCard.boundsInRoot.left
        )
    }

    @Test
    fun `visible card bounds preserve full cards and clip both horizontal overflow sides`() {
        val clip = TvHomeRowClip(leftPx = 64, rightPx = 1099)
        assertEquals(
            "full card keeps its complete bounds",
            TvHomeCardVisibleBounds(startPx = 0, widthPx = 245),
            tvHomeCardVisibleBounds(300, 245, clip)
        )
        assertEquals(
            "card peeking from the left safe edge clips its interactive start",
            TvHomeCardVisibleBounds(startPx = 25, widthPx = 220),
            tvHomeCardVisibleBounds(39, 245, clip)
        )
        assertEquals(
            "card peeking from the right safe edge clips its interactive end",
            TvHomeCardVisibleBounds(startPx = 0, widthPx = 123),
            tvHomeCardVisibleBounds(976, 245, TvHomeRowClip(64, 1099))
        )
        assertEquals(
            "fully offscreen left card keeps visual alignment with an empty target",
            TvHomeCardVisibleBounds(startPx = 245, widthPx = 0),
            tvHomeCardVisibleBounds(0, 245, TvHomeRowClip(300, 800))
        )
        assertEquals(
            "fully offscreen right card keeps visual alignment with an empty target",
            TvHomeCardVisibleBounds(startPx = 0, widthPx = 0),
            tvHomeCardVisibleBounds(900, 245, TvHomeRowClip(64, 800))
        )
    }
}
