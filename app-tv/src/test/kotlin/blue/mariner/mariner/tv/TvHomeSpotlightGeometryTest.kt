package blue.mariner.mariner.tv

import android.content.Context
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.design.MarinerTvSpacing
import blue.mariner.mariner.tv.discovery.TvEntryKind
import blue.mariner.mariner.tv.home.TV_HOME_DETAILS_TEST_TAG
import blue.mariner.mariner.tv.home.TV_HOME_HERO_TEST_TAG
import blue.mariner.mariner.tv.home.TV_HOME_PLAY_TEST_TAG
import blue.mariner.mariner.tv.home.TV_HOME_SIGNED_IN_TEST_TAG
import blue.mariner.mariner.tv.home.TV_HOME_SOURCE_TEST_TAG
import blue.mariner.mariner.tv.home.TvHomeCardUi
import blue.mariner.mariner.tv.home.TvHomeContentUi
import blue.mariner.mariner.tv.home.TvHomeLayoutMetrics
import blue.mariner.mariner.tv.home.TvHomeRowUi
import blue.mariner.mariner.tv.home.TvHomeScreen
import blue.mariner.mariner.tv.home.TvHomeSpotlightSource
import blue.mariner.mariner.tv.home.TvHomeSpotlightUi
import blue.mariner.mariner.tv.home.TvHomeState
import blue.mariner.mariner.tv.home.TvHomeUiState
import blue.mariner.mariner.tv.navigation.TvNavigationShell
import blue.mariner.mariner.tv.navigation.TvPrimaryDestination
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

/**
 * Mirrors the TV platform's 30% bring-into-view pivot. Home provides its own
 * minimal spec so the outer platform pivot can never scroll the hero away.
 */
