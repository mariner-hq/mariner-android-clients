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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PaginatedLibraryEntries
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.tv.browse.TvBrowseUiState
import blue.mariner.mariner.tv.browse.TvBrowseViewModel
import blue.mariner.mariner.tv.browse.TvEntriesState
import blue.mariner.mariner.tv.browse.TvLibrariesState
import blue.mariner.mariner.tv.browse.TvLibraryUi
import blue.mariner.mariner.tv.discovery.TvDiscoveryMapper
import blue.mariner.mariner.tv.discovery.TvEntryKind
import blue.mariner.mariner.tv.discovery.TvEntryUi
import blue.mariner.mariner.tv.error.TvErrorMessages
import blue.mariner.mariner.tv.navigation.TvDestination
import blue.mariner.mariner.tv.navigation.TvNavigationShell
import blue.mariner.mariner.tv.navigation.TvPrimaryDestination
import blue.mariner.mariner.tv.navigation.contentFrame
import blue.mariner.mariner.tv.navigation.railItemTag
import java.net.ConnectException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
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
class TvBrowseViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun createViewModel(
        gateway: FakeTvGateway = FakeTvGateway(),
        sessionGateway: FakeTvSessionGateway = FakeTvSessionGateway()
    ): TvBrowseViewModel = TvBrowseViewModel(
        gateway = gateway,
        sessionGateway = sessionGateway,
        discoveryMapper = TvDiscoveryMapper(context),
        errorMessages = TvErrorMessages(context),
        context = context
    )

    private suspend fun TvBrowseViewModel.openFirstLibrary() {
        loadLibraries()
        val state = uiState.awaitTvState { it.libraries is TvLibrariesState.Loaded }
        openLibrary((state.libraries as TvLibrariesState.Loaded).libraries.first())
    }

    @Test
    fun `same user sign in discards both pending browse lists and allows a fresh load`() = runTest {
        val session = FakeTvSessionGateway()
        val gateway = FakeTvGateway()
        val viewModel = createViewModel(gateway, session)
        viewModel.loadLibraries()
        val initial = viewModel.uiState.value.libraries as TvLibrariesState.Loaded
        val release = CompletableDeferred<Unit>()
        gateway.homeHandler = {
            withContext(NonCancellable) { release.await() }
            sampleTvHome()
        }
        gateway.browseHandler = {
            withContext(NonCancellable) { release.await() }
            throw MarinerError.Unauthorized()
        }
        viewModel.refreshLibraries()
        viewModel.openLibrary(initial.libraries.first())
        assertTrue((viewModel.uiState.value.libraries as TvLibrariesState.Loaded).isRefreshing)
        assertEquals(TvEntriesState.Loading, viewModel.uiState.value.entries)
        session.replaceSignIn()
        release.complete(Unit)
        testScheduler.advanceUntilIdle()
        assertEquals(0, session.unauthorizedCalls)
        assertEquals(TvBrowseUiState(), viewModel.uiState.value)
        viewModel.loadLibraries()
        assertEquals(initial, viewModel.uiState.value.libraries)
    }

    @Test
    fun `recent artwork candidates stay with their own library`() = runTest {
        val gateway = FakeTvGateway()
        val home = sampleTvHome()
        val row = home.recentlyAdded.single()
        val entry = row.recentlyAdded.single()
        val media = requireNotNull(entry.item).copy(
            backdropUrl = "/backdrop.webp",
            posterUrl = "/poster.webp"
        )
        val recent = row.copy(recentlyAdded = listOf(entry.copy(item = media)))
        gateway.homeHandler = { home.copy(recentlyAdded = listOf(recent)) }
        val viewModel = createViewModel(gateway)
        viewModel.loadLibraries()
        val loaded = viewModel.uiState.awaitTvState {
            it.libraries is TvLibrariesState.Loaded
        }.libraries as TvLibrariesState.Loaded
        assertEquals(
            listOf("/backdrop.webp", "/poster.webp"),
            loaded.libraries.first().coverCandidates
        )
        assertTrue(loaded.libraries.last().coverCandidates.isEmpty())
        assertTrue(gateway.browseRequests.isEmpty())
    }

    @Test
    fun `lists libraries from home and browses selected library with scope kind and id`() =
        runTest {
            val gateway = FakeTvGateway()
            val viewModel = createViewModel(gateway)
            viewModel.loadLibraries()
            val librariesState = viewModel.uiState.awaitTvState {
                it.libraries is TvLibrariesState.Loaded
            }.libraries as TvLibrariesState.Loaded
            assertEquals(listOf("Movies", "Series"), librariesState.libraries.map { it.name })
            assertEquals("Items: 4", librariesState.libraries[0].countLabel)
            assertEquals("Shows: 2", librariesState.libraries[1].countLabel)

            viewModel.openLibrary(librariesState.libraries[0])
            val entriesState = viewModel.uiState.awaitTvState {
                it.entries is TvEntriesState.Loaded
            }
            val request = gateway.browseRequests.single()
            assertEquals("library", request.scope.kind)
            assertEquals("lib-movies", request.scope.id)
            assertEquals(0L, request.offset)
            assertEquals(24L, request.limit)
            val loaded = entriesState.entries as TvEntriesState.Loaded
            assertEquals(listOf("lib-movies-movie"), loaded.entries.map { it.id })
            assertEquals(TvEntryKind.Item, loaded.entries.single().kind)
            assertTrue(viewModel.uiState.value.selectedLibrary != null)

            viewModel.closeLibrary()
            assertEquals(null, viewModel.uiState.value.selectedLibrary)
            assertTrue(viewModel.uiState.value.entries is TvEntriesState.None)
        }

    @Test
    fun `opening entries leaves the library refresh active and ignores duplicate library ids`() =
        runTest {
            val gateway = FakeTvGateway()
            val viewModel = createViewModel(gateway)
            viewModel.loadLibraries()
            val initial = viewModel.uiState.value.libraries as TvLibrariesState.Loaded
            val release = CompletableDeferred<Unit>()
            gateway.homeHandler = {
                release.await()
                val home = sampleTvHome()
                home.copy(libraries = home.libraries + home.libraries.first())
            }
            viewModel.refreshLibraries()
            viewModel.openLibrary(initial.libraries.first())
            val browsing = viewModel.uiState.value
            assertTrue((browsing.libraries as TvLibrariesState.Loaded).isRefreshing)
            assertTrue(browsing.entries is TvEntriesState.Loaded)
            release.complete(Unit)
            viewModel.uiState.awaitTvState { it.libraries == initial }
            assertEquals(browsing.entries, viewModel.uiState.value.entries)
        }

    @Test
    fun `failed refresh during pagination keeps entries and allows retrying the cursor`() =
        runTest {
            val gateway = FakeTvGateway()
            val cancelled = CompletableDeferred<Unit>()
            gateway.browseHandler = { request ->
                when {
                    !cancelled.isCompleted && request.cursor == null -> PaginatedLibraryEntries(
                        items = listOf(sampleTvMediaEntry(id = "first")),
                        nextCursor = "next",
                        limit = 1,
                        total = 2
                    )
                    !cancelled.isCompleted -> try {
                        awaitCancellation()
                    } finally {
                        cancelled.complete(Unit)
                    }
                    request.cursor == null -> throw MarinerError.Server(503)
                    else -> PaginatedLibraryEntries(
                        items = listOf(sampleTvMediaEntry(id = "last")),
                        offset = 1,
                        limit = 1,
                        total = 2
                    )
                }
            }
            val viewModel = createViewModel(gateway)
            viewModel.openFirstLibrary()
            viewModel.loadMore()
            viewModel.refreshEntries()
            val failed = viewModel.uiState.value.entries as TvEntriesState.Loaded
            assertTrue(cancelled.isCompleted)
            assertTrue(failed.refreshError != null)
            assertFalse(failed.isLoadingMore)
            viewModel.loadMore()
            val loaded = viewModel.uiState.value.entries as TvEntriesState.Loaded
            assertEquals(listOf("first", "last"), loaded.entries.map { it.id })
            assertEquals(
                listOf(null, "next", null, "next"),
                gateway.browseRequests.map {
                    it.cursor
                }
            )
        }

    @Test
    fun `refresh rejects repeated activation and paging until settled`() = runTest {
        val gateway = FakeTvGateway()
        val release = CompletableDeferred<Unit>()
        gateway.browseHandler = {
            if (gateway.browseRequests.size > 1) release.await()
            PaginatedLibraryEntries(
                items = listOf(sampleTvMediaEntry(id = "movie")),
                limit = 1,
                total = 2
            )
        }
        val model = createViewModel(gateway)
        model.openFirstLibrary()
        repeat(3) {
            model.refreshEntries()
            model.retryEntries()
            model.loadMore()
        }
        assertEquals(2, gateway.browseRequests.size)
        assertTrue((model.uiState.value.entries as TvEntriesState.Loaded).isRefreshing)
        release.complete(Unit)
        testScheduler.advanceUntilIdle()
        assertFalse((model.uiState.value.entries as TvEntriesState.Loaded).isRefreshing)
    }

    @Test
    fun `a repeated cursor stops automatic and manual paging`() = runTest {
        val gateway = FakeTvGateway()
        gateway.browseHandler = {
            PaginatedLibraryEntries(
                items = listOf(sampleTvMediaEntry(id = "movie")),
                nextCursor = "stuck",
                limit = 1,
                total = 100
            )
        }
        val model = createViewModel(gateway)
        model.openFirstLibrary()
        repeat(3) { model.loadMore() }
        assertEquals(2, gateway.browseRequests.size)
        assertFalse((model.uiState.value.entries as TvEntriesState.Loaded).hasMore)
    }

    @Test
    fun `browse paging uses next cursor and merges distinct entries`() = runTest {
        val gateway = FakeTvGateway()
        var call = 0
        gateway.browseHandler = { request ->
            call += 1
            if (call == 1) {
                PaginatedLibraryEntries(
                    items = listOf(
                        sampleTvMediaEntry(id = "movie-1", title = "First"),
                        sampleTvMediaEntry(id = "movie-1", title = "Duplicate"),
                        sampleTvShowEntry(id = "show-1", title = "Show")
                    ),
                    total = 4,
                    offset = 0,
                    limit = 2,
                    nextCursor = "cursor-1"
                )
            } else {
                assertEquals("cursor-1", request.cursor)
                assertEquals(null, request.offset)
                PaginatedLibraryEntries(
                    items = listOf(
                        sampleTvMediaEntry(id = "movie-1", title = "First"),
                        sampleTvMediaEntry(id = "movie-2", title = "Second")
                    ),
                    total = 4,
                    offset = 2,
                    limit = 2
                )
            }
        }
        val viewModel = createViewModel(gateway)
        viewModel.openFirstLibrary()
        val first = viewModel.uiState.awaitTvState {
            (it.entries as? TvEntriesState.Loaded)?.entries?.size == 2
        }.entries as TvEntriesState.Loaded
        assertTrue(first.hasMore)
        assertEquals("cursor-1", first.nextCursor)

        viewModel.loadMore()
        val second = viewModel.uiState.awaitTvState {
            (it.entries as? TvEntriesState.Loaded)?.entries?.size == 3 &&
                !it.entries.isLoadingMore
        }.entries as TvEntriesState.Loaded
        assertEquals(listOf("movie-1", "show-1", "movie-2"), second.entries.map { it.id })
        assertFalse(second.hasMore)
        assertEquals(2, gateway.browseRequests.size)
    }

    @Test
    fun `library load failure shows localized error and retry recovers`() = runTest {
        val gateway = FakeTvGateway()
        gateway.homeHandler = { throw MarinerError.Network(ConnectException("refused")) }
        val viewModel = createViewModel(gateway)
        viewModel.loadLibraries()
        val error = viewModel.uiState.awaitTvState { it.libraries is TvLibrariesState.Error }
        assertEquals(
            context.getString(R.string.tvErrors_connect),
            (error.libraries as TvLibrariesState.Error).message
        )

        gateway.homeHandler = { sampleTvHome() }
        viewModel.retryLibraries()
        val loaded = viewModel.uiState.awaitTvState { it.libraries is TvLibrariesState.Loaded }
        assertEquals(2, (loaded.libraries as TvLibrariesState.Loaded).libraries.size)
    }

    @Test
    fun `library refresh failure keeps loaded libraries with refresh error`() = runTest {
        val gateway = FakeTvGateway()
        val viewModel = createViewModel(gateway)
        viewModel.loadLibraries()
        viewModel.uiState.awaitTvState { it.libraries is TvLibrariesState.Loaded }

        gateway.homeHandler = { throw MarinerError.Network(ConnectException("offline")) }
        viewModel.refreshLibraries()
        val state = viewModel.uiState.awaitTvState {
            (it.libraries as? TvLibrariesState.Loaded)?.refreshError != null
        }.libraries as TvLibrariesState.Loaded
        assertEquals(context.getString(R.string.tvBrowse_refreshFailed), state.refreshError)
        assertEquals(2, state.libraries.size)
    }

    @Test
    fun `entry load failure retry and unauthorized route expiry`() = runTest {
        val gateway = FakeTvGateway()
        gateway.browseHandler = { throw MarinerError.Server(500) }
        val sessionGateway = FakeTvSessionGateway()
        val viewModel = createViewModel(gateway, sessionGateway)
        viewModel.openFirstLibrary()
        val error = viewModel.uiState.awaitTvState { it.entries is TvEntriesState.Error }
        assertEquals(
            context.getString(R.string.tvErrors_requestFailed),
            (error.entries as TvEntriesState.Error).message
        )

        gateway.browseHandler = { request ->
            PaginatedLibraryEntries(
                items = listOf(sampleTvMediaEntry(id = "recovered")),
                total = 1,
                offset = request.offset ?: 0,
                limit = request.limit ?: 24
            )
        }
        viewModel.retryEntries()
        val loaded = viewModel.uiState.awaitTvState { it.entries is TvEntriesState.Loaded }
        assertEquals("recovered", (loaded.entries as TvEntriesState.Loaded).entries.single().id)

        gateway.browseHandler = { throw MarinerError.Unauthorized() }
        viewModel.refreshEntries()
        awaitTvCondition { sessionGateway.unauthorizedCalls == 1 }
        assertEquals(null, viewModel.uiState.value.selectedLibrary)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp")
class TvBrowseScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `libraries list focuses first library and opens entries`() {
        val library = TvLibraryUi("lib-1", "Movies", "movie", "Movies", "Items: 4")
        val opened = mutableListOf<String>()
        composeRule.setContent {
            MarinerTheme {
                BrowseScreenFixture(
                    state = TvBrowseUiState(
                        libraries = TvLibrariesState.Loaded(
                            listOf(
                                library,
                                TvLibraryUi("lib-2", "Series", "tv", "TV shows", "Shows: 2"),
                                TvLibraryUi("lib-3", "Music", "audio", "Music", "Items: 7")
                            )
                        ),
                        entries = TvEntriesState.None
                    ),
                    onOpenLibrary = { opened += it.id }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.captureTvPreview("tv-browse", "libraries.png", 960, 540, 4)
        composeRule.onAllNodesWithText("Movies", useUnmergedTree = true).assertCountEquals(1)
        composeRule.onNodeWithContentDescription("TV shows", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithText("Shows: 2").assertIsDisplayed()
        composeRule.onNodeWithText("Music").assertIsDisplayed()
        composeRule.onNodeWithText("Movies").assertIsDisplayed().assertIsFocused()
        composeRule.onNodeWithText("Items: 4").assertIsDisplayed()
        composeRule.onNodeWithText("Movies").performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        composeRule.waitForIdle()
        assertEquals(listOf("lib-1"), opened)
    }

    @Test
    fun `remote advances once per page and Back restores the viewport without fetching`() {
        val cards = List(36) { TvEntryUi("$it", TvEntryKind.Item, "Movie $it") }
        var page by mutableStateOf(TvEntriesState.Loaded(cards.take(16), 60, 16, true))
        var showing by mutableStateOf(true)
        var calls = 0
        composeRule.setContent {
            MarinerTheme {
                val holder = rememberSaveableStateHolder()
                if (showing) {
                    holder.SaveableStateProvider("browse") {
                        BrowseScreenFixture(
                            state = cardGrid(page.entries).copy(entries = page),
                            onLoadMore = {
                                calls++
                                page = page.copy(isLoadingMore = true)
                            }
                        )
                    }
                } else {
                    Text("Detail")
                }
            }
        }
        composeRule.onNodeWithText("Movie 0").assertIsFocused()
        assertEquals(0, calls)
        repeat(6) { if (calls == 0) composeRule.pressFocused(Key.DirectionDown) }
        assertEquals(1, calls)
        composeRule.pressFocused(Key.DirectionRight)
        val focused = composeRule.onNode(isFocused()).getUnclippedBoundsInRoot()
        composeRule.runOnIdle {
            page = TvEntriesState.Loaded(cards, 60, 36, true)
        }
        assertEquals(focused, composeRule.onNode(isFocused()).getUnclippedBoundsInRoot())
        composeRule.runOnIdle { showing = false }
        composeRule.onNodeWithText("Detail").assertExists()
        composeRule.runOnIdle { showing = true }
        assertEquals(focused, composeRule.onNode(isFocused()).getUnclippedBoundsInRoot())
        assertEquals(1, calls)
        repeat(8) { if (calls == 1) composeRule.pressFocused(Key.DirectionDown) }
        assertEquals(2, calls)
        composeRule.runOnIdle {
            page = page.copy(isLoadingMore = false, loadMoreError = "Retry")
        }
        composeRule.pressFocused(Key.DirectionUp)
        composeRule.pressFocused(Key.DirectionDown)
        assertEquals(2, calls)
    }

    @Test
    fun `entries open item and show and expose load more`() {
        val entryItem = TvEntryUi("item-1", TvEntryKind.Item, "Arrival")
        val entryShow = TvEntryUi("show-1", TvEntryKind.Show, "The Show")
        val items = mutableListOf<String>()
        val shows = mutableListOf<String>()
        var loadMore = 0
        composeRule.setContent {
            MarinerTheme {
                BrowseScreenFixture(
                    state = TvBrowseUiState(
                        libraries = TvLibrariesState.Loaded(emptyList()),
                        selectedLibrary = TvLibraryUi(
                            "lib-1",
                            "Movies",
                            "movie",
                            "Movies",
                            "Items: 2"
                        ),
                        entries = TvEntriesState.Loaded(
                            entries = listOf(entryItem, entryShow),
                            total = 4,
                            nextOffset = 2,
                            hasMore = true,
                            nextCursor = "next"
                        )
                    ),
                    onLoadMore = { loadMore += 1 },
                    onOpenItem = { items += it },
                    onOpenShow = { shows += it }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Arrival").assertIsDisplayed().assertIsFocused()
        composeRule.onNodeWithText("Arrival").performClick()
        composeRule.onNodeWithText("The Show").performClick()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_loadMore)).performClick()
        assertEquals(listOf("item-1"), items)
        assertEquals(listOf("show-1"), shows)
        assertEquals(1, loadMore)
    }

    @Test
    fun `a filtered page with more entries keeps the next page reachable`() {
        var calls = 0
        val page = TvEntriesState.Loaded(emptyList(), 40, 24, true)
        composeRule.setContent {
            MarinerTheme {
                BrowseScreenFixture(
                    state = cardGrid(emptyList()).copy(entries = page),
                    onLoadMore = { calls++ }
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_loadMore)).assertIsFocused()
        composeRule.pressFocused(Key.DirectionCenter)
        assertEquals(1, calls)
    }

    @Test
    fun `empty entries state shows refresh and back callback works`() {
        var backs = 0
        var refresh = 0
        composeRule.setContent {
            MarinerTheme {
                BrowseScreenFixture(
                    state = cardGrid(emptyList(), countLabel = "Items: 0"),
                    onBack = { backs += 1 },
                    onRefreshEntries = { refresh += 1 }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvBrowse_emptyTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_refresh))
            .assertIsFocused()
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_back)).performClick()
        assertEquals(1, refresh)
        assertEquals(1, backs)
    }

    @Test
    fun `empty libraries state focuses refresh`() {
        var refresh = 0
        composeRule.setContent {
            MarinerTheme {
                BrowseScreenFixture(
                    state = TvBrowseUiState(
                        libraries = TvLibrariesState.Loaded(emptyList())
                    ),
                    onRefreshLibraries = { refresh += 1 }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvBrowse_emptyLibrariesTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_refresh))
            .assertIsFocused()
            .performClick()
        assertEquals(1, refresh)
    }

    @Test
    fun `browse restores last focused library on re-entry`() {
        val first = TvLibraryUi("lib-1", "Movies", "movie", "Movies", "Items: 4")
        val second = TvLibraryUi("lib-2", "Series", "tv", "TV shows", "Shows: 2")
        var selected by mutableStateOf<TvLibraryUi?>(null)
        var libraries by mutableStateOf(listOf(first, second))
        assertBrowseReentry("Movies", "Series") {
            BrowseScreenFixture(
                state = TvBrowseUiState(
                    libraries = TvLibrariesState.Loaded(libraries),
                    selectedLibrary = selected
                ),
                onOpenLibrary = { selected = it }
            )
        }
        composeRule.onNodeWithText("Series").assertIsFocused().performClick()
        composeRule.runOnIdle {
            assertEquals(second, selected)
            libraries = List(30) { first.copy(id = "new-$it", name = "New $it") } + second
            selected = null
        }
        composeRule.onNodeWithText("Series").assertIsDisplayed().assertIsFocused()
        composeRule.runOnIdle { libraries = listOf(first) }
        composeRule.onNodeWithText("Movies").assertIsDisplayed().assertIsFocused()
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp-mdpi", fontScale = 2f)
    fun `rtl library paging failure restores remote retry and final page restores entry`() {
        val first = TvEntryUi("1", TvEntryKind.Item, "الميناء")
        val second = TvEntryUi("2", TvEntryKind.Item, "البحر")
        var entries by mutableStateOf(TvEntriesState.Loaded(listOf(first), 2, 1, true))
        val error = context.getString(R.string.tvBrowse_loadMoreFailed)
        var requests = 0
        startPaging(rtl = true, entries = { entries }) {
            requests++
            entries = entries.copy(isLoadingMore = true, loadMoreError = null)
        }
        assertEquals(1, requests)
        composeRule.runOnIdle {
            entries = entries.copy(isLoadingMore = false, loadMoreError = error)
        }
        composeRule.captureTvPreview("tv-browse", "retry-ar.png", 960, 540, 4)
        val retry = composeRule.onNodeWithText(context.getString(R.string.tvCommon_loadMore))
            .assertIsFocused().assertIsDisplayed().fetchSemanticsNode()
        assertEquals(retry.size.height.toFloat(), retry.boundsInRoot.height, 1f)
        composeRule.onNodeWithText(error).assertIsDisplayed()
        assertFalse(composeRule.textLayoutOf(error).hasVisualOverflow)
        composeRule.pressFocused(Key.DirectionCenter)
        assertEquals(2, requests)
        composeRule.runOnIdle {
            entries = TvEntriesState.Loaded(listOf(first, second), 2, 2, false)
        }
        composeRule.onNodeWithText(first.title).assertIsFocused().assertIsDisplayed()
    }

    @Test
    fun `duplicate final page restores entry when the pager disappears`() {
        val first = TvEntryUi("1", TvEntryKind.Item, "الميناء")
        var entries by mutableStateOf(TvEntriesState.Loaded(listOf(first), 2, 1, true))
        startPaging(rtl = false, entries = { entries }) {
            entries = entries.copy(isLoadingMore = true)
        }
        composeRule.runOnIdle { entries = TvEntriesState.Loaded(listOf(first), 2, 2, false) }
        composeRule.captureTvPreview("tv-browse", "duplicate.png", 960, 540, 4)
        composeRule.onNodeWithText(first.title).assertIsFocused().assertIsDisplayed()
    }

    private fun startPaging(
        rtl: Boolean,
        entries: () -> TvEntriesState.Loaded,
        onLoadMore: () -> Unit
    ) {
        val library = TvLibraryUi("lib", "الأفلام", "movie", "أفلام", "2")
        composeRule.setContent {
            TvTestDirection(rtl) {
                MarinerTheme {
                    TvNavigationShell(
                        selected = TvPrimaryDestination.Library,
                        contentFrame = TvDestination.Browse.contentFrame,
                        showRail = true,
                        onSelectTab = {}
                    ) {
                        BrowseScreenFixture(
                            state = TvBrowseUiState(selectedLibrary = library, entries = entries()),
                            onLoadMore = onLoadMore
                        )
                    }
                }
            }
        }
        composeRule.onNodeWithText(entries().entries.first().title).assertIsFocused()
        composeRule.pressFocused(Key.DirectionDown)
        val more = composeRule.onNodeWithText(context.getString(R.string.tvCommon_loadMore))
        more.assertIsFocused()
        composeRule.pressFocused(Key.DirectionCenter)
        composeRule.onNodeWithText(
            context.getString(R.string.tvCommon_loadingMore)
        ).assertIsNotEnabled()
    }

    @Test
    fun `library refresh preserves deliberate rail focus`() {
        var state by mutableStateOf(libraryRow())
        composeRule.setContent {
            MarinerTheme {
                TvNavigationShell(TvPrimaryDestination.Library, true, {}) {
                    BrowseScreenFixture(state)
                }
            }
        }
        composeRule.onNodeWithText("First").assertIsFocused().performKeyInput {
            pressKey(Key.DirectionLeft)
        }
        val rail = composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Library))
        rail.assertIsFocused()
        composeRule.runOnIdle {
            val rows = state.libraries as TvLibrariesState.Loaded
            state = state.copy(libraries = rows.copy(libraries = rows.libraries.reversed()))
        }
        rail.assertIsFocused()
        composeRule.runOnIdle {
            state = state.copy(libraries = TvLibrariesState.Loaded(emptyList()))
        }
        rail.assertIsFocused()
        rail.performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_refresh)).assertIsFocused()
    }

    @Test
    fun `library row moves horizontally before shell takes toward-rail left`() {
        assertRowNavigation(libraryRow(), LayoutDirection.Ltr)
    }

    @Test
    fun `rtl library row moves both directions before shell takes toward-rail right`() {
        assertRowNavigation(libraryRow(), LayoutDirection.Rtl)
    }

    private fun libraryRow(): TvBrowseUiState {
        val libraries = listOf("First", "Second", "Third").mapIndexed { index, name ->
            TvLibraryUi("lib-$index", name, "movie", "Movies", "Items: 4")
        }
        return TvBrowseUiState(libraries = TvLibrariesState.Loaded(libraries))
    }

    @Test
    fun `rtl entries row moves horizontally before shell takes toward-rail right`() {
        val entries = listOf("First", "Second", "Third", "Fourth").mapIndexed { index, title ->
            TvEntryUi("entry-$index", TvEntryKind.Item, title)
        }
        assertRowNavigation(cardGrid(entries, countLabel = "Items: 4"), LayoutDirection.Rtl)
    }

    private fun assertRowNavigation(state: TvBrowseUiState, direction: LayoutDirection) {
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                MarinerTheme {
                    TvNavigationShell(
                        selected = TvPrimaryDestination.Library,
                        contentFrame = TvDestination.Browse.contentFrame,
                        showRail = true,
                        onSelectTab = {}
                    ) {
                        BrowseScreenFixture(state)
                    }
                }
            }
        }
        val rtl = direction == LayoutDirection.Rtl
        val toward = if (rtl) Key.DirectionRight else Key.DirectionLeft
        val away = if (rtl) Key.DirectionLeft else Key.DirectionRight
        val first = composeRule.onNodeWithText("First")
        val second = composeRule.onNodeWithText("Second")
        first.assertIsFocused().performKeyInput { pressKey(away) }
        second.assertIsFocused().performKeyInput { pressKey(toward) }
        first.assertIsFocused().performKeyInput { pressKey(toward) }
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Library)).assertIsFocused()
    }

    @Test
    fun `browse restores last focused entry on re-entry`() {
        val entryItem = TvEntryUi("item-1", TvEntryKind.Item, "Arrival")
        val entryShow = TvEntryUi("show-1", TvEntryKind.Show, "The Show")
        val state = cardGrid(listOf(entryItem, entryShow), countLabel = "Items: 2")
        assertBrowseReentry("Arrival", "The Show") { BrowseScreenFixture(state) }
    }

    private fun assertBrowseReentry(
        first: String,
        second: String,
        content: @Composable () -> Unit
    ) {
        var showing by mutableStateOf(true)
        composeRule.setContent {
            MarinerTheme {
                val holder = rememberSaveableStateHolder()
                if (showing) {
                    holder.SaveableStateProvider("browse", content)
                } else {
                    Text("Elsewhere")
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(first).assertIsFocused()
        composeRule.onNodeWithText(second).performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(second).assertIsFocused()
        composeRule.runOnIdle { showing = false }
        composeRule.waitForIdle()
        composeRule.runOnIdle { showing = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(second).assertIsFocused()
    }
}
