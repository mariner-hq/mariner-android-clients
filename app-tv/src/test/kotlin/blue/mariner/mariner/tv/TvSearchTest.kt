package blue.mariner.mariner.tv

import android.content.Context
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.SearchResponse
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.tv.discovery.TvDiscoveryMapper
import blue.mariner.mariner.tv.discovery.TvEntryKind
import blue.mariner.mariner.tv.discovery.TvEntryUi
import blue.mariner.mariner.tv.discovery.TvPersonUi
import blue.mariner.mariner.tv.discovery.TvSearchResultState
import blue.mariner.mariner.tv.discovery.TvSearchUiState
import blue.mariner.mariner.tv.discovery.TvSearchViewModel
import blue.mariner.mariner.tv.error.TvErrorMessages
import java.net.ConnectException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
class TvSearchViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun createViewModel(
        gateway: FakeTvGateway = FakeTvGateway(),
        sessionGateway: FakeTvSessionGateway = FakeTvSessionGateway()
    ): TvSearchViewModel = TvSearchViewModel(
        gateway = gateway,
        sessionGateway = sessionGateway,
        mapper = TvDiscoveryMapper(context),
        errorMessages = TvErrorMessages(context),
        context = context
    )

    @Test
    fun `old search expiry cannot sign out a replacement sign in for the same user`() = runTest {
        val gateway = FakeTvGateway()
        val session = FakeTvSessionGateway()
        val release = CompletableDeferred<Unit>()
        gateway.searchHandler = { _, _, _, _ ->
            withContext(NonCancellable) { release.await() }
            throw MarinerError.Unauthorized()
        }
        val viewModel = createViewModel(gateway, session)
        viewModel.onQueryChange("Arrival")
        viewModel.submit()
        assertTrue(viewModel.uiState.value.result is TvSearchResultState.Loading)
        session.replaceSignIn()
        release.complete(Unit)
        testScheduler.advanceUntilIdle()
        assertEquals(0, session.unauthorizedCalls)
        assertEquals(TvSearchUiState(), viewModel.uiState.value)
        gateway.searchHandler = { _, _, _, _ -> sampleTvSearchResponse() }
        viewModel.onSuggestionClick("Arrival")
        assertTrue(viewModel.uiState.value.result is TvSearchResultState.Success)
    }

    @Test
    fun `search rejects late success when the client changes without a session emission`() =
        runTest {
            val gateway = FakeTvGateway()
            val session = FakeTvSessionGateway()
            session.replaceSignIn()
            val release = CompletableDeferred<Unit>()
            gateway.searchHandler = { _, _, _, _ ->
                release.await()
                sampleTvSearchResponse()
            }
            val viewModel = createViewModel(gateway, session)
            viewModel.onSuggestionClick("Arrival")
            assertTrue(viewModel.uiState.value.result is TvSearchResultState.Loading)
            session.replaceSignIn()
            release.complete(Unit)
            testScheduler.advanceUntilIdle()
            assertEquals(TvSearchUiState(), viewModel.uiState.value)
        }

    @Test
    fun `blank query stays idle without a request`() = runTest {
        val gateway = FakeTvGateway()
        val viewModel = createViewModel(gateway)
        viewModel.onQueryChange("   ")
        viewModel.submit()
        assertEquals(TvSearchResultState.Idle, viewModel.uiState.value.result)
        assertTrue(gateway.searchRequests.isEmpty())
    }

    @Test
    fun `submit loads items people and suggestion`() = runTest {
        val gateway = FakeTvGateway()
        gateway.searchHandler = { _, _, _, _ -> sampleTvSearchResponse() }
        val viewModel = createViewModel(gateway)
        viewModel.onQueryChange("Arrival")
        viewModel.submit()
        val success = viewModel.uiState.awaitTvState {
            it.result is TvSearchResultState.Success
        }.result as TvSearchResultState.Success
        assertEquals("Arrival", success.query)
        assertEquals(listOf("movie-1", "show-1"), success.items.map { it.id })
        assertEquals(listOf("person-1"), success.people.map { it.id })
        assertEquals("Arrival", success.suggestion)
        assertEquals(0, gateway.searchRequests.single().third.first)
        assertEquals(20, gateway.searchRequests.single().third.second)
    }

    @Test
    fun `query change fences stale in-flight response`() = runTest {
        val firstGate = CompletableDeferred<Unit>()
        val gateway = FakeTvGateway()
        var calls = 0
        gateway.searchHandler = { query, _, _, _ ->
            calls += 1
            if (query == "first") {
                firstGate.await()
                SearchResponse(
                    items = listOf(sampleTvMediaEntry(id = "old", title = "Old")),
                    total = 1
                )
            } else {
                SearchResponse(
                    items = listOf(sampleTvMediaEntry(id = "new", title = "New")),
                    total = 1
                )
            }
        }
        val viewModel = createViewModel(gateway)
        viewModel.onQueryChange("first")
        viewModel.submit()
        awaitTvCondition { calls == 1 }
        viewModel.onQueryChange("second")
        assertEquals(TvSearchResultState.Idle, viewModel.uiState.value.result)
        viewModel.submit()
        val success = viewModel.uiState.awaitTvState {
            (it.result as? TvSearchResultState.Success)?.query == "second"
        }.result as TvSearchResultState.Success
        assertEquals("new", success.items.single().id)

        firstGate.complete(Unit)
        val latest = viewModel.uiState.value.result as TvSearchResultState.Success
        assertEquals("second", latest.query)
        assertEquals("new", latest.items.single().id)
    }

    @Test
    fun `resubmitting the same query rejects late paging expiry and keeps typed spaces`() =
        runTest {
            val gateway = FakeTvGateway()
            val session = FakeTvSessionGateway()
            val release = CompletableDeferred<Unit>()
            var submissions = 0
            gateway.searchHandler = { _, _, offset, _ ->
                if (offset != 0) {
                    withContext(NonCancellable) { release.await() }
                    throw MarinerError.Unauthorized()
                }
                submissions++
                SearchResponse(
                    items = listOf(sampleTvMediaEntry(id = "movie-$submissions")),
                    total = 2,
                    limit = 1
                )
            }
            val viewModel = createViewModel(gateway, session)
            viewModel.onQueryChange("Arrival")
            viewModel.submit()
            viewModel.loadMore()
            viewModel.onQueryChange(" Arrival ")
            val busy = viewModel.uiState.value.result as TvSearchResultState.Success
            assertTrue(busy.isLoadingMore)
            viewModel.submit()
            release.complete(Unit)
            testScheduler.advanceUntilIdle()
            val current = viewModel.uiState.value
            assertEquals(" Arrival ", current.query)
            assertEquals(
                "movie-2",
                (current.result as TvSearchResultState.Success).items.single().id
            )
            assertEquals(listOf(0, 1, 0), gateway.searchRequests.map { it.third.first })
            assertEquals(0, session.unauthorizedCalls)
        }

    @Test
    fun `load more uses offset and appends distinct items and people`() = runTest {
        val gateway = FakeTvGateway()
        gateway.searchHandler = { _, _, offset, _ ->
            if (offset == 0) {
                SearchResponse(
                    items = listOf(sampleTvMediaEntry(id = "movie-1", title = "Arrival")),
                    people = listOf(
                        blue.mariner.mariner.core.api.Person(id = "p1", name = "Amy Adams")
                    ),
                    total = 3,
                    offset = 0,
                    limit = 2
                )
            } else {
                assertEquals(2, offset)
                SearchResponse(
                    items = listOf(
                        sampleTvMediaEntry(id = "movie-1", title = "Arrival"),
                        sampleTvMediaEntry(id = "movie-2", title = "Contact")
                    ),
                    people = listOf(
                        blue.mariner.mariner.core.api.Person(id = "p1", name = "Amy Adams"),
                        blue.mariner.mariner.core.api.Person(id = "p2", name = "Jodie Foster")
                    ),
                    total = 3,
                    offset = 2,
                    limit = 2
                )
            }
        }
        val viewModel = createViewModel(gateway)
        viewModel.onQueryChange("arrival")
        viewModel.submit()
        val first = viewModel.uiState.awaitTvState {
            it.result is TvSearchResultState.Success
        }.result as TvSearchResultState.Success
        assertTrue(first.hasMore)

        viewModel.loadMore()
        val second = viewModel.uiState.awaitTvState {
            val success = it.result as? TvSearchResultState.Success
            success != null && !success.isLoadingMore && success.items.size == 2
        }.result as TvSearchResultState.Success
        assertEquals(listOf("movie-1", "movie-2"), second.items.map { it.id })
        assertEquals(listOf("p1", "p2"), second.people.map { it.id })
        assertEquals(2, gateway.searchRequests.size)
    }

    @Test
    fun `request error retry load more error and unauthorized expiry`() = runTest {
        val gateway = FakeTvGateway()
        gateway.searchHandler = { _, _, _, _ ->
            throw MarinerError.Network(ConnectException("refused"))
        }
        val sessionGateway = FakeTvSessionGateway()
        val viewModel = createViewModel(gateway, sessionGateway)
        viewModel.onQueryChange("arrival")
        viewModel.submit()
        val error = viewModel.uiState.awaitTvState { it.result is TvSearchResultState.Error }
        assertEquals(
            context.getString(R.string.tvErrors_connect),
            (error.result as TvSearchResultState.Error).message
        )

        gateway.searchHandler = { _, _, _, _ -> sampleTvSearchResponse() }
        viewModel.retry()
        viewModel.uiState.awaitTvState { it.result is TvSearchResultState.Success }

        gateway.searchHandler = { _, _, offset, _ ->
            if (offset == 0) {
                SearchResponse(
                    items = listOf(sampleTvMediaEntry(id = "movie-1")),
                    total = 3,
                    offset = 0,
                    limit = 1
                )
            } else {
                throw MarinerError.Server(500)
            }
        }
        viewModel.submit()
        viewModel.uiState.awaitTvState { it.result is TvSearchResultState.Success }
        viewModel.loadMore()
        val loadMoreError = viewModel.uiState.awaitTvState {
            (it.result as? TvSearchResultState.Success)?.loadMoreError != null
        }.result as TvSearchResultState.Success
        assertEquals(
            context.getString(R.string.tvSearch_loadMoreFailed),
            loadMoreError.loadMoreError
        )
        assertEquals(1, loadMoreError.items.size)

        gateway.searchHandler = { _, _, _, _ -> throw MarinerError.Unauthorized() }
        viewModel.onQueryChange("other")
        viewModel.submit()
        awaitTvCondition { sessionGateway.unauthorizedCalls == 1 }
        assertEquals(TvSearchResultState.Idle, viewModel.uiState.value.result)
    }

    @Test
    fun `suggestion click updates query and submits`() = runTest {
        val gateway = FakeTvGateway()
        val viewModel = createViewModel(gateway)
        viewModel.onSuggestionClick("Arrival")
        viewModel.uiState.awaitTvState { it.result is TvSearchResultState.Success }
        assertEquals("Arrival", viewModel.uiState.value.query)
        assertEquals("Arrival", gateway.searchRequests.single().first)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp")
class TvSearchScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun searchModel() = TvSearchViewModel(
        FakeTvGateway(),
        FakeTvSessionGateway(),
        TvDiscoveryMapper(context),
        TvErrorMessages(context),
        context
    )

    @Test
    fun `delayed query echo preserves composing burst and immediate IME submission`() {
        val model = searchModel()
        var rendered by mutableStateOf(model.uiState.value)
        var host: View? = null
        var submitted: String? = null
        composeRule.setContent {
            host = LocalView.current
            MarinerTheme {
                SearchScreenFixture(
                    state = rendered,
                    onQueryChange = model::onQueryChange,
                    onSubmit = { submitted = model.uiState.value.query }
                )
            }
        }
        val field = composeRule.onNode(hasSetTextAction()).assertIsFocused()
        val ime = composeRule.runOnIdle {
            requireNotNull(requireNotNull(host).onCreateInputConnection(EditorInfo()))
        }
        composeRule.runOnIdle { assertTrue(ime.setComposingText("ar", 1)) }
        val delayed = composeRule.runOnIdle { model.uiState.value }
        assertEquals("ar", delayed.query)
        composeRule.runOnIdle {
            for (end in 3..7) {
                assertTrue(ime.setComposingText("arrival".take(end), 1))
            }
        }
        composeRule.runOnIdle {
            assertEquals("arrival", model.uiState.value.query)
            rendered = delayed
        }
        field.assertTextContains("arrival")
        composeRule.runOnIdle {
            assertTrue(ime.commitText("arrivals", 1))
            assertTrue(ime.performEditorAction(EditorInfo.IME_ACTION_SEARCH))
            assertEquals("arrivals", submitted)
        }
        field.assertTextContains("arrivals")
    }

    @Test
    fun `rapid keys clear and replacement reach model before screen catches up`() {
        val model = searchModel()
        var rendered by mutableStateOf(model.uiState.value)
        composeRule.setContent {
            MarinerTheme {
                SearchScreenFixture(state = rendered, onQueryChange = model::onQueryChange)
            }
        }
        val field = composeRule.onNode(hasSetTextAction()).assertIsFocused()
        field.performKeyInput {
            listOf(Key.A, Key.R, Key.R, Key.I, Key.V, Key.A, Key.L).forEach { pressKey(it) }
        }
        val delayed = composeRule.runOnIdle { model.uiState.value }
        assertEquals("arrival", delayed.query)
        field.performTextClearance()
        composeRule.runOnIdle { assertEquals("", model.uiState.value.query) }
        field.performTextReplacement("harbr")
        composeRule.runOnIdle {
            assertEquals("harbr", model.uiState.value.query)
            rendered = delayed
        }
        field.assertTextContains("harbr")
        composeRule.runOnIdle {
            model.onSuggestionClick("Harbor")
            rendered = model.uiState.value
        }
        field.assertTextContains("Harbor")
        composeRule.runOnIdle { rendered = TvSearchUiState() }
        field.assertTextContains("")
    }

    @Test
    fun `Back restores query and appended shelf at the same position without another page`() {
        val titles = List(12) { TvEntryUi("$it", TvEntryKind.Item, "Film $it") }
        var result by mutableStateOf(
            TvSearchResultState.Success(
                query = "Harbor",
                items = titles.take(6),
                nextOffset = 6,
                hasMore = true
            )
        )
        var showing by mutableStateOf(true)
        var calls = 0
        composeRule.setContent {
            MarinerTheme {
                val holder = rememberSaveableStateHolder()
                if (showing) {
                    holder.SaveableStateProvider("search") {
                        SearchScreenFixture(
                            state = TvSearchUiState(query = result.query, result = result),
                            onLoadMore = {
                                calls++
                                result = result.copy(items = titles, nextOffset = 12)
                            },
                            onOpenItem = { showing = false }
                        )
                    }
                }
            }
        }
        repeat(8) { composeRule.pressFocused(Key.DirectionRight) }
        val selected = composeRule.onNodeWithText("Film 8")
        val bounds = selected.assertIsFocused().getUnclippedBoundsInRoot()
        composeRule.pressFocused(Key.DirectionCenter)
        selected.assertDoesNotExist()
        composeRule.runOnIdle { showing = true }
        composeRule.onAllNodes(hasSetTextAction())[0].assertTextContains("Harbor")
        assertEquals(bounds, selected.assertIsFocused().getUnclippedBoundsInRoot())
        assertEquals(1, calls)
    }

    @Test
    fun `remote traverses lazy titles and read only people and retains deep focus during paging`() {
        var result by mutableStateOf(
            TvSearchResultState.Success(
                query = "Harbor",
                items = List(20) { TvEntryUi("$it", TvEntryKind.Item, "Film $it") },
                people = List(12) { TvPersonUi("$it", "Person $it") },
                hasMore = true
            )
        )
        val opened = mutableListOf<String>()
        composeRule.setContent {
            MarinerTheme {
                SearchScreenFixture(
                    state = TvSearchUiState(query = result.query, result = result),
                    onLoadMore = { result = result.copy(isLoadingMore = true) },
                    onOpenItem = { opened += it }
                )
            }
        }
        fun press(title: String, key: Key) {
            composeRule.onNodeWithText(title).assertIsFocused().performKeyInput { pressKey(key) }
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithText("Film 19").assertDoesNotExist()
        composeRule.onNodeWithText("Person 2").assertIsDisplayed()
        composeRule.onNodeWithText("Person 3").assertDoesNotExist()
        composeRule.captureTvPreview("tv-search", "titles.png", 960, 540, 4)
        composeRule.onNodeWithText("Person 11").assertDoesNotExist()
        repeat(19) { press("Film $it", Key.DirectionRight) }
        press("Film 19", Key.DirectionCenter)
        assertEquals(listOf("19"), opened)
        assertTrue(result.isLoadingMore)
        composeRule.onNodeWithText("Film 19").assertIsFocused()
        press("Film 19", Key.DirectionDown)
        composeRule.onNodeWithText("Person 2").assertHasNoClickAction()
        for (index in 2 until 11) press("Person $index", Key.DirectionRight)
        composeRule.onNodeWithText("Person 11").assertIsFocused().assertIsDisplayed()
        composeRule.runOnIdle {
            result = result.copy(isLoadingMore = false, loadMoreError = "Retry")
        }
        composeRule.onNodeWithText("Person 11").assertIsFocused().assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp", fontScale = 2f)
    fun `large RTL query keeps back and submit reachable in one row`() {
        var backs = 0
        composeRule.setContent {
            MarinerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    SearchScreenFixture(
                        state = TvSearchUiState(query = "الميناء"),
                        onBack = { backs += 1 }
                    )
                }
            }
        }
        val field = composeRule.onNode(hasSetTextAction()).assertIsFocused()
        val back = composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvCommon_back)
        )
        val submit = composeRule.onNodeWithText(context.getString(R.string.tvSearch_submit))
        val bounds = field.fetchSemanticsNode().boundsInRoot
        val start = back.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val end = submit.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(start.left >= bounds.right && end.right <= bounds.left)
        assertTrue(start.center.y in bounds.top..bounds.bottom)
        assertTrue(end.center.y in bounds.top..bounds.bottom)
        composeRule.captureTvPreview("tv-search", "rtl-200.png", 960, 540, 4)
        field.performKeyInput { pressKey(Key.DirectionUp) }
        back.assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        field.assertIsFocused().performKeyInput { pressKey(Key.DirectionUp) }
        back.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        assertEquals(1, backs)
    }

    @Test
    fun `initial screen focuses query and ime submits`() {
        var query by mutableStateOf(TvSearchUiState())
        var submits = 0
        composeRule.setContent {
            MarinerTheme {
                SearchScreenFixture(
                    state = query,
                    onQueryChange = { query = query.copy(query = it) },
                    onSubmit = { submits += 1 }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvSearch_initialTitle))
            .assertIsDisplayed()
        val field = composeRule.onAllNodes(hasSetTextAction())[0]
        field.assertIsFocused()
        field.performTextInput("Arrival")
        field.performImeAction()
        assertEquals("Arrival", query.query)
        assertEquals(1, submits)
    }

    @Test
    fun `success renders items people read only suggestion and paging actions`() {
        val mapper = TvDiscoveryMapper(context)
        val response = sampleTvSearchResponse()
        val success = TvSearchResultState.Success(
            query = "Arrival",
            items = response.items.mapNotNull(mapper::libraryEntry),
            people = response.people.mapNotNull(mapper::person),
            suggestion = "Arrival",
            total = 2,
            nextOffset = 2,
            hasMore = true
        )
        val openedItems = mutableListOf<String>()
        val openedShows = mutableListOf<String>()
        var loadMore = 0
        val suggested = mutableListOf<String>()
        composeRule.setContent {
            MarinerTheme {
                SearchScreenFixture(
                    state = TvSearchUiState(query = "Arr", result = success),
                    onLoadMore = { loadMore += 1 },
                    onSuggestionClick = { suggested += it },
                    onOpenItem = { openedItems += it },
                    onOpenShow = { openedShows += it }
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.tvSearch_suggestion, "Arrival"))
            .assertIsDisplayed()
        composeRule.captureTvPreview("tv-search", "suggestion.png", 960, 540, 4)
        val pager = composeRule.onNodeWithText(context.getString(R.string.tvCommon_loadMore))
        val screen = composeRule.onRoot().getUnclippedBoundsInRoot()
        assertTrue(pager.assertIsDisplayed().getUnclippedBoundsInRoot().bottom <= screen.bottom)
        composeRule.onNodeWithText(context.getString(R.string.tvSearch_peopleReadOnly))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Amy Adams").assertIsDisplayed()
        composeRule.onNodeWithText("Arrival").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("The Show").assertIsDisplayed().performClick()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_loadMore))
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.tvSearch_suggestion, "Arrival"))
            .performScrollTo()
            .performClick()
        assertEquals(listOf("movie-1"), openedItems)
        assertEquals(listOf("show-1"), openedShows)
        assertEquals(1, loadMore)
        assertEquals(listOf("Arrival"), suggested)
    }

    @Test
    fun `no results loading and error states render localized messages`() {
        var retries = 0
        var state by mutableStateOf(
            TvSearchUiState(query = "zzz", result = TvSearchResultState.Loading("zzz"))
        )
        composeRule.setContent {
            MarinerTheme {
                SearchScreenFixture(
                    state = state,
                    onRetry = { retries += 1 }
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.tvSearch_loading))
            .assertIsDisplayed()
        composeRule.runOnIdle {
            state = TvSearchUiState(
                query = "zzz",
                result = TvSearchResultState.Error(
                    query = "zzz",
                    message = context.getString(R.string.tvErrors_offline)
                )
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvSearch_errorTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_retry)).performClick()
        assertEquals(1, retries)
        composeRule.runOnIdle {
            state = TvSearchUiState(
                query = "zzz",
                result = TvSearchResultState.Success(query = "zzz")
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(
            context.getString(R.string.tvSearch_noResultsMessage, "zzz")
        ).assertIsDisplayed()
    }

    @Test
    fun `search focus moves to suggestion first result empty fallback and error retry`() {
        val mapper = TvDiscoveryMapper(context)
        val item = mapper.libraryEntry(sampleTvMediaEntry(id = "movie-1", title = "Arrival"))!!
        var state by mutableStateOf(
            TvSearchUiState(query = "Arr", result = TvSearchResultState.Idle)
        )
        composeRule.setContent {
            MarinerTheme {
                SearchScreenFixture(
                    state = state
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasSetTextAction())[0].assertIsFocused()

        composeRule.runOnIdle {
            state = state.copy(result = TvSearchResultState.Loading("Arr"))
        }
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasSetTextAction())[0].assertIsFocused()

        composeRule.runOnIdle {
            state = state.copy(
                result = TvSearchResultState.Success(
                    query = "Arr",
                    items = listOf(item),
                    suggestion = "Arrival"
                )
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvSearch_suggestion, "Arrival"))
            .assertIsFocused()

        composeRule.runOnIdle {
            state = state.copy(
                result = TvSearchResultState.Success(query = "Arr", items = listOf(item))
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Arrival").assertIsFocused()

        composeRule.runOnIdle {
            state = state.copy(
                query = "zzz",
                result = TvSearchResultState.Success(query = "zzz")
            )
        }
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasSetTextAction())[0].assertIsFocused()

        composeRule.runOnIdle {
            state = state.copy(
                result = TvSearchResultState.Error(
                    query = "zzz",
                    message = context.getString(R.string.tvErrors_offline)
                )
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_retry))
            .assertIsFocused()
    }

    @Test
    fun `search load more keeps focus accessible while busy and after completion`() {
        val mapper = TvDiscoveryMapper(context)
        val first = mapper.libraryEntry(sampleTvMediaEntry(id = "movie-1", title = "First"))!!
        val second = mapper.libraryEntry(sampleTvMediaEntry(id = "movie-2", title = "Second"))!!
        var state by mutableStateOf(
            TvSearchUiState(
                query = "movie",
                result = TvSearchResultState.Success(
                    query = "movie",
                    items = listOf(first),
                    total = 2,
                    nextOffset = 1,
                    hasMore = true
                )
            )
        )
        composeRule.setContent {
            MarinerTheme {
                SearchScreenFixture(
                    state = state,
                    onLoadMore = {
                        state = state.copy(
                            result = (state.result as TvSearchResultState.Success).copy(
                                isLoadingMore = true
                            )
                        )
                    }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("First").assertIsFocused()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_loadMore))
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_loadingMore))
            .assertIsNotEnabled()
        composeRule.onNodeWithText("First").assertIsFocused()

        composeRule.runOnIdle {
            state = state.copy(
                result = (state.result as TvSearchResultState.Success).copy(
                    items = listOf(first, second),
                    isLoadingMore = false,
                    nextOffset = 2
                )
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_loadMore))
            .assertIsFocused()
            .performClick()
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            state = state.copy(
                result = (state.result as TvSearchResultState.Success).copy(
                    items = listOf(first, second),
                    isLoadingMore = false,
                    hasMore = false
                )
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("First").assertIsFocused()
    }
}
