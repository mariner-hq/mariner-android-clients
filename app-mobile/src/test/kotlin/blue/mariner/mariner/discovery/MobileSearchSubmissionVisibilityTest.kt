package blue.mariner.mariner.discovery

import android.os.Looper
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextRange
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.navigation.DiscoveryNavigationState
import blue.mariner.mariner.navigation.DiscoveryShell
import blue.mariner.mariner.navigation.PrimaryDestination
import blue.mariner.mariner.visual.applyInsets
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlinx.coroutines.cancel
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
internal class MobileSearchSubmissionVisibilityTest : SearchImeFixture() {
    private enum class SubmitPath { Button, Ime }

    private class RecordingKeyboardController : SoftwareKeyboardController {
        var showCalls = 0
        var hideCalls = 0

        override fun show() {
            showCalls += 1
        }

        override fun hide() {
            hideCalls += 1
        }
    }

    private class SearchHarness {
        var uiState by mutableStateOf(SearchUiState())
        var submits = 0
        val openedItems = mutableListOf<String>()

        fun onQueryChange(value: String) {
            val current = uiState
            val submitted = when (val result = current.result) {
                SearchResultState.Idle -> null
                is SearchResultState.Loading -> result.query
                is SearchResultState.Success -> result.query
                is SearchResultState.Error -> result.query
            }
            uiState = if (value.trim() != submitted) {
                current.copy(query = value, result = SearchResultState.Idle)
            } else {
                current.copy(query = value)
            }
        }

        fun submit() {
            submits += 1
            val query = uiState.query.trim()
            uiState = uiState.copy(
                result = if (query.isEmpty()) {
                    SearchResultState.Idle
                } else {
                    SearchResultState.Loading(query)
                }
            )
        }

        fun completeSuccess(query: String) {
            uiState = uiState.copy(
                result = SearchResultState.Success(
                    query = query,
                    items = listOf(
                        DiscoveryEntryUi(
                            id = "item-1",
                            kind = DiscoveryEntryKind.Item,
                            title = "The Silent Orbit",
                            subtitle = "2024"
                        )
                    ),
                    total = 22,
                    nextOffset = 20,
                    hasMore = true
                )
            )
        }
    }

