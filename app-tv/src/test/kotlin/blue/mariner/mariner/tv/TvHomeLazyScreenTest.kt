package blue.mariner.mariner.tv

import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.tv.discovery.TvEntryKind
import blue.mariner.mariner.tv.home.TvHomeCardUi
import blue.mariner.mariner.tv.home.TvHomeContentUi
import blue.mariner.mariner.tv.home.TvHomeRowUi
import blue.mariner.mariner.tv.home.TvHomeScreen
import blue.mariner.mariner.tv.home.TvHomeState
import blue.mariner.mariner.tv.home.TvHomeUiState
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
@Config(qualifiers = "w960dp-h540dp")
class TvHomeLazyScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun card(id: String, title: String) = TvHomeCardUi(
        id = id,
        title = title,
        kind = TvEntryKind.Item
    )

    private fun shelf(index: Int, count: Int = 12) = TvHomeRowUi(
        key = "shelf-$index",
        title = "Shelf $index",
        cards = (1..count).map { cardIndex ->
            card(
                id = "shelf-$index-$cardIndex",
                title = "Shelf $index Card $cardIndex"
            )
        }
    )

    private fun loaded(rows: List<TvHomeRowUi>) = TvHomeUiState(
        displayName = "Alex",
        state = TvHomeState.Loaded(TvHomeContentUi(rows = rows, hasLibraries = true))
    )

    @Composable
    private fun Home(state: TvHomeUiState) {
        TvHomeScreen(
            state = state,
            onRetry = {},
            onRefresh = {},
            onOpenBrowse = {},
            onOpenSearch = {},
            onOpenAccount = {},
            onOpenItem = {},
            onOpenShow = {}
        )
    }

    private fun pressKeyOn(title: String, key: Key) {
        composeRule.onNodeWithText(title).performKeyInput { pressKey(key) }
        composeRule.waitForIdle()
    }

    private fun pressFocusedKey(key: Key) {
        composeRule.onNode(isFocused()).performKeyInput { pressKey(key) }
        composeRule.waitForIdle()
    }

    private fun focusedTopNav(): String? {
        val labels = listOf(
            R.string.tvShell_libraries,
            R.string.tvShell_search,
            R.string.tvShell_account
        ).map(context::getString)
        return labels.firstOrNull { label ->
            composeRule.onAllNodes(hasText(label) and isFocused())
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
    }

    @Test
    fun `initial feed composes only viewport shelves and cards`() {
        composeRule.setContent {
            MarinerTheme {
                Home(loaded((1..8).map { shelf(it) }))
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Shelf 1 Card 1")
            .assertIsFocused()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Shelf 1 Card 12").assertDoesNotExist()
        composeRule.onNodeWithText("Shelf 8 Card 1").assertDoesNotExist()
    }

    @Test
    fun `loaded feed takes initial focus from loading navigation`() {
        var state by mutableStateOf(
            TvHomeUiState(displayName = "Alex", state = TvHomeState.Loading)
        )
        composeRule.setContent {
            MarinerTheme {
                Home(state)
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvShell_libraries))
            .assertIsFocused()

        composeRule.runOnIdle {
            state = loaded(listOf(shelf(1, count = 3)))
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Shelf 1 Card 1")
            .assertIsFocused()
            .assertIsDisplayed()
    }

    @Test
    fun `dpad traverses offscreen cards rows and top navigation`() {
        composeRule.setContent {
            MarinerTheme {
                Home(loaded((1..5).map { shelf(it, count = 10) }))
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Shelf 1 Card 1").assertIsFocused()

        repeat(7) { index ->
            pressKeyOn("Shelf 1 Card ${index + 1}", Key.DirectionRight)
        }
        composeRule.onNodeWithText("Shelf 1 Card 8")
            .assertIsFocused()
            .assertIsDisplayed()

        pressKeyOn("Shelf 1 Card 8", Key.DirectionDown)
        composeRule.onNodeWithText("Shelf 2 Card 8")
            .assertIsFocused()
            .assertIsDisplayed()
        pressKeyOn("Shelf 2 Card 8", Key.DirectionDown)
        composeRule.onNodeWithText("Shelf 3 Card 8")
            .assertIsFocused()
            .assertIsDisplayed()

        pressKeyOn("Shelf 3 Card 8", Key.DirectionUp)
        pressKeyOn("Shelf 2 Card 8", Key.DirectionUp)
        composeRule.onNodeWithText("Shelf 1 Card 8").assertIsFocused()

        var reachedTopNav = false
        repeat(3) {
            pressFocusedKey(Key.DirectionUp)
            if (focusedTopNav() != null) reachedTopNav = true
        }
        assertTrue(reachedTopNav)

        repeat(3) {
            if (focusedTopNav() != null) pressFocusedKey(Key.DirectionDown)
        }
        composeRule.onAllNodes(isFocused() and hasText("Shelf 1 Card 8"))
            .fetchSemanticsNodes()
            .let { assertTrue(it.isNotEmpty()) }
    }

    @Test
    fun `rtl left and right move through offscreen shelf cards`() {
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MarinerTheme {
                    Home(loaded(listOf(shelf(1, count = 10))))
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Shelf 1 Card 1").assertIsFocused()

        repeat(7) { index ->
            pressKeyOn("Shelf 1 Card ${index + 1}", Key.DirectionLeft)
        }
        composeRule.onNodeWithText("Shelf 1 Card 8")
            .assertIsFocused()
            .assertIsDisplayed()
        pressKeyOn("Shelf 1 Card 8", Key.DirectionRight)
        composeRule.onNodeWithText("Shelf 1 Card 7").assertIsFocused()
    }

    @Test
    fun `duplicate item ids remain distinct keyed cards`() {
        val duplicates = TvHomeRowUi(
            key = "duplicates",
            title = "Duplicates",
            cards = listOf(
                card("same", "First duplicate"),
                card("same", "Second duplicate"),
                card("same", "Third duplicate")
            )
        )
        composeRule.setContent {
            MarinerTheme {
                Home(loaded(listOf(duplicates)))
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("First duplicate").assertIsFocused()

        pressKeyOn("First duplicate", Key.DirectionRight)
        composeRule.onNodeWithText("Second duplicate").assertIsFocused()
        pressKeyOn("Second duplicate", Key.DirectionRight)
        composeRule.onNodeWithText("Third duplicate").assertIsFocused()
    }

    @Test
    fun `reorder preserves focus identity and removed card falls back within shelf`() {
        val first = shelf(1, count = 3)
        val second = shelf(2, count = 4)
        val third = shelf(3, count = 3)
        var state by mutableStateOf(loaded(listOf(first, second, third)))
        composeRule.setContent {
            MarinerTheme {
                Home(state)
            }
        }
        composeRule.waitForIdle()
        pressKeyOn("Shelf 1 Card 1", Key.DirectionDown)
        pressKeyOn("Shelf 2 Card 1", Key.DirectionRight)
        composeRule.onNodeWithText("Shelf 2 Card 2").assertIsFocused()

        val reversedSecond = second.copy(cards = second.cards.reversed())
        composeRule.runOnIdle {
            state = loaded(listOf(third, reversedSecond, first))
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Shelf 2 Card 2")
            .assertIsFocused()
            .assertIsDisplayed()

        composeRule.runOnIdle {
            state = loaded(
                listOf(
                    third,
                    reversedSecond.copy(
                        cards = reversedSecond.cards.filterNot { it.id == "shelf-2-2" }
                    ),
                    first
                )
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Shelf 2 Card 4")
            .assertIsFocused()
            .assertIsDisplayed()

        composeRule.runOnIdle {
            state = loaded(listOf(third, first))
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Shelf 3 Card 1")
            .assertIsFocused()
            .assertIsDisplayed()
    }

    @Test
    fun `refresh notice appears without losing focused card`() {
        var state by mutableStateOf(loaded(listOf(shelf(1, count = 6))))
        composeRule.setContent {
            MarinerTheme {
                Home(state)
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Shelf 1 Card 1").assertIsFocused()

        composeRule.runOnIdle {
            val loadedState = state.state as TvHomeState.Loaded
            state = state.copy(
                state = loadedState.copy(
                    isRefreshing = false,
                    refreshError = "Refresh failed"
                )
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Refresh failed").assertIsDisplayed()
        composeRule.onNodeWithText("Shelf 1 Card 1").assertIsFocused()
    }

    @Test
    fun `background content update keeps focus on top navigation controls`() {
        var state by mutableStateOf(loaded((1..3).map { shelf(it, count = 3) }))
        composeRule.setContent {
            MarinerTheme {
                Home(state)
            }
        }
        composeRule.waitForIdle()

        val controls = listOf(
            R.string.tvShell_libraries,
            R.string.tvShell_search,
            R.string.tvShell_account
        ).map(context::getString)
        controls.forEachIndexed { index, label ->
            composeRule.onNodeWithText(label)
                .performSemanticsAction(SemanticsActions.RequestFocus)
            composeRule.waitForIdle()
            composeRule.onNodeWithText(label).assertIsFocused()

            composeRule.runOnIdle {
                state = loaded((1..3).map { shelf(it, count = 4 + index) })
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithText(label).assertIsFocused()
        }
    }

    @Test
    fun `background content update keeps focus on refresh`() {
        var state by mutableStateOf(loaded(listOf(shelf(1, count = 3))))
        composeRule.setContent {
            MarinerTheme {
                Home(state)
            }
        }
        composeRule.waitForIdle()
        val refresh = context.getString(R.string.tvCommon_refresh)
        composeRule.onNodeWithText(refresh)
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(refresh).assertIsFocused()

        composeRule.runOnIdle {
            state = loaded(listOf(shelf(1, count = 5)))
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(refresh).assertIsFocused()
    }

    @Test
    fun `removed pending target invalidates stale request and navigates from actual focus`() {
        val first = shelf(1, count = 12)
        val second = shelf(2, count = 12)
        var state by mutableStateOf(loaded(listOf(first, second)))
        composeRule.setContent {
            MarinerTheme {
                Home(state)
            }
        }
        composeRule.waitForIdle()
        repeat(7) { index ->
            pressKeyOn("Shelf 1 Card ${index + 1}", Key.DirectionRight)
        }
        composeRule.onNodeWithText("Shelf 1 Card 8").assertIsFocused()

        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithText("Shelf 1 Card 8").performKeyInput {
            pressKey(Key.DirectionRight)
        }
        state = loaded(
            listOf(
                first.copy(cards = first.cards.filterNot { it.id == "shelf-1-9" }),
                second
            )
        )
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Shelf 1 Card 8").assertIsFocused()

        pressKeyOn("Shelf 1 Card 8", Key.DirectionDown)
        composeRule.onNodeWithText("Shelf 2 Card 8")
            .assertIsFocused()
            .assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w960dp-h350dp")
    fun `horizontal move keeps vertical position on clipped large text shelf`() {
        composeRule.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(density = 1f, fontScale = 2f)
            ) {
                MarinerTheme {
                    Home(loaded((1..4).map { shelf(it, count = 4) }))
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Shelf 1 Card 1").assertIsFocused()
        val initialTop = composeRule.onNodeWithText("Shelf 1 Card 1")
            .fetchSemanticsNode()
            .boundsInRoot
            .top

        val verticalList = hasScrollAction() and SemanticsMatcher.keyIsDefined(
            SemanticsProperties.VerticalScrollAxisRange
        )
        composeRule.onNode(verticalList)
            .performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 40f) }
        composeRule.waitForIdle()
        val before = composeRule.onNodeWithText("Shelf 1 Card 1")
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot
        assertTrue(before.top < initialTop)

        pressKeyOn("Shelf 1 Card 1", Key.DirectionRight)
        val after = composeRule.onNodeWithText("Shelf 1 Card 2")
            .assertIsFocused()
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot
        assertEquals(
            "same-row horizontal navigation must keep the vertical scroll position",
            before.top,
            after.top,
            0.5f
        )

        pressKeyOn("Shelf 1 Card 2", Key.DirectionDown)
        composeRule.onNodeWithText("Shelf 2 Card 2")
            .assertIsFocused()
            .assertIsDisplayed()
    }

    @Test
    fun `queued down downs then right reaches uncomposed shelf without hanging`() {
        composeRule.setContent {
            MarinerTheme {
                Home(loaded((1..8).map { shelf(it, count = 3) }))
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Shelf 1 Card 1").assertIsFocused()
        composeRule.onNodeWithText("Shelf 3 Card 1").assertDoesNotExist()

        composeRule.onNodeWithText("Shelf 1 Card 1").performKeyInput {
            pressKey(Key.DirectionDown)
            pressKey(Key.DirectionDown)
            pressKey(Key.DirectionRight)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Shelf 3 Card 2")
            .assertIsFocused()
            .assertIsDisplayed()
    }

    @Test
    fun `back recreation restores offscreen focus by identity after reorder`() {
        val shelves = (1..8).map { shelf(it) }
        var content by mutableStateOf(TvHomeContentUi(rows = shelves, hasLibraries = true))
        var showHome by mutableStateOf(true)
        composeRule.setContent {
            MarinerTheme {
                val stateHolder = rememberSaveableStateHolder()
                if (showHome) {
                    stateHolder.SaveableStateProvider("home") {
                        Home(loaded(content.rows))
                    }
                } else {
                    Text("Detail")
                }
            }
        }
        composeRule.waitForIdle()
        repeat(6) { index ->
            pressKeyOn("Shelf ${index + 1} Card 1", Key.DirectionDown)
        }
        repeat(3) { index ->
            pressKeyOn("Shelf 7 Card ${index + 1}", Key.DirectionRight)
        }
        composeRule.onNodeWithText("Shelf 7 Card 4")
            .assertIsFocused()
            .assertIsDisplayed()

        composeRule.runOnIdle { showHome = false }
        composeRule.waitForIdle()
        val targetShelf = shelves[6]
        val targetCard = targetShelf.cards.first { it.id == "shelf-7-4" }
        val reorderedShelf = targetShelf.copy(
            cards = targetShelf.cards.filterNot { it.id == targetCard.id } + targetCard
        )
        content = TvHomeContentUi(
            rows = listOf(reorderedShelf) + shelves.filterIndexed { index, _ -> index != 6 },
            hasLibraries = true
        )
        composeRule.runOnIdle { showHome = true }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Shelf 7 Card 4")
            .assertIsFocused()
            .assertIsDisplayed()
    }
}
