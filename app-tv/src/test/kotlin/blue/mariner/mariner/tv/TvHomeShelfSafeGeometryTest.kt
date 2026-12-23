package blue.mariner.mariner.tv

import android.content.Context
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.tv.discovery.TvEntryKind
import blue.mariner.mariner.tv.home.TV_HOME_DETAILS_TEST_TAG
import blue.mariner.mariner.tv.home.TV_HOME_PLAY_TEST_TAG
import blue.mariner.mariner.tv.home.TvHomeCardUi
import blue.mariner.mariner.tv.home.TvHomeContentUi
import blue.mariner.mariner.tv.home.TvHomeRowUi
import blue.mariner.mariner.tv.home.TvHomeScreen
import blue.mariner.mariner.tv.home.TvHomeSpotlightSource
import blue.mariner.mariner.tv.home.TvHomeSpotlightUi
import blue.mariner.mariner.tv.home.TvHomeState
import blue.mariner.mariner.tv.home.TvHomeUiState
import blue.mariner.mariner.tv.navigation.RAIL_TEST_TAG
import blue.mariner.mariner.tv.navigation.TvNavigationShell
import blue.mariner.mariner.tv.navigation.TvPrimaryDestination
import blue.mariner.mariner.tv.navigation.railItemTag
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Mirrors the TV platform's 30% bring-into-view pivot. Home's own spec must
 * override the outer pivot for every focused shelf card.
 */