    private fun setSearchHarness(harness: SearchHarness, keyboard: RecordingKeyboardController) {
        val navState = mutableStateOf(
            DiscoveryNavigationState(selected = PrimaryDestination.Search)
        )
        composeRule.setContent {
            MarinerTheme {
                CompositionLocalProvider(
                    LocalSoftwareKeyboardController provides keyboard
                ) {
                    DiscoveryShell(
                        state = navState.value,
                        onSelectTab = { tab ->
                            navState.value = navState.value.copy(selected = tab)
                        }
                    ) {
                        TestSearch(
                            state = harness.uiState,
                            onQueryChange = harness::onQueryChange,
                            onSubmit = harness::submit,
                            onBack = null,
                            onOpenItem = { harness.openedItems += it }
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun contentViewport(statusDp: Int, navigationDp: Int, useRail: Boolean): Rect {
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        return if (useRail) {
            val rail = composeRule.onNodeWithTag("primary-navigation-rail")
                .fetchSemanticsNode().boundsInRoot
            Rect(
                left = rail.right,
                top = statusDp * density,
                right = root.right,
                bottom = root.bottom - navigationDp * density
            )
        } else {
            val navigation = composeRule.onNodeWithTag("primary-navigation-bottom")
                .fetchSemanticsNode().boundsInRoot
            Rect(
                left = root.left,
                top = statusDp * density,
                right = root.right,
                bottom = navigation.top
            )
        }
    }

    private fun assertFullyInside(trace: String, node: SemanticsNode, viewport: Rect) {
        val bounds = node.boundsInRoot
        val fullWidth = node.size.width.toFloat()
        val fullHeight = node.size.height.toFloat()
        assertTrue("$trace empty bounds=$bounds", bounds.width > 0f && bounds.height > 0f)
        assertTrue(
            "$trace clipped: bounds=$bounds full=${node.size}",
            abs(bounds.width - fullWidth) <= 1f && abs(bounds.height - fullHeight) <= 1f
        )
        assertTrue(
            "$trace outside viewport: bounds=$bounds viewport=$viewport",
            bounds.left >= viewport.left - 1f &&
                bounds.top >= viewport.top - 1f &&
                bounds.right <= viewport.right + 1f &&
                bounds.bottom <= viewport.bottom + 1f
        )
    }

    private fun typeQuery(trace: String, harness: SearchHarness) {
        val field = composeRule.onNodeWithTag("search-field")
        field.performClick()
        field.assertIsFocused()
        field.performTextInput("the")
        composeRule.waitForIdle()
        assertEquals("$trace query while typing", "the", harness.uiState.query)
        assertEquals("$trace editable text while typing", "the", searchText)
        assertEquals(
            "$trace selection while typing",
            TextRange(3, 3),
            searchSelection
        )
        field.assertIsFocused()
    }

    private fun submit(trace: String, path: SubmitPath, harness: SearchHarness) {
        when (path) {
            SubmitPath.Button -> composeRule.onNodeWithTag("search-submit")
                .assertIsDisplayed()
                .assertIsEnabled()
                .performClick()
            SubmitPath.Ime -> composeRule.onNodeWithTag("search-field")
                .assertIsFocused()
                .performImeAction()
        }
        composeRule.waitForIdle()
        assertEquals("$trace one submit callback", 1, harness.submits)
    }

    private fun animateImeDismissal(
        trace: String,
        harness: SearchHarness,
        keyboard: RecordingKeyboardController,
        statusDp: Int,
        navigationDp: Int,
        imeFrames: List<Int>
    ) {
        imeFrames.forEachIndexed { index, imeDp ->
            composeRule.applyInsets(statusDp = statusDp, navigationDp = navigationDp, imeDp = imeDp)
            val frameTrace = "$trace frame=$index ime=${imeDp}dp"
            val field = composeRule.onNodeWithTag("search-field")
            field.assertIsNotFocused()
            assertEquals("$frameTrace query retained", "the", harness.uiState.query)
            assertEquals(
                "$frameTrace editable text retained",
                "the",
                searchText
            )
            assertEquals(
                "$frameTrace selection retained",
                TextRange(3, 3),
                searchSelection
            )
            assertEquals("$frameTrace single submit", 1, harness.submits)
            assertEquals("$frameTrace keyboard hidden once", 1, keyboard.hideCalls)
            val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
            val imeTopPx = root.bottom - imeDp * density
            val minTargetPx = MarinerSpacing.minTouchTarget.value * density
            val fieldBounds = field.assertIsDisplayed()
                .fetchSemanticsNode().boundsInRoot
            val submitBounds = composeRule.onNodeWithTag("search-submit")
                .assertIsDisplayed()
                .fetchSemanticsNode().boundsInRoot
            assertTrue(
                "$frameTrace field collapsed: ${fieldBounds.height / density}dp",
                fieldBounds.height >= minTargetPx - 1f
            )
            assertTrue(
                "$frameTrace field below IME: $fieldBounds vs $imeTopPx",
                fieldBounds.bottom <= imeTopPx + 1f
            )
            assertTrue(
                "$frameTrace submit below IME: $submitBounds vs $imeTopPx",
                submitBounds.bottom <= imeTopPx + 1f
            )
        }
    }

    private fun verifyValidSubmission(
        path: SubmitPath,
        trace: String,
        statusDp: Int,
        navigationDp: Int,
        initialImeDp: Int,
        imeFrames: List<Int>,
        useRail: Boolean
    ) {
        val harness = SearchHarness()
        val keyboard = RecordingKeyboardController()
        setSearchHarness(harness, keyboard)

        val field = composeRule.onNodeWithTag("search-field")
        field.performClick()
        field.assertIsFocused()
        composeRule.applyInsets(
            statusDp = statusDp,
            navigationDp = navigationDp,
            imeDp = initialImeDp
        )
        field.assertIsFocused()
        typeQuery(trace, harness)
        assertEquals("$trace typing must not dismiss keyboard", 0, keyboard.hideCalls)

        if (useRail) {
            val fieldBounds = field.fetchSemanticsNode().boundsInRoot
            val submitBounds = composeRule.onNodeWithTag("search-submit")
                .assertIsDisplayed()
                .fetchSemanticsNode().boundsInRoot
            val headings = composeRule.onAllNodes(
                hasText(context.getString(R.string.search_title)) and
                    SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
            ).fetchSemanticsNodes().size
            assertEquals("$trace compact landscape title should yield", 0, headings)
            assertTrue(
                "$trace compact landscape controls should share a row: " +
                    "$fieldBounds vs $submitBounds",
                fieldBounds.right <= submitBounds.left + 1f &&
                    fieldBounds.top < submitBounds.bottom &&
                    submitBounds.top < fieldBounds.bottom
            )
        }

        submit(trace, path, harness)
        assertEquals("$trace keyboard hidden once", 1, keyboard.hideCalls)
        field.assertIsNotFocused()
        assertEquals("$trace query retained after submit", "the", harness.uiState.query)
        assertEquals(
            "$trace editable text retained after submit",
            "the",
            searchText
        )
        assertEquals(
            "$trace loading state submitted",
            SearchResultState.Loading("the"),
            harness.uiState.result
        )

        animateImeDismissal(
            trace = trace,
            harness = harness,
            keyboard = keyboard,
            statusDp = statusDp,
            navigationDp = navigationDp,
            imeFrames = imeFrames
        )

        val viewport = contentViewport(statusDp, navigationDp, useRail)
        val loading = composeRule.onNodeWithText(context.getString(R.string.search_loading))
            .assertIsDisplayed()
            .fetchSemanticsNode()
        assertFullyInside("$trace loading", loading, viewport)

        harness.completeSuccess("the")
        composeRule.waitForIdle()
        assertEquals("$trace query retained with results", "the", harness.uiState.query)

        val resultCount = composeRule.onNodeWithText(
            context.getString(R.string.search_resultCountShown, 1L)
        ).assertIsDisplayed().fetchSemanticsNode()
        assertFullyInside("$trace results heading", resultCount, viewport)
        assertTrue(
            "$trace must not expose media-only server total as visible count",
            composeRule.onAllNodesWithText(
                context.getString(R.string.search_resultCount, 22L)
            ).fetchSemanticsNodes().isEmpty()
        )

        composeRule.onNode(hasScrollToIndexAction())
            .performScrollToNode(hasText("The Silent Orbit"))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("The Silent Orbit")
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(
            "$trace item opens from visible results",
            listOf("item-1"),
            harness.openedItems
        )

        field.performClick()
        field.assertIsFocused()
        field.performTextInput("m")
        composeRule.waitForIdle()
        assertEquals("$trace immediate re-edit updates query", "them", harness.uiState.query)
        assertEquals(
            "$trace immediate re-edit updates text",
            "them",
            searchText
        )
        assertEquals(
            "$trace immediate re-edit selection",
            TextRange(4, 4),
            searchSelection
        )
        assertEquals(
            "$trace re-edit clears stale results",
            SearchResultState.Idle,
            harness.uiState.result
        )
        assertEquals("$trace re-edit does not resubmit", 1, harness.submits)
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp", fontScale = 2f)
    fun `portrait 200 percent button submit hides keyboard and reveals results`() {
        verifyValidSubmission(
            path = SubmitPath.Button,
            trace = "portrait-200-button",
            statusDp = 24,
            navigationDp = 0,
            initialImeDp = 299,
            imeFrames = listOf(299, 240, 180, 120, 60, 0),
            useRail = false
        )
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp", fontScale = 2f)
    fun `portrait 200 percent IME search submit hides keyboard and reveals results`() {
        verifyValidSubmission(
            path = SubmitPath.Ime,
            trace = "portrait-200-ime",
            statusDp = 24,
            navigationDp = 0,
            initialImeDp = 299,
            imeFrames = listOf(299, 240, 180, 120, 60, 0),
            useRail = false
        )
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `compact landscape button submit hides keyboard and reveals results`() {
        verifyValidSubmission(
            path = SubmitPath.Button,
            trace = "landscape-button",
            statusDp = 24,
            navigationDp = 24,
            initialImeDp = 239,
            imeFrames = listOf(239, 192, 168, 144, 120, 96, 48, 24, 0),
            useRail = true
        )
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `compact landscape IME search submit hides keyboard and reveals results`() {
        verifyValidSubmission(
            path = SubmitPath.Ime,
            trace = "landscape-ime",
            statusDp = 24,
            navigationDp = 24,
            initialImeDp = 239,
            imeFrames = listOf(239, 192, 168, 144, 120, 96, 48, 24, 0),
            useRail = true
        )
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp", fontScale = 2f)
    fun `compact landscape 200 percent IME search submit hides keyboard and reveals results`() {
        verifyValidSubmission(
            path = SubmitPath.Ime,
            trace = "landscape-200-ime",
            statusDp = 24,
            navigationDp = 24,
            initialImeDp = 239,
            imeFrames = listOf(239, 192, 168, 144, 120, 96, 48, 24, 0),
            useRail = true
        )
    }

    @Test
    @Config(qualifiers = "fr-w360dp-h640dp")
    fun `french phone button submit hides keyboard and reveals results`() {
        verifyValidSubmission(
            path = SubmitPath.Button,
            trace = "french-button",
            statusDp = 24,
            navigationDp = 0,
            initialImeDp = 299,
            imeFrames = listOf(299, 240, 180, 120, 60, 0),
            useRail = false
        )
    }

    @Test
    @Config(qualifiers = "fr-w360dp-h640dp")
    fun `french phone IME search submit hides keyboard and reveals results`() {
        verifyValidSubmission(
            path = SubmitPath.Ime,
            trace = "french-ime",
            statusDp = 24,
            navigationDp = 0,
            initialImeDp = 299,
            imeFrames = listOf(299, 240, 180, 120, 60, 0),
            useRail = false
        )
    }

    @Test
    fun `button accepts the latest edit before the next frame and resubmits after results`() {
        verifySameFrameSubmit(SubmitPath.Button)
    }

    @Test
    fun `IME accepts the latest edit before the next frame and resubmits after results`() {
        verifySameFrameSubmit(SubmitPath.Ime)
    }

    private fun withSearchRoute(
        test: (FakeDiscoveryGateway, SearchViewModel, RecordingKeyboardController) -> Unit
    ) {
        val gateway = FakeDiscoveryGateway()
        val model = SearchViewModel(
            gateway,
            FakeSessionGateway(),
            DiscoveryContentMapper(context),
            MarinerErrorMessages(context),
            context
        )
        val keyboard = RecordingKeyboardController()
        try {
            composeRule.setContent {
                MarinerTheme {
                    CompositionLocalProvider(LocalSoftwareKeyboardController provides keyboard) {
                        SearchRoute(onOpenItem = {}, onOpenShow = {}, viewModel = model)
                    }
                }
            }
            test(gateway, model, keyboard)
        } finally {
            composeRule.mainClock.autoAdvance = true
            model.viewModelScope.cancel()
        }
    }

    @Test
    fun `IME replacement while loading submits only the new text and respects a blank edit`() {
        withSearchRoute { gateway, model, keyboard ->
            val gate = SearchRequestGate()
            gateway.searchHandler = { query, _, _, _ ->
                if (query == "first") gate.pause()
                searchPage()
            }
            val field = composeRule.onNodeWithTag("search-field")
            field.performClick().performTextInput("first")
            composeRule.waitForIdle()
            field.performImeAction()
            composeRule.waitForIdle()
            assertEquals(1, keyboard.hideCalls)
            assertTrue(model.uiState.value.result is SearchResultState.Loading)
            field.performClick().assertIsFocused()
            composeRule.mainClock.autoAdvance = false
            field.performTextReplacement("second")
            field.performImeAction()
            assertEquals(2, keyboard.hideCalls)
            composeRule.mainClock.autoAdvance = true
            gate.resume()
            composeRule.waitForIdle()
            field.assertIsNotFocused()
            field.performClick().assertIsFocused()
            composeRule.mainClock.autoAdvance = false
            field.performTextReplacement("  ")
            field.performImeAction()
            composeRule.mainClock.autoAdvance = true
            composeRule.waitForIdle()
            field.assertIsFocused()
            assertEquals(2, keyboard.hideCalls)
            assertEquals(listOf("first", "second"), gateway.searchRequests.map { it.first })
        }
    }

    @Test
    fun `button press crossing the debounce dismisses editing without a second request`() {
        withSearchRoute { gateway, model, keyboard ->
            val gate = SearchRequestGate()
            gateway.searchHandler = { _, _, _, _ ->
                gate.pause()
                searchPage()
            }
            val field = composeRule.onNodeWithTag("search-field")
            field.performClick().performTextInput("arrival")
            composeRule.waitForIdle()
            val button = composeRule.onNodeWithTag("search-submit")
            button.assertIsEnabled().performTouchInput { down(center) }
            shadowOf(Looper.getMainLooper()).idleFor(300, TimeUnit.MILLISECONDS)
            composeRule.waitForIdle()
            assertTrue(model.uiState.value.result is SearchResultState.Loading)
            button.performTouchInput { up() }
            composeRule.waitForIdle()
            assertEquals(1, keyboard.hideCalls)
            field.assertIsNotFocused()
            button.assertIsNotEnabled()
            gate.resume()
            composeRule.waitForIdle()
            assertEquals(listOf("arrival"), gateway.searchRequests.map { it.first })
        }
    }

    private fun verifySameFrameSubmit(path: SubmitPath) {
        withSearchRoute { gateway, model, keyboard ->
            val field = composeRule.onNodeWithTag("search-field")
            fun submitCurrent() {
                when (path) {
                    SubmitPath.Button -> composeRule.onNodeWithTag("search-submit")
                        .performSemanticsAction(SemanticsActions.OnClick)
                    SubmitPath.Ime -> field.performImeAction()
                }
            }
            field.performClick().assertIsFocused()
            composeRule.mainClock.autoAdvance = false
            field.performTextInput("arrival")
            assertEquals("arrival", model.uiState.value.query)
            submitCurrent()
            assertEquals(1, keyboard.hideCalls)
            composeRule.mainClock.autoAdvance = true
            composeRule.waitForIdle()
            field.assertIsNotFocused()
            assertTrue(model.uiState.value.result is SearchResultState.Success)
            field.performClick().assertIsFocused()
            submitCurrent()
            composeRule.waitForIdle()
            field.assertIsNotFocused()
            assertEquals(2, keyboard.hideCalls)
            assertEquals(listOf("arrival", "arrival"), gateway.searchRequests.map { it.first })
        }
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp", fontScale = 2f)
    fun `blank submission keeps editing focus selection query and keyboard`() {
        val harness = SearchHarness()
        val keyboard = RecordingKeyboardController()
        setSearchHarness(harness, keyboard)

        val field = composeRule.onNodeWithTag("search-field")
        field.performClick()
        field.assertIsFocused()
        composeRule.applyInsets(statusDp = 24, navigationDp = 0, imeDp = 299)
        field.performTextInput("   ")
        composeRule.waitForIdle()
        assertEquals("   ", searchText)
        assertEquals(TextRange(3, 3), searchSelection)

        field.performImeAction()
        composeRule.waitForIdle()
        assertEquals(0, keyboard.hideCalls)
        assertEquals(0, harness.submits)
        field.assertIsFocused()
        assertEquals("   ", harness.uiState.query)
        assertEquals("   ", searchText)
        assertEquals(TextRange(3, 3), searchSelection)

        composeRule.onNodeWithTag("search-submit")
            .assertIsEnabled()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(0, keyboard.hideCalls)
        assertEquals(0, harness.submits)
        field.assertIsFocused()
        assertEquals("   ", harness.uiState.query)
        assertEquals("   ", searchText)
        assertEquals(TextRange(3, 3), searchSelection)
        assertEquals(SearchResultState.Idle, harness.uiState.result)
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp")
    fun `loading state ignores duplicate IME search and keeps submit disabled`() {
        val harness = SearchHarness()
        harness.uiState = SearchUiState(
            query = "the",
            result = SearchResultState.Loading("the")
        )
        val keyboard = RecordingKeyboardController()
        setSearchHarness(harness, keyboard)
        composeRule.applyInsets(statusDp = 24, navigationDp = 0, imeDp = 299)

        val field = composeRule.onNodeWithTag("search-field")
        field.performClick()
        field.assertIsFocused()
        field.performImeAction()
        composeRule.waitForIdle()
        assertEquals("dup submit", 0, harness.submits)
        assertEquals("keyboard stays", 0, keyboard.hideCalls)
        field.assertIsFocused()
        composeRule.onNodeWithTag("search-submit").assertIsNotEnabled()
        assertEquals(SearchResultState.Loading("the"), harness.uiState.result)
    }
}