private object TestTvPivotBringIntoViewSpec : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val itemSize = kotlin.math.abs(size)
        val pivot = if (itemSize <= containerSize && containerSize * 0.7f >= itemSize) {
            containerSize * 0.7f
        } else {
            containerSize * 0.3f
        }
        return offset - pivot
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w962dp-h541dp-213dpi")
class TvHomeSpotlightGeometryTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @After
    fun reset() {
        MarinerThemeRuntime.reset()
    }

    private fun card(id: String, title: String) = TvHomeCardUi(
        id = id,
        title = title,
        kind = TvEntryKind.Item,
        subtitle = "2024",
        metadata = "1h 52m",
        hasArtwork = false
    )

    private fun state(
        title: String = "The Long Crossing",
        metadata: String = "Harbor Lights, Season 2, Episode 3",
        withArtwork: Boolean = true
    ) = TvHomeUiState(
        displayName = "Alex",
        state = TvHomeState.Loaded(
            TvHomeContentUi(
                spotlight = TvHomeSpotlightUi(
                    id = "item-c1",
                    title = title,
                    kind = TvEntryKind.Item,
                    source = TvHomeSpotlightSource.ContinueWatching,
                    metadata = metadata,
                    progress = 0.42f,
                    remainingMinutes = 35,
                    playable = true,
                    hasArtwork = withArtwork,
                    posterPath = if (withArtwork) "/preview/poster-harbor.png" else null,
                    backdropPath = if (withArtwork) "/preview/backdrop-harbor.png" else null
                ),
                rows = listOf(
                    TvHomeRowUi(
                        key = "featured",
                        title = "Featured",
                        cards = listOf(
                            card("f1", "Amber Coast"),
                            card("f2", "Night Signal"),
                            card("f3", "Harbor Chronicles")
                        )
                    ),
                    TvHomeRowUi(
                        key = "continue",
                        title = context.getString(R.string.tvHome_continueWatching),
                        cards = listOf(card("c1", "The Last Lighthouse"))
                    )
                ),
                hasLibraries = true
            )
        )
    )

    private fun setHome(state: TvHomeUiState, rtl: Boolean = false) {
        composeRule.setContent {
            CompositionLocalProvider(
                LocalBringIntoViewSpec provides TestTvPivotBringIntoViewSpec
            ) {
                MarinerTheme {
                    TvNavigationShell(
                        selected = TvPrimaryDestination.Home,
                        showRail = true,
                        onSelectTab = {}
                    ) {
                        if (rtl) {
                            CompositionLocalProvider(
                                LocalLayoutDirection provides LayoutDirection.Rtl
                            ) {
                                TvHomeScreen(
                                    state = state,
                                    onRetry = {},
                                    onRefresh = {},
                                    onOpenItem = {},
                                    onOpenShow = {}
                                )
                            }
                        } else {
                            TvHomeScreen(
                                state = state,
                                onRetry = {},
                                onRefresh = {},
                                onOpenItem = {},
                                onOpenShow = {}
                            )
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(1500)
        composeRule.waitForIdle()
    }

    private data class SafeCrop(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float
    )

    private fun fivePercentSafeCrop(root: DpRect): SafeCrop {
        val insetX = (root.right.value - root.left.value) * 0.05f
        val insetY = (root.bottom.value - root.top.value) * 0.05f
        return SafeCrop(
            left = root.left.value + insetX,
            top = root.top.value + insetY,
            right = root.right.value - insetX,
            bottom = root.bottom.value - insetY
        )
    }

    private fun assertInsideHorizontalSafe(name: String, bounds: DpRect, safe: SafeCrop) {
        assertTrue(
            "$name left must stay inside 5% safe edge: bounds=$bounds safe=$safe",
            bounds.left.value >= safe.left - 1f
        )
        assertTrue(
            "$name right must stay inside 5% safe edge: bounds=$bounds safe=$safe",
            bounds.right.value <= safe.right + 1f
        )
    }

    private fun assertInsideSafe(name: String, bounds: DpRect, safe: SafeCrop) {
        assertTrue(
            "$name must stay inside 5% safe crop: bounds=$bounds safe=$safe",
            bounds.left.value >= safe.left - 1f &&
                bounds.top.value >= safe.top - 1f &&
                bounds.right.value <= safe.right + 1f &&
                bounds.bottom.value <= safe.bottom + 1f
        )
    }

    private fun textLayoutOf(text: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithText(text, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { layout ->
                layout(results)
            }
        assertEquals("expected one text layout for '$text'", 1, results.size)
        return results.single()
    }

    private fun pressKeyOnTag(tag: String, key: Key) {
        composeRule.onNodeWithTag(tag).performKeyInput { pressKey(key) }
        composeRule.waitForIdle()
    }

    private fun assertNoClippedHeadingAtBottom(label: String) {
        val rootHeight = composeRule.onRoot().fetchSemanticsNode().size.height
        composeRule.onAllNodesWithText(label, useUnmergedTree = true)
            .fetchSemanticsNodes()
            .filter { it.boundsInRoot.width > 0f && it.boundsInRoot.height > 0f }
            .forEach { node ->
                val bounds = node.boundsInRoot
                assertTrue(
                    "heading '$label' must not start above the screen: $bounds",
                    bounds.top >= 0f
                )
                assertTrue(
                    "heading '$label' must never be an orphan sliver at the bottom: " +
                        "$bounds root=$rootHeight",
                    bounds.bottom <= rootHeight - 0.5f
                )
            }
    }

    private fun assertHeroChromeAndActionsInsideSafe(safe: SafeCrop) {
        val signedIn = composeRule.onNodeWithTag(TV_HOME_SIGNED_IN_TEST_TAG)
            .getUnclippedBoundsInRoot()
        val refresh = composeRule.onNodeWithText(context.getString(R.string.tvCommon_refresh))
            .getUnclippedBoundsInRoot()
        val source = composeRule.onNodeWithTag(TV_HOME_SOURCE_TEST_TAG)
            .getUnclippedBoundsInRoot()
        val play = composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG)
            .getUnclippedBoundsInRoot()
        val details = composeRule.onNodeWithTag(TV_HOME_DETAILS_TEST_TAG)
            .getUnclippedBoundsInRoot()
        assertInsideSafe("signed in label", signedIn, safe)
        assertInsideSafe("Refresh action", refresh, safe)
        assertTrue(
            "Refresh action must keep a 48dp target",
            refresh.bottom - refresh.top >= 47.5.dp
        )
        assertInsideSafe("hero source", source, safe)
        assertInsideSafe("hero play", play, safe)
        assertInsideSafe("hero details", details, safe)
        assertTrue("hero play must keep a 48dp target", play.bottom - play.top >= 47.5.dp)
    }

    private fun assertFirstShelfInsideSafe(safe: SafeCrop, title: String = "Featured"): DpRect {
        val shelfTitle = composeRule.onNodeWithText(title)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertInsideSafe("shelf title", shelfTitle, safe)
        val cards = listOf("Amber Coast", "Night Signal", "Harbor Chronicles")
            .map { title ->
                composeRule.onNodeWithText(title)
                    .assertIsDisplayed()
                    .getUnclippedBoundsInRoot()
            }
        cards.forEachIndexed { index, bounds ->
            assertInsideSafe("first shelf card $index", bounds, safe)
        }
        return cards.first()
    }

    @Test
    fun `1280x720 settled hero keeps chrome actions and first shelf safe`() {
        setHome(state())
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        assertEquals(961.5f, (root.right - root.left).value, 1f)
        assertEquals(540.8f, (root.bottom - root.top).value, 1f)
        val safe = fivePercentSafeCrop(root)

        val heroTitle = composeRule.onNodeWithText("The Long Crossing")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val metadata = composeRule.onNodeWithText("Harbor Lights, Season 2, Episode 3")
            .getUnclippedBoundsInRoot()
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG)
            .assertIsDisplayed()
            .assertIsFocused()
        composeRule.onNodeWithTag(TV_HOME_DETAILS_TEST_TAG).assertIsDisplayed()

        assertInsideSafe("hero title", heroTitle, safe)
        assertInsideSafe("hero metadata", metadata, safe)
        assertHeroChromeAndActionsInsideSafe(safe)
        assertFirstShelfInsideSafe(safe)
        assertNoClippedHeadingAtBottom(context.getString(R.string.tvHome_continueWatching))
    }

    @Test
    fun `first shelf focus keeps hero stable and Up restores hero safe frame`() {
        setHome(state())
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val safe = fivePercentSafeCrop(root)
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG)
            .assertIsFocused()
        val initialTitle = composeRule.onNodeWithText("The Long Crossing")
            .getUnclippedBoundsInRoot()
        val initialMetadata = composeRule.onNodeWithText("Harbor Lights, Season 2, Episode 3")
            .getUnclippedBoundsInRoot()

        pressKeyOnTag(TV_HOME_PLAY_TEST_TAG, Key.DirectionDown)
        composeRule.onNodeWithText("Amber Coast").assertIsFocused().assertIsDisplayed()
        assertInsideSafe(
            "focused first card",
            composeRule.onNodeWithText("Amber Coast").getUnclippedBoundsInRoot(),
            safe
        )
        assertEquals(
            "focusing the first shelf must not scroll the hero title away",
            initialTitle,
            composeRule.onNodeWithText("The Long Crossing").getUnclippedBoundsInRoot()
        )
        assertEquals(
            "focusing the first shelf must not scroll hero metadata away",
            initialMetadata,
            composeRule.onNodeWithText("Harbor Lights, Season 2, Episode 3")
                .getUnclippedBoundsInRoot()
        )
        assertHeroChromeAndActionsInsideSafe(safe)

        composeRule.onNodeWithText("Amber Coast").performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsFocused()
        assertHeroChromeAndActionsInsideSafe(safe)
        assertInsideSafe(
            "hero title after return",
            composeRule.onNodeWithText("The Long Crossing").getUnclippedBoundsInRoot(),
            safe
        )
        assertFirstShelfInsideSafe(safe)
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp")
    fun `compact 960x540 settled home keeps chrome and first shelf inside safe edges`() {
        setHome(state())
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val safe = fivePercentSafeCrop(root)
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsFocused().assertIsDisplayed()
        assertHeroChromeAndActionsInsideSafe(safe)
        assertInsideSafe(
            "compact hero title",
            composeRule.onNodeWithText("The Long Crossing").getUnclippedBoundsInRoot(),
            safe
        )
        assertFirstShelfInsideSafe(safe)
        assertNoClippedHeadingAtBottom(context.getString(R.string.tvHome_continueWatching))
    }

    @Test
    @Config(qualifiers = "w962dp-h541dp-213dpi", fontScale = 1.5f)
    fun `ltr 150 percent settled home keeps chrome actions and first shelf safe`() {
        setHome(state(title = "The Long Crossing"))
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val safe = fivePercentSafeCrop(root)
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsFocused().assertIsDisplayed()
        assertHeroChromeAndActionsInsideSafe(safe)
        assertInsideSafe(
            "LTR 150% hero title",
            composeRule.onNodeWithText("The Long Crossing").getUnclippedBoundsInRoot(),
            safe
        )
        assertFirstShelfInsideSafe(safe)
        assertNoClippedHeadingAtBottom(context.getString(R.string.tvHome_continueWatching))
    }

    @Test
    @Config(
        qualifiers = "ar-rEG-ldrtl-w962dp-h541dp-213dpi",
        fontScale = 1.5f
    )
    fun `rtl 150 percent settled home keeps chrome first shelf and no orphan heading`() {
        setHome(state(title = "The Silent Orbit"), rtl = true)
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        assertEquals(961.5f, (root.right - root.left).value, 1f)
        assertEquals(540.8f, (root.bottom - root.top).value, 1f)
        val safe = fivePercentSafeCrop(root)
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsFocused().assertIsDisplayed()
        val source = composeRule.onNodeWithTag(TV_HOME_SOURCE_TEST_TAG)
            .getUnclippedBoundsInRoot()
        assertEquals(
            "RTL source must be localized",
            context.getString(R.string.tvHome_continueWatching),
            composeRule.onNodeWithTag(TV_HOME_SOURCE_TEST_TAG)
                .fetchSemanticsNode()
                .config[SemanticsProperties.Text]
                .single()
                .text
        )
        assertInsideHorizontalSafe("RTL source", source, safe)
        assertInsideSafe(
            "RTL hero title",
            composeRule.onNodeWithText("The Silent Orbit")
                .getUnclippedBoundsInRoot(),
            safe
        )
        assertInsideSafe(
            "RTL metadata",
            composeRule.onNodeWithText("Harbor Lights, Season 2, Episode 3")
                .getUnclippedBoundsInRoot(),
            safe
        )
        assertHeroChromeAndActionsInsideSafe(safe)
        assertFirstShelfInsideSafe(safe)
        assertNoClippedHeadingAtBottom(context.getString(R.string.tvHome_continueWatching))
    }

    @Test
    @Config(
        qualifiers = "ar-rEG-ldrtl-w962dp-h541dp-213dpi",
        fontScale = 1.5f
    )
    fun `rtl 150 percent long title bounded with full semantics and first shelf`() {
        val arabicTitle = "العبور الطويل إلى الحاجز الخارجي"
        setHome(
            state(title = arabicTitle, metadata = "2016"),
            rtl = true
        )
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val safe = fivePercentSafeCrop(root)
        val title = composeRule.onNodeWithText(arabicTitle)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val titleLayout = textLayoutOf(arabicTitle)
        assertTrue(
            "RTL 150% long title must be bounded to one readable line",
            titleLayout.lineCount == 1
        )
        assertInsideSafe("RTL 150% long title", title, safe)
        assertHeroChromeAndActionsInsideSafe(safe)
        assertFirstShelfInsideSafe(safe)
        composeRule.onNodeWithText(arabicTitle).fetchSemanticsNode().config[
            SemanticsProperties.Text
        ].let { texts ->
            assertTrue(
                "full long title semantics must remain available",
                texts.any {
                    it.text ==
                        arabicTitle
                }
            )
        }
        assertNoClippedHeadingAtBottom(context.getString(R.string.tvHome_continueWatching))
    }

    @Test
    fun `long hero title is bounded with full semantics and first shelf stays inside safe`() {
        val longTitle = "Arrival at the Harbor Lantern Arrival at the Harbor Lantern " +
            "Before the Last Fog Closes the Channel"
        setHome(state(title = longTitle, metadata = "2016"))
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val safe = fivePercentSafeCrop(root)
        val title = composeRule.onNodeWithText(longTitle)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val hero = composeRule.onNodeWithTag(TV_HOME_HERO_TEST_TAG).getUnclippedBoundsInRoot()
        val titleLayout = textLayoutOf(longTitle)
        assertTrue(
            "long title must wrap to at most two lines: lineCount=${titleLayout.lineCount}",
            titleLayout.lineCount in 1..2
        )
        assertFalse("long title must not overflow width", titleLayout.didOverflowWidth)
        assertInsideHorizontalSafe("long title", title, safe)
        assertInsideSafe("long title", title, safe)
        assertTrue("title must stay inside hero", title.bottom.value <= hero.bottom.value + 1f)
        assertHeroChromeAndActionsInsideSafe(safe)
        assertFirstShelfInsideSafe(safe)
        composeRule.onNodeWithText(longTitle).fetchSemanticsNode().config[
            SemanticsProperties.Text
        ].let { texts ->
            assertTrue(
                "full long title semantics must remain available",
                texts.any {
                    it.text ==
                        longTitle
                }
            )
        }
    }

    @Test
    @Config(qualifiers = "w962dp-h541dp-213dpi", fontScale = 1.5f)
    fun `large text long title stays bounded with full semantics and first shelf inside safe`() {
        val longTitle = "Arrival at the Harbor Lantern Arrival at the Harbor Lantern " +
            "Before the Last Fog Closes the Channel"
        setHome(state(title = longTitle, metadata = "2016"))
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val safe = fivePercentSafeCrop(root)
        val title = composeRule.onNodeWithText(longTitle)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val titleLayout = textLayoutOf(longTitle)
        assertTrue("large text long title must stay bounded", titleLayout.lineCount == 1)
        assertTrue(
            "large text long title must ellipsize within its line",
            titleLayout.isLineEllipsized(0)
        )
        assertInsideSafe("large text long title", title, safe)
        assertHeroChromeAndActionsInsideSafe(safe)
        assertFirstShelfInsideSafe(safe)
        composeRule.onNodeWithText(longTitle).fetchSemanticsNode().config[
            SemanticsProperties.Text
        ].let { texts ->
            assertTrue(
                "full long title semantics must remain available",
                texts.any {
                    it.text ==
                        longTitle
                }
            )
        }
    }

    @Test
    fun `missing artwork hero keeps placeholder semantics and hero actions usable`() {
        setHome(state(withArtwork = false))
        val noArtwork = context.getString(R.string.tvCommon_noArtwork)
        val hero = composeRule.onNodeWithTag(TV_HOME_HERO_TEST_TAG)
            .assertIsDisplayed()
        hero.assertExists()
        assertTrue(
            composeRule.onAllNodesWithContentDescription(noArtwork)
                .fetchSemanticsNodes().isNotEmpty()
        )
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsFocused().assertIsDisplayed()
        composeRule.onNodeWithTag(TV_HOME_DETAILS_TEST_TAG).assertIsDisplayed()
    }

    @Test
    fun `layout metrics use compact standard and dedicated large text tiers`() {
        val compact = TvHomeLayoutMetrics.resolve(540.dp, 1f)
        val largeText = TvHomeLayoutMetrics.resolve(540.dp, 1.5f)
        val standard = TvHomeLayoutMetrics.resolve(720.dp, 1f)
        assertEquals(MarinerTvSpacing.Compact, compact.spacing)
        assertEquals(MarinerTvSpacing.LargeText, largeText.spacing)
        assertEquals(MarinerTvSpacing.Standard, standard.spacing)
        assertTrue(largeText.spacing.shelfCardWidth >= compact.spacing.shelfCardWidth)
        assertEquals(2, compact.heroTitleMaxLines)
        assertEquals(1, largeText.heroTitleMaxLines)
        assertEquals(2, standard.heroTitleMaxLines)
    }
}