private object ShelfSafePivotBringIntoViewSpec : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val itemSize = abs(size)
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
class TvHomeShelfSafeGeometryTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @After
    fun reset() {
        MarinerThemeRuntime.reset()
    }

    private data class ShelfSpec(
        val key: String,
        val title: String,
        val cardCount: Int,
        val eyebrow: String? = null
    )

    private val shelves = listOf(
        ShelfSpec("featured", "Featured", 5),
        ShelfSpec("continue", "Continue Shelf", 4),
        ShelfSpec("up-next", "Up next", 5),
        ShelfSpec("favorites", "Favorites", 4)
    )

    private fun cardTitle(shelfIndex: Int, cardIndex: Int): String =
        "Shelf ${shelfIndex + 1} Card ${cardIndex + 1}"

    private fun cardMetadata(shelfIndex: Int, cardIndex: Int): String =
        "Meta ${shelfIndex + 1}-${cardIndex + 1}"

    private fun card(shelfIndex: Int, cardIndex: Int) = TvHomeCardUi(
        id = "item-$shelfIndex-$cardIndex",
        title = cardTitle(shelfIndex, cardIndex),
        kind = TvEntryKind.Item,
        subtitle = "2024",
        metadata = cardMetadata(shelfIndex, cardIndex),
        hasArtwork = false
    )

    private fun state(
        refreshError: String? = null,
        shelfSpecs: List<ShelfSpec> = shelves
    ): TvHomeUiState = TvHomeUiState(
        displayName = "Alex",
        state = TvHomeState.Loaded(
            TvHomeContentUi(
                spotlight = TvHomeSpotlightUi(
                    id = "spotlight",
                    title = "The Long Crossing",
                    kind = TvEntryKind.Item,
                    source = TvHomeSpotlightSource.ContinueWatching,
                    metadata = "Harbor Lights, Season 2, Episode 3",
                    progress = 0.42f,
                    remainingMinutes = 35,
                    playable = true,
                    hasArtwork = false
                ),
                rows = shelfSpecs.mapIndexed { shelfIndex, shelf ->
                    TvHomeRowUi(
                        key = shelf.key,
                        title = shelf.title,
                        cards = List(shelf.cardCount) { cardIndex ->
                            card(shelfIndex, cardIndex)
                        },
                        eyebrow = shelf.eyebrow
                    )
                },
                hasLibraries = true
            ),
            refreshError = refreshError
        )
    )

    private val remoteInputMode = object : InputModeManager {
        override val inputMode: InputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode): Boolean = true
    }

    private fun setShellHome(
        homeState: TvHomeUiState = state(),
        rtl: Boolean = false,
        showHome: (() -> Boolean)? = null
    ) {
        composeRule.setContent {
            val holder = rememberSaveableStateHolder()
            val content: @Composable () -> Unit = {
                TvNavigationShell(
                    selected = TvPrimaryDestination.Home,
                    showRail = true,
                    onSelectTab = {}
                ) {
                    if (showHome != null && !showHome()) {
                        Text("Detail route")
                    } else {
                        holder.SaveableStateProvider("home") {
                            TvHomeScreen(
                                state = homeState,
                                onRetry = {},
                                onRefresh = {},
                                onOpenItem = {},
                                onOpenShow = {}
                            )
                        }
                    }
                }
            }
            CompositionLocalProvider(
                LocalBringIntoViewSpec provides ShelfSafePivotBringIntoViewSpec,
                LocalInputModeManager provides remoteInputMode
            ) {
                MarinerTheme {
                    if (rtl) {
                        CompositionLocalProvider(
                            LocalLayoutDirection provides LayoutDirection.Rtl
                        ) {
                            content()
                        }
                    } else {
                        content()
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

    private fun assertInsideSafe(
        name: String,
        bounds: DpRect,
        safe: SafeCrop,
        tolerance: Float = 1f
    ) {
        assertTrue(
            "$name left must stay inside 5% safe edge: bounds=$bounds safe=$safe",
            bounds.left.value >= safe.left - tolerance
        )
        assertTrue(
            "$name right must stay inside 5% safe edge: bounds=$bounds safe=$safe",
            bounds.right.value <= safe.right + tolerance
        )
        assertTrue(
            "$name top must stay inside 5% safe edge: bounds=$bounds safe=$safe",
            bounds.top.value >= safe.top - tolerance
        )
        assertTrue(
            "$name bottom must stay inside 5% safe edge: bounds=$bounds safe=$safe",
            bounds.bottom.value <= safe.bottom + tolerance
        )
    }

    private fun cardNode(title: String) = composeRule.onNodeWithText(title).assertIsFocused()

    private fun textNode(text: String) = composeRule.onNodeWithText(text, useUnmergedTree = true)

    private fun press(title: String, key: Key) {
        cardNode(title).performKeyInput { pressKey(key) }
        composeRule.waitForIdle()
    }

    private fun scrollVerticalListToAbsoluteEnd() {
        val verticalList = hasScrollAction() and SemanticsMatcher.keyIsDefined(
            SemanticsProperties.VerticalScrollAxisRange
        )
        composeRule.onNode(verticalList).performSemanticsAction(SemanticsActions.ScrollBy) {
            it(0f, 1_000_000f)
        }
        composeRule.waitForIdle()
    }

    private fun assertOffscreenAboveRoot(
        name: String,
        bounds: androidx.compose.ui.geometry.Rect,
        root: DpRect
    ) {
        val density = composeRule.density.density
        val bottom = bounds.bottom / density
        assertTrue(
            "$name must be cleared above the viewport: bottom=$bottom root=$root",
            bottom <= root.top.value + 0.5f
        )
    }

    private fun assertFocusedCardSafe(
        safe: SafeCrop,
        shelfIndex: Int,
        cardIndex: Int,
        shelfTitle: String? = null
    ): DpRect {
        val title = cardTitle(shelfIndex, cardIndex)
        val metadata = cardMetadata(shelfIndex, cardIndex)
        val cardBounds = cardNode(title).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertInsideSafe("focused card '$title'", cardBounds, safe)
        val titleBounds = textNode(title).getUnclippedBoundsInRoot()
        assertInsideSafe("focused card title '$title'", titleBounds, safe)
        val metadataBounds = textNode(metadata).getUnclippedBoundsInRoot()
        assertInsideSafe("focused card metadata '$metadata'", metadataBounds, safe)
        assertTrue(
            "focused card title '$title' must stay inside its card: title=$titleBounds card=$cardBounds",
            titleBounds.left.value >= cardBounds.left.value - 1f &&
                titleBounds.right.value <= cardBounds.right.value + 1f &&
                titleBounds.top.value >= cardBounds.top.value - 1f &&
                titleBounds.bottom.value <= cardBounds.bottom.value + 1f
        )
        assertTrue(
            "focused card metadata '$metadata' must stay inside its card: " +
                "metadata=$metadataBounds card=$cardBounds",
            metadataBounds.left.value >= cardBounds.left.value - 1f &&
                metadataBounds.right.value <= cardBounds.right.value + 1f &&
                metadataBounds.top.value >= cardBounds.top.value - 1f &&
                metadataBounds.bottom.value <= cardBounds.bottom.value + 1f
        )
        if (shelfTitle != null) {
            val heading = textNode(shelfTitle).getUnclippedBoundsInRoot()
            assertInsideSafe("focused shelf heading '$shelfTitle'", heading, safe)
        }
        return cardBounds
    }

    private fun assertCompletelyOffscreenOrFullyReadable(
        name: String,
        bounds: androidx.compose.ui.geometry.Rect,
        root: DpRect,
        safe: SafeCrop
    ) {
        val density = composeRule.density.density
        val top = bounds.top / density
        val bottom = bounds.bottom / density
        val left = bounds.left / density
        val right = bounds.right / density
        val offscreen = bottom <= root.top.value + 0.5f
        val readable = top >= safe.top - 1f &&
            bottom <= safe.bottom + 1f &&
            left >= safe.left - 1f &&
            right <= safe.right + 1f
        assertTrue(
            "$name must be fully readable or completely offscreen: " +
                "bounds=($left, $top, $right, $bottom) root=$root safe=$safe",
            offscreen || readable
        )
    }

    @Test
    fun `settled 1280x720 second shelf focus clears hero controls and keeps headings safe`() {
        setShellHome()
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        assertEquals(961.5f, (root.right - root.left).value, 1f)
        assertEquals(540.8f, (root.bottom - root.top).value, 1f)
        val safe = fivePercentSafeCrop(root)
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsFocused()
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG)
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        assertFocusedCardSafe(safe, 0, 0, shelves[0].title)

        press(cardTitle(0, 0), Key.DirectionDown)
        assertFocusedCardSafe(safe, 1, 0, shelves[1].title)

        listOf(TV_HOME_PLAY_TEST_TAG, TV_HOME_DETAILS_TEST_TAG).forEach { tag ->
            composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().forEach { node ->
                assertCompletelyOffscreenOrFullyReadable(
                    "hero control $tag",
                    node.boundsInRoot,
                    root,
                    safe
                )
            }
        }
        listOf("Resume", "Details").forEach { label ->
            composeRule.onAllNodesWithText(label, useUnmergedTree = true)
                .fetchSemanticsNodes()
                .forEach { node ->
                    assertCompletelyOffscreenOrFullyReadable(
                        "hero label $label",
                        node.boundsInRoot,
                        root,
                        safe
                    )
                }
        }
        composeRule.onAllNodesWithText(shelves[0].title, useUnmergedTree = true)
            .fetchSemanticsNodes()
            .forEach { node ->
                val density = composeRule.density.density
                val top = node.boundsInRoot.top / density
                val bottom = node.boundsInRoot.bottom / density
                assertTrue(
                    "previous shelf heading must be intact or offscreen: " +
                        "top=$top bottom=$bottom root=$root",
                    bottom <= root.top.value + 0.5f ||
                        (top >= root.top.value - 0.5f && bottom <= root.bottom.value + 0.5f)
                )
            }
        val heading = textNode(shelves[1].title).getUnclippedBoundsInRoot()
        assertInsideSafe("second shelf heading", heading, safe)
        assertTrue(
            "second shelf heading must stay above its focused card",
            heading.bottom <= cardNode(cardTitle(1, 0)).getUnclippedBoundsInRoot().top
        )
    }

    @Test
    @Config(qualifiers = "w1280dp-h720dp")
    fun `standard tall shell lower shelf landings clear previous content and keep headings safe`() {
        setShellHome()
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        assertEquals(1280f, (root.right - root.left).value, 1f)
        assertEquals(720f, (root.bottom - root.top).value, 1f)
        val safe = fivePercentSafeCrop(root)
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsFocused()
        val initialFirstShelf = composeRule.onNodeWithText(cardTitle(0, 0))
            .getUnclippedBoundsInRoot()
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG)
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        assertFocusedCardSafe(safe, 0, 0, shelves[0].title)
        assertEquals(
            "standard first shelf geometry must stay preserved",
            initialFirstShelf,
            cardNode(cardTitle(0, 0)).getUnclippedBoundsInRoot()
        )

        for (shelfIndex in 1 until shelves.size) {
            press(cardTitle(shelfIndex - 1, 0), Key.DirectionDown)
            val focused = assertFocusedCardSafe(
                safe,
                shelfIndex,
                0,
                shelves[shelfIndex].title
            )
            val heading = textNode(shelves[shelfIndex].title).getUnclippedBoundsInRoot()
            assertTrue(
                "standard heading '${shelves[shelfIndex].title}' must stay above its card",
                heading.bottom <= focused.top
            )
            val density = composeRule.density.density
            composeRule.onAllNodesWithText(shelves[shelfIndex - 1].title, useUnmergedTree = true)
                .fetchSemanticsNodes()
                .forEach { node ->
                    val bottom = node.boundsInRoot.bottom / density
                    assertTrue(
                        "standard previous heading must be completely cleared: " +
                            "bottom=$bottom root=$root",
                        bottom <= root.top.value + 0.5f
                    )
                }
            composeRule.onAllNodesWithText(cardTitle(shelfIndex - 1, 0))
                .fetchSemanticsNodes()
                .forEach { node ->
                    val bottom = node.boundsInRoot.bottom / density
                    assertTrue(
                        "standard previous card content must be completely cleared: " +
                            "bottom=$bottom root=$root",
                        bottom <= root.top.value + 0.5f
                    )
                }
            composeRule.onAllNodesWithText(cardMetadata(shelfIndex - 1, 0), useUnmergedTree = true)
                .fetchSemanticsNodes()
                .forEach { node ->
                    val bottom = node.boundsInRoot.bottom / density
                    assertTrue(
                        "standard previous metadata must be completely cleared: " +
                            "bottom=$bottom root=$root",
                        bottom <= root.top.value + 0.5f
                    )
                }
        }
    }

    @Test
    fun `dp ad traverses every shelf card metadata ring and heading inside safe crop`() {
        setShellHome()
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val safe = fivePercentSafeCrop(root)
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsFocused()
        val initialHeroTitle = textNode("The Long Crossing").getUnclippedBoundsInRoot()
        val initialShelfCard = composeRule.onNodeWithText(cardTitle(0, 0))
            .getUnclippedBoundsInRoot()
        assertInsideSafe("initial first shelf card", initialShelfCard, safe)

        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG)
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        assertFocusedCardSafe(safe, 0, 0, shelves[0].title)
        assertEquals(
            "focusing the first shelf must preserve its geometry",
            initialShelfCard,
            cardNode(cardTitle(0, 0)).getUnclippedBoundsInRoot()
        )
        assertEquals(
            "focusing the first shelf must preserve hero geometry",
            initialHeroTitle,
            textNode("The Long Crossing").getUnclippedBoundsInRoot()
        )

        shelves.forEachIndexed { shelfIndex, shelf ->
            if (shelfIndex > 0) {
                val previousTitle = cardTitle(shelfIndex - 1, 0)
                press(previousTitle, Key.DirectionDown)
            }
            val focused = assertFocusedCardSafe(safe, shelfIndex, 0, shelf.title)
            assertTrue(
                "heading '${shelf.title}' must stay above its focused shelf card",
                textNode(shelf.title).getUnclippedBoundsInRoot().bottom <= focused.top
            )
        }
    }

    @Test
    fun `dp ad up from the final shelf keeps every focused card and heading safe`() {
        setShellHome()
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val safe = fivePercentSafeCrop(root)
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG)
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        assertFocusedCardSafe(safe, 0, 0, shelves[0].title)
        for (shelfIndex in 1 until shelves.size) {
            press(cardTitle(shelfIndex - 1, 0), Key.DirectionDown)
            assertFocusedCardSafe(safe, shelfIndex, 0, shelves[shelfIndex].title)
        }
        for (shelfIndex in shelves.lastIndex downTo 1) {
            press(cardTitle(shelfIndex, 0), Key.DirectionUp)
            assertFocusedCardSafe(safe, shelfIndex - 1, 0, shelves[shelfIndex - 1].title)
        }
        press(cardTitle(0, 0), Key.DirectionUp)
        val play = composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG)
            .assertIsFocused()
            .getUnclippedBoundsInRoot()
        assertInsideSafe("hero play after up traversal", play, safe)
    }

    @Test
    fun `horizontal moves in first and lower shelves keep card title metadata safe`() {
        setShellHome()
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val safe = fivePercentSafeCrop(root)
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG)
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        val firstTop = assertFocusedCardSafe(safe, 0, 0, shelves[0].title).top

        for (cardIndex in 1 until shelves[0].cardCount) {
            press(cardTitle(0, cardIndex - 1), Key.DirectionRight)
            val bounds = assertFocusedCardSafe(safe, 0, cardIndex)
            assertEquals(
                "horizontal moves must preserve vertical position",
                firstTop.value,
                bounds.top.value,
                1f
            )
        }
        for (cardIndex in shelves[0].cardCount - 1 downTo 1) {
            press(cardTitle(0, cardIndex), Key.DirectionLeft)
        }
        press(cardTitle(0, 0), Key.DirectionDown)
        val lowerTop = assertFocusedCardSafe(safe, 1, 0, shelves[1].title).top
        for (cardIndex in 1 until shelves[1].cardCount) {
            press(cardTitle(1, cardIndex - 1), Key.DirectionRight)
            val bounds = assertFocusedCardSafe(safe, 1, cardIndex)
            assertEquals(
                "horizontal moves must preserve lower shelf vertical position",
                lowerTop.value,
                bounds.top.value,
                1f
            )
        }
    }

    @Test
    fun `back rail reentry and final shelf restore focus fully inside safe crop`() {
        var showHome by mutableStateOf(true)
        setShellHome(showHome = { showHome })
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val safe = fivePercentSafeCrop(root)
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG)
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        press(cardTitle(0, 0), Key.DirectionDown)
        press(cardTitle(1, 0), Key.DirectionDown)
        assertFocusedCardSafe(safe, 2, 0, shelves[2].title)

        press(cardTitle(2, 0), Key.DirectionLeft)
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home)).assertIsFocused()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home))
            .performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        assertFocusedCardSafe(safe, 2, 0, shelves[2].title)

        composeRule.runOnIdle { showHome = false }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Detail route").assertIsDisplayed()
        composeRule.runOnIdle { showHome = true }
        composeRule.waitForIdle()
        assertFocusedCardSafe(safe, 2, 0, shelves[2].title)

        press(cardTitle(2, 0), Key.DirectionDown)
        assertFocusedCardSafe(safe, 3, 0, shelves[3].title)
        for (cardIndex in 1 until shelves[3].cardCount) {
            press(cardTitle(3, cardIndex - 1), Key.DirectionRight)
            assertFocusedCardSafe(safe, 3, cardIndex, shelves[3].title)
        }
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w962dp-h541dp-213dpi", fontScale = 1.5f)
    fun `rtl 150 percent lower shelf horizontal moves rail reentry and final shelf stay safe`() {
        setShellHome(rtl = true)
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val safe = fivePercentSafeCrop(root)
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsFocused()
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG)
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        assertFocusedCardSafe(safe, 0, 0, shelves[0].title)
        press(cardTitle(0, 0), Key.DirectionDown)
        assertFocusedCardSafe(safe, 1, 0, shelves[1].title)
        for (cardIndex in 1 until shelves[1].cardCount) {
            press(cardTitle(1, cardIndex - 1), Key.DirectionLeft)
            assertFocusedCardSafe(safe, 1, cardIndex)
        }
        for (cardIndex in shelves[1].cardCount - 1 downTo 1) {
            press(cardTitle(1, cardIndex), Key.DirectionRight)
        }
        press(cardTitle(1, 0), Key.DirectionRight)
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home)).assertIsFocused()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home))
            .performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.waitForIdle()
        assertFocusedCardSafe(safe, 1, 0, shelves[1].title)
        press(cardTitle(1, 0), Key.DirectionDown)
        press(cardTitle(2, 0), Key.DirectionDown)
        assertFocusedCardSafe(safe, 3, 0, shelves[3].title)
    }

    @Test
    fun `absolute end with no shelves keeps hero content visible`() {
        setShellHome(homeState = state(shelfSpecs = emptyList()))
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val safe = fivePercentSafeCrop(root)
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsFocused()

        scrollVerticalListToAbsoluteEnd()

        assertInsideSafe(
            "hero play after no-shelf absolute end",
            composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsDisplayed()
                .getUnclippedBoundsInRoot(),
            safe
        )
        assertInsideSafe(
            "hero title after no-shelf absolute end",
            textNode("The Long Crossing").assertIsDisplayed().getUnclippedBoundsInRoot(),
            safe
        )
    }

    @Test
    fun `absolute end with one shelf keeps real content visible and safe`() {
        setShellHome(homeState = state(shelfSpecs = shelves.take(1)))
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val safe = fivePercentSafeCrop(root)
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsFocused()
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG)
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        assertFocusedCardSafe(safe, 0, 0, shelves[0].title)

        scrollVerticalListToAbsoluteEnd()

        assertFocusedCardSafe(safe, 0, 0, shelves[0].title)
        assertInsideSafe(
            "single shelf heading after absolute end",
            textNode(shelves[0].title).getUnclippedBoundsInRoot(),
            safe
        )
        assertTrue(
            "single shelf content must stay visible at the absolute end",
            composeRule.onNodeWithText(cardTitle(0, 0)).assertIsDisplayed()
                .getUnclippedBoundsInRoot().bottom.value > safe.top
        )
    }

    @Test
    fun `absolute end with one lower shelf clears previous controls and keeps final shelf safe`() {
        setShellHome(homeState = state(shelfSpecs = shelves.take(2)))
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val safe = fivePercentSafeCrop(root)
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsFocused()
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG)
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        press(cardTitle(0, 0), Key.DirectionDown)
        assertFocusedCardSafe(safe, 1, 0, shelves[1].title)

        scrollVerticalListToAbsoluteEnd()

        assertFocusedCardSafe(safe, 1, 0, shelves[1].title)
        assertInsideSafe(
            "sparse final shelf heading",
            textNode(shelves[1].title).getUnclippedBoundsInRoot(),
            safe
        )
        listOf(TV_HOME_PLAY_TEST_TAG, TV_HOME_DETAILS_TEST_TAG).forEach { tag ->
            composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().forEach { node ->
                assertOffscreenAboveRoot(
                    "hero control $tag after absolute end",
                    node.boundsInRoot,
                    root
                )
            }
        }
        composeRule.onAllNodesWithText(shelves[0].title, useUnmergedTree = true)
            .fetchSemanticsNodes()
            .forEach { node ->
                assertOffscreenAboveRoot(
                    "sparse previous shelf heading after absolute end",
                    node.boundsInRoot,
                    root
                )
            }
        composeRule.onAllNodesWithText(cardTitle(0, 0))
            .fetchSemanticsNodes()
            .forEach { node ->
                assertOffscreenAboveRoot(
                    "sparse previous shelf card after absolute end",
                    node.boundsInRoot,
                    root
                )
            }
        composeRule.onAllNodesWithText(cardMetadata(0, 0), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .forEach { node ->
                assertOffscreenAboveRoot(
                    "sparse previous shelf metadata after absolute end",
                    node.boundsInRoot,
                    root
                )
            }
    }

    @Test
    fun `absolute end with multiple shelves keeps final heading card and ring safe`() {
        setShellHome()
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val safe = fivePercentSafeCrop(root)
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsFocused()
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG)
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        for (shelfIndex in 1 until shelves.size) {
            press(cardTitle(shelfIndex - 1, 0), Key.DirectionDown)
        }
        val lastIndex = shelves.lastIndex
        assertFocusedCardSafe(safe, lastIndex, 0, shelves[lastIndex].title)

        scrollVerticalListToAbsoluteEnd()

        val focused = assertFocusedCardSafe(safe, lastIndex, 0, shelves[lastIndex].title)
        assertTrue(
            "final shelf card must remain visible at the absolute end",
            focused.bottom.value <= root.bottom.value - 1f &&
                composeRule.onNodeWithText(cardTitle(lastIndex, 0)).assertIsDisplayed()
                    .getUnclippedBoundsInRoot().top.value >= safe.top
        )
        assertInsideSafe(
            "multi final shelf heading",
            textNode(shelves[lastIndex].title).getUnclippedBoundsInRoot(),
            safe
        )
        listOf(TV_HOME_PLAY_TEST_TAG, TV_HOME_DETAILS_TEST_TAG).forEach { tag ->
            composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().forEach { node ->
                assertOffscreenAboveRoot(
                    "hero control $tag after absolute end",
                    node.boundsInRoot,
                    root
                )
            }
        }
        composeRule.onAllNodesWithText(shelves[lastIndex - 1].title, useUnmergedTree = true)
            .fetchSemanticsNodes()
            .forEach { node ->
                assertOffscreenAboveRoot(
                    "previous shelf heading after absolute end",
                    node.boundsInRoot,
                    root
                )
            }
        composeRule.onAllNodesWithText(cardTitle(lastIndex - 1, 0))
            .fetchSemanticsNodes()
            .forEach { node ->
                assertOffscreenAboveRoot(
                    "previous shelf card after absolute end",
                    node.boundsInRoot,
                    root
                )
            }
    }

    @Test
    fun `absolute end with taller final shelf updates trailing space from its measurement`() {
        val tallFinal = shelves.last().copy(eyebrow = "Recently added")
        setShellHome(homeState = state(shelfSpecs = shelves.dropLast(1) + tallFinal))
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val safe = fivePercentSafeCrop(root)
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsFocused()
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG)
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        for (shelfIndex in 1 until shelves.size) {
            press(cardTitle(shelfIndex - 1, 0), Key.DirectionDown)
        }
        val lastIndex = shelves.lastIndex
        assertFocusedCardSafe(safe, lastIndex, 0, tallFinal.title)

        scrollVerticalListToAbsoluteEnd()

        assertFocusedCardSafe(safe, lastIndex, 0, tallFinal.title)
        assertInsideSafe(
            "taller final shelf heading",
            textNode(tallFinal.title).getUnclippedBoundsInRoot(),
            safe
        )
        assertInsideSafe(
            "taller final shelf eyebrow",
            textNode("Recently added").getUnclippedBoundsInRoot(),
            safe
        )
        composeRule.onAllNodesWithText(shelves[lastIndex - 1].title, useUnmergedTree = true)
            .fetchSemanticsNodes()
            .forEach { node ->
                assertOffscreenAboveRoot(
                    "taller final shelf previous heading",
                    node.boundsInRoot,
                    root
                )
            }
    }

    private fun navigateToFinalShelfFirstCard(): DpRect {
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsFocused()
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG)
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        val safe = fivePercentSafeCrop(composeRule.onRoot().getUnclippedBoundsInRoot())
        assertFocusedCardSafe(safe, 0, 0)
        for (shelfIndex in 1 until shelves.size) {
            press(cardTitle(shelfIndex - 1, 0), Key.DirectionDown)
        }
        val lastIndex = shelves.lastIndex
        return assertFocusedCardSafe(
            fivePercentSafeCrop(composeRule.onRoot().getUnclippedBoundsInRoot()),
            lastIndex,
            0,
            shelves[lastIndex].title
        )
    }

    private fun assertFinalShelfCardFocusedWithoutRail(
        title: String,
        expectedBounds: DpRect,
        expectedHeading: DpRect
    ) {
        TvPrimaryDestination.entries.forEach { destination ->
            composeRule.onNodeWithTag(railItemTag(destination)).assertIsNotFocused()
        }
        val rail = composeRule.onNodeWithTag(RAIL_TEST_TAG).getUnclippedBoundsInRoot()
        assertEquals(
            "Down at the final shelf must not expand the rail",
            MarinerSpacing.tvNavigationRailWidth.value,
            (rail.right - rail.left).value,
            1f
        )
        composeRule.onNodeWithText(title).assertIsFocused().assertIsDisplayed()
        assertEquals(
            "Down at the final shelf must keep the card in place",
            expectedBounds,
            composeRule.onNodeWithText(title).getUnclippedBoundsInRoot()
        )
        assertEquals(
            "Down at the final shelf must not scroll the feed",
            expectedHeading,
            textNode(shelves.last().title).getUnclippedBoundsInRoot()
        )
    }

    @Test
    fun `final shelf single and repeated down stay on current card in remote mode`() {
        setShellHome()
        val bounds = navigateToFinalShelfFirstCard()
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        assertEquals(961.5f, (root.right - root.left).value, 1f)
        assertEquals(540.8f, (root.bottom - root.top).value, 1f)
        val density = composeRule.density.density
        assertEquals("final shelf first card top px", 76f, bounds.top.value * density, 2f)
        assertEquals("final shelf first card bottom px", 324f, bounds.bottom.value * density, 2f)
        val lastTitle = cardTitle(shelves.lastIndex, 0)
        val heading = textNode(shelves.last().title).getUnclippedBoundsInRoot()

        composeRule.onNodeWithText(lastTitle)
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        assertFinalShelfCardFocusedWithoutRail(lastTitle, bounds, heading)

        repeat(3) {
            composeRule.onNodeWithText(lastTitle)
                .performKeyInput { pressKey(Key.DirectionDown) }
            composeRule.waitForIdle()
            assertFinalShelfCardFocusedWithoutRail(lastTitle, bounds, heading)
        }

        press(lastTitle, Key.DirectionUp)
        composeRule.onNodeWithText(cardTitle(shelves.lastIndex - 1, 0)).assertIsFocused()
        press(cardTitle(shelves.lastIndex - 1, 0), Key.DirectionDown)
        composeRule.onNodeWithText(lastTitle).assertIsFocused()

        press(lastTitle, Key.DirectionRight)
        composeRule.onNodeWithText(cardTitle(shelves.lastIndex, 1)).assertIsFocused()
        press(cardTitle(shelves.lastIndex, 1), Key.DirectionLeft)
        composeRule.onNodeWithText(lastTitle).assertIsFocused()

        press(lastTitle, Key.DirectionLeft)
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home)).assertIsFocused()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home))
            .performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(lastTitle).assertIsFocused().assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w962dp-h541dp-213dpi")
    fun `rtl final shelf single and repeated down stay on current card`() {
        setShellHome(rtl = true)
        val bounds = navigateToFinalShelfFirstCard()
        val lastTitle = cardTitle(shelves.lastIndex, 0)
        val heading = textNode(shelves.last().title).getUnclippedBoundsInRoot()

        composeRule.onNodeWithText(lastTitle)
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        assertFinalShelfCardFocusedWithoutRail(lastTitle, bounds, heading)

        repeat(3) {
            composeRule.onNodeWithText(lastTitle)
                .performKeyInput { pressKey(Key.DirectionDown) }
            composeRule.waitForIdle()
            assertFinalShelfCardFocusedWithoutRail(lastTitle, bounds, heading)
        }

        press(lastTitle, Key.DirectionLeft)
        composeRule.onNodeWithText(cardTitle(shelves.lastIndex, 1)).assertIsFocused()
        press(cardTitle(shelves.lastIndex, 1), Key.DirectionRight)
        composeRule.onNodeWithText(lastTitle).assertIsFocused()

        press(lastTitle, Key.DirectionRight)
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home)).assertIsFocused()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Home))
            .performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(lastTitle).assertIsFocused().assertIsDisplayed()
    }

    @Test
    fun `refresh failure notice keeps first shelf heading cards and metadata fully visible`() {
        val notice = context.getString(R.string.tvHome_refreshFailed)
        setShellHome(homeState = state(refreshError = notice))
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val safe = fivePercentSafeCrop(root)
        val rootHeight = root.bottom.value
        val noticeBounds = composeRule.onNodeWithText(notice).assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        shelves[0].let { shelf ->
            val heading = textNode(shelf.title).getUnclippedBoundsInRoot()
            assertInsideSafe("notice shelf heading", heading, safe)
            assertTrue(
                "notice must stay above the first shelf heading",
                noticeBounds.bottom.value <= heading.top.value
            )
            for (cardIndex in 0 until 3) {
                val title = cardTitle(0, cardIndex)
                val metadata = cardMetadata(0, cardIndex)
                val cardBounds = composeRule.onNodeWithText(title)
                    .getUnclippedBoundsInRoot()
                val titleBounds = textNode(title).getUnclippedBoundsInRoot()
                val metadataBounds = textNode(metadata).getUnclippedBoundsInRoot()
                assertTrue(
                    "first shelf card '$title' must stay inside safe crop: " +
                        "bounds=$cardBounds safe=$safe",
                    cardBounds.bottom.value <= safe.bottom + 1f &&
                        cardBounds.bottom.value <= rootHeight - 0.5f
                )
                assertInsideSafe("first shelf title '$title'", titleBounds, safe)
                assertInsideSafe("first shelf metadata '$metadata'", metadataBounds, safe)
            }
        }
    }
}
