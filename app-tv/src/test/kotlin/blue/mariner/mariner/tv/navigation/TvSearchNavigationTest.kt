package blue.mariner.mariner.tv.navigation

import android.content.Context
import android.graphics.Insets
import android.view.WindowInsets
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.view.WindowCompat
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.testing.BackDispatcherFixture
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.RecordingKeyboardController
import blue.mariner.mariner.tv.SearchScreenFixture
import blue.mariner.mariner.tv.captureTvPreview
import blue.mariner.mariner.tv.discovery.TvDiscoveryMapper
import blue.mariner.mariner.tv.discovery.TvEntryKind
import blue.mariner.mariner.tv.discovery.TvEntryUi
import blue.mariner.mariner.tv.discovery.TvPersonUi
import blue.mariner.mariner.tv.discovery.TvSearchResultState
import blue.mariner.mariner.tv.discovery.TvSearchUiState
import blue.mariner.mariner.tv.pressFocused
import blue.mariner.mariner.tv.sampleTvMediaEntry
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
@Config(qualifiers = "en-w960dp-h540dp")
class TvSearchNavigationTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @After
    fun resetTheme() {
        MarinerThemeRuntime.reset()
    }

    private var state by mutableStateOf(TvSearchUiState())
    private val keyboard = RecordingKeyboardController()
    private val owner = BackDispatcherFixture()
    private var parentBacks = 0

    private fun setSearchShell(
        query: String = "",
        rtl: Boolean = false,
        onSubmit: () -> Unit = {
        }
    ) {
        state = TvSearchUiState(query = query)
        val direction = if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
        composeRule.setContent {
            CompositionLocalProvider(
                LocalLayoutDirection provides direction,
                LocalNavigationEventDispatcherOwner provides owner,
                LocalSoftwareKeyboardController provides keyboard
            ) {
                MarinerTheme {
                    TvNavigationShell(
                        selected = TvPrimaryDestination.Search,
                        contentFrame = TvDestination.Search.contentFrame,
                        showRail = true,
                        onSelectTab = {}
                    ) {
                        BackHandler { parentBacks += 1 }
                        SearchScreenFixture(
                            state = state,
                            onSubmit = onSubmit,
                            onQueryChange = { state = state.copy(query = it) },
                            onBack = { parentBacks += 1 }
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun `Down stays on the last title shelf and horizontal keys reach cards and rail`() {
        checkLastTitleShelf(rtl = false)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp", fontScale = 1.5f)
    fun `rtl Down stays on the last title shelf and horizontal keys mirror`() {
        checkLastTitleShelf(rtl = true)
    }

    private fun checkLastTitleShelf(rtl: Boolean) {
        val titles = listOf(
            "Arrival",
            "Arrival at the Harbor Lantern ".repeat(4).trim(),
            "Arrival of the Birds"
        )
        setSearchShell("Arr", rtl) {
            state = state.copy(result = TvSearchResultState.Loading("Arr"))
        }
        composeRule.onNode(hasSetTextAction()).performImeAction()
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            state = state.copy(
                result = TvSearchResultState.Success(
                    query = "Arr",
                    items = titles.mapIndexed { index, title ->
                        TvEntryUi("$index", TvEntryKind.Item, title, subtitle = "2016")
                    }
                )
            )
        }
        val toward = if (rtl) Key.DirectionRight else Key.DirectionLeft
        val away = if (rtl) Key.DirectionLeft else Key.DirectionRight
        val first = composeRule.onNodeWithText(titles.first())
        first.assertIsFocused()
        composeRule.pressFocused(Key.DirectionDown)
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Account)).assertIsNotFocused()
        first.assertIsFocused()
        composeRule.pressFocused(away)
        composeRule.onNodeWithText(titles[1]).assertIsFocused()
        composeRule.pressFocused(away)
        composeRule.onNodeWithText(titles.last()).assertIsFocused()
        composeRule.pressFocused(Key.DirectionDown)
        composeRule.onNodeWithText(titles.last()).assertIsFocused()
        composeRule.pressFocused(toward)
        composeRule.onNodeWithText(titles[1]).assertIsFocused()
        composeRule.pressFocused(toward)
        first.assertIsFocused()
        composeRule.pressFocused(toward)
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Search)).assertIsFocused()
        composeRule.pressFocused(Key.DirectionDown)
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Library)).assertIsFocused()
    }

    @Test
    fun `Down reaches Load more and stops there before returning to the shelf`() {
        setSearchShell("Arr")
        composeRule.runOnIdle {
            state = state.copy(
                result = TvSearchResultState.Success(
                    query = "Arr",
                    items = listOf(TvEntryUi("1", TvEntryKind.Item, "Arrival")),
                    hasMore = true
                )
            )
        }
        val movie = composeRule.onNodeWithText("Arrival")
        val more = composeRule.onNodeWithText(context.getString(R.string.tvCommon_loadMore))
        movie.assertIsFocused()
        composeRule.pressFocused(Key.DirectionDown)
        more.assertIsFocused()
        composeRule.pressFocused(Key.DirectionDown)
        more.assertIsFocused()
        composeRule.pressFocused(Key.DirectionUp)
        movie.assertIsFocused()
    }

    @Test
    fun `title shelf moves back through results before entering the rail`() {
        checkShelf(rtl = false)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp-mdpi", fontScale = 2f)
    fun `rtl people shelf moves back through read only matches before entering the rail`() {
        checkShelf(rtl = true)
    }

    private fun checkShelf(rtl: Boolean) {
        val query = if (rtl) "الميناء" else "Harbor"
        setSearchShell(query, rtl) {
            state = state.copy(result = TvSearchResultState.Loading(query))
        }
        setImeVisible(true)
        val hides = keyboard.hides
        composeRule.onNode(hasSetTextAction()).performImeAction()
        composeRule.waitForIdle()
        assertTrue(keyboard.hides > hides)
        assertEquals(TvSearchResultState.Loading(query), state.result)
        setImeVisible(false)
        composeRule.runOnIdle {
            state = state.copy(
                result = TvSearchResultState.Success(
                    query = query,
                    items = List(8) { TvEntryUi("$it", TvEntryKind.Item, "$query $it") },
                    people = List(8) { TvPersonUi("$it", "نور $it") }
                )
            )
        }
        composeRule.onNodeWithText("$query 0").assertIsFocused()
        if (rtl) composeRule.pressFocused(Key.DirectionDown)
        val prefix = if (rtl) "نور" else query
        val toward = if (rtl) Key.DirectionRight else Key.DirectionLeft
        val away = if (rtl) Key.DirectionLeft else Key.DirectionRight
        repeat(6) {
            composeRule.onNodeWithText("$prefix $it").assertIsFocused()
            composeRule.pressFocused(away)
        }
        composeRule.onNodeWithText("$prefix 6").assertIsFocused()
        composeRule.pressFocused(toward)
        composeRule.captureTvPreview(
            "tv-search",
            "return-${if (rtl) "ar" else "en"}.png",
            960,
            540,
            4
        )
        for (index in 5 downTo 0) {
            val match = composeRule.onNodeWithText(
                "$prefix $index"
            ).assertIsFocused().assertIsDisplayed()
            if (rtl) match.assertHasNoClickAction()
            composeRule.pressFocused(toward)
        }
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Search)).assertIsFocused()
    }

    @Test
    fun `late results leave deliberate rail focus in place`() {
        setSearchShell("Arrival")
        composeRule.runOnIdle {
            state = state.copy(result = TvSearchResultState.Loading("Arrival"))
        }
        composeRule.onAllNodes(hasSetTextAction())[0].assertIsFocused().performKeyInput {
            pressKey(Key.DirectionLeft)
        }
        val rail = composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Search))
        rail.assertIsFocused()
        composeRule.runOnIdle {
            state = state.copy(
                result = TvSearchResultState.Success(query = "Arrival", suggestion = "Arrivals")
            )
        }
        rail.assertIsFocused()
        composeRule.runOnIdle {
            state = state.copy(result = TvSearchResultState.Error("Arrival", "Offline"))
        }
        rail.assertIsFocused()
        rail.performKeyInput { pressKey(Key.DirectionRight) }
        rail.assertIsNotFocused()
    }

    @Test
    fun `search dpad left escapes at empty query or cursor boundary keeping moves`() {
        assertCursorEscape("Arrival", rtl = false)
    }

    @Test
    fun `rtl search dpad right escapes at empty query or cursor boundary keeping moves`() {
        assertCursorEscape("فيلم", rtl = true)
    }

    private fun assertCursorEscape(text: String, rtl: Boolean) {
        val toward = if (rtl) Key.DirectionRight else Key.DirectionLeft
        val away = if (rtl) Key.DirectionLeft else Key.DirectionRight
        setSearchShell(rtl = rtl)
        val field = composeRule.onAllNodes(hasSetTextAction())[0]
        val viewport = composeRule.onRoot().getUnclippedBoundsInRoot()
        val safeTop = (viewport.bottom - viewport.top) * MarinerSpacing.TV_OVERSCAN_INSET_FRACTION
        assertTrue(field.getUnclippedBoundsInRoot().top >= safeTop)
        field.assertIsFocused()
        field.performKeyInput { pressKey(toward) }
        composeRule.waitForIdle()
        val railSearch = composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Search))
        railSearch.assertIsFocused()
        field.assertIsNotFocused()

        railSearch.performKeyInput { pressKey(away) }
        composeRule.waitForIdle()
        field.assertIsFocused()
        field.performTextInput(text)
        composeRule.waitForIdle()
        assertEquals(text, state.query)

        assertCursorWalk(text, toward)
    }

    private fun assertCursorWalk(text: String, toward: Key) {
        val field = composeRule.onAllNodes(hasSetTextAction())[0]
        val railSearch = composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Search))
        field.performKeyInput { pressKey(toward) }
        composeRule.waitForIdle()
        field.assertIsFocused()
        assertEquals(
            TextRange(text.length - 1),
            field.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]
        )
        repeat(text.length - 1) {
            field.performKeyInput { pressKey(toward) }
            composeRule.waitForIdle()
        }
        field.assertIsFocused()
        assertEquals(
            TextRange(0),
            field.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]
        )

        field.performKeyInput { pressKey(toward) }
        composeRule.waitForIdle()
        railSearch.assertIsFocused()
        field.assertIsNotFocused()
        assertEquals(text, state.query)
    }

    @Test
    fun `search dpad moves through mixed arabic latin and trailing whitespace before escaping`() {
        setSearchShell(query = "abc فيلم ")
        val field = composeRule.onAllNodes(hasSetTextAction())[0]
        field.assertIsFocused()
        field.performTextInputSelection(TextRange(9))
        composeRule.waitForIdle()
        assertEquals(
            TextRange(9),
            field.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]
        )

        assertCursorWalk("abc فيلم ", Key.DirectionLeft)
    }

    @Test
    fun `search selection stays in field until collapsed at boundary`() {
        setSearchShell(query = "Arrival")
        val field = composeRule.onAllNodes(hasSetTextAction())[0]
        val railSearch = composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Search))
        field.assertIsFocused()
        field.performTextInputSelection(TextRange(0, 3))
        composeRule.waitForIdle()
        assertEquals(
            TextRange(0, 3),
            field.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]
        )

        field.performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.waitForIdle()
        field.assertIsFocused()
        railSearch.assertIsNotFocused()
        assertEquals(
            TextRange(0),
            field.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]
        )

        field.performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.waitForIdle()
        railSearch.assertIsFocused()
        field.assertIsNotFocused()
    }

    @Test
    fun `modified selection keys at boundary stay in search field`() {
        setSearchShell()
        val field = composeRule.onAllNodes(hasSetTextAction())[0]
        val railSearch = composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Search))
        field.assertIsFocused()
        listOf(Key.ShiftLeft, Key.AltLeft).forEach { modifier ->
            field.performKeyInput {
                withKeyDown(modifier) {
                    pressKey(Key.DirectionLeft)
                }
            }
            composeRule.waitForIdle()
            field.assertIsFocused()
            railSearch.assertIsNotFocused()
        }
        assertEquals("", state.query)
    }

    @Test
    fun `search back dismisses ime first and preserves query and results`() {
        val item = requireNotNull(
            TvDiscoveryMapper(context).libraryEntry(
                sampleTvMediaEntry(id = "movie-1", title = "Arrival")
            )
        )
        setSearchShell("Arr")
        setImeVisible(true)
        val field = composeRule.onAllNodes(hasSetTextAction())[0]
        field.assertIsFocused()
        field.assertTextContains("Arr")
        val hidesBeforeBack = keyboard.hides

        composeRule.runOnIdle { owner.pressBack() }
        composeRule.waitForIdle()

        assertTrue(keyboard.hides > hidesBeforeBack)
        assertEquals(0, parentBacks)
        assertEquals("Arr", state.query)
        field.assertIsFocused()

        setImeVisible(false)
        composeRule.runOnIdle {
            state = state.copy(
                result = TvSearchResultState.Success(
                    query = "Arr",
                    items = listOf(item),
                    total = 1
                )
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Arrival").assertIsFocused()
        field.assertTextContains("Arr")

        composeRule.runOnIdle { owner.pressBack() }
        composeRule.waitForIdle()
        assertEquals(1, parentBacks)
        assertEquals("Arr", state.query)
    }

    private fun setImeVisible(visible: Boolean) {
        val activity = composeRule.activity
        WindowCompat.setDecorFitsSystemWindows(activity.window, false)
        val density = activity.resources.displayMetrics.density
        val imeHeight = if (visible) (240f * density).toInt() else 0
        val insets = WindowInsets.Builder()
            .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, 0, 0, 0))
            .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, 0))
            .setInsets(WindowInsets.Type.systemBars(), Insets.of(0, 0, 0, 0))
            .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, imeHeight))
            .setVisible(WindowInsets.Type.statusBars(), false)
            .setVisible(WindowInsets.Type.navigationBars(), false)
            .setVisible(WindowInsets.Type.ime(), visible)
            .build()
        activity.window.decorView.dispatchApplyWindowInsets(insets)
        composeRule.waitForIdle()
    }
}
