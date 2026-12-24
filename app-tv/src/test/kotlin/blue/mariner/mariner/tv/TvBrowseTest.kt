package blue.mariner.mariner.tv

import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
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
import blue.mariner.mariner.tv.browse.TvBrowseScreen
import blue.mariner.mariner.tv.browse.TvBrowseUiState
import blue.mariner.mariner.tv.browse.TvBrowseViewModel
import blue.mariner.mariner.tv.browse.TvEntriesState
import blue.mariner.mariner.tv.browse.TvLibrariesState
import blue.mariner.mariner.tv.browse.TvLibraryUi
import blue.mariner.mariner.tv.discovery.TvDiscoveryMapper
import blue.mariner.mariner.tv.discovery.TvEntryKind
import blue.mariner.mariner.tv.discovery.TvEntryUi
import blue.mariner.mariner.tv.error.TvErrorMessages
import blue.mariner.mariner.tv.navigation.TvNavigationShell
import blue.mariner.mariner.tv.navigation.TvPrimaryDestination
import blue.mariner.mariner.tv.navigation.railItemTag
import java.net.ConnectException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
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
            viewModel.loadLibraries()
            val libraries = viewModel.uiState.value.libraries as TvLibrariesState.Loaded
            viewModel.openLibrary(libraries.libraries.first())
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
        viewModel.loadLibraries()
        val libraries = (
            viewModel.uiState.awaitTvState {
                it.libraries is TvLibrariesState.Loaded
            }.libraries as TvLibrariesState.Loaded
            ).libraries
        viewModel.openLibrary(libraries.first())
        val first = viewModel.uiState.awaitTvState {
            (it.entries as? TvEntriesState.Loaded)?.entries?.size == 2
        }.entries as TvEntriesState.Loaded
        assertTrue(first.hasMore)
        assertEquals("cursor-1", first.nextCursor)

        viewModel.loadMore()
        val second = viewModel.uiState.awaitTvState {
            (it.entries as? TvEntriesState.Loaded)?.entries?.size == 3 &&
                (it.entries as? TvEntriesState.Loaded)?.isLoadingMore == false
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
        viewModel.loadLibraries()
        val libraries = (
            viewModel.uiState.awaitTvState {
                it.libraries is TvLibrariesState.Loaded
            }.libraries as TvLibrariesState.Loaded
            ).libraries
        viewModel.openLibrary(libraries.first())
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
                TvBrowseScreen(
                    state = TvBrowseUiState(
                        libraries = TvLibrariesState.Loaded(listOf(library)),
                        entries = TvEntriesState.None
                    ),
                    onBack = {},
                    onRetryLibraries = {},
                    onRefreshLibraries = {},
                    onOpenLibrary = { opened += it.id },
                    onRetryEntries = {},
                    onRefreshEntries = {},
                    onLoadMore = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Movies").assertIsDisplayed().assertIsFocused()
        composeRule.onNodeWithText("Items: 4").assertIsDisplayed()
        composeRule.onNodeWithText("Movies").performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        composeRule.waitForIdle()
        assertEquals(listOf("lib-1"), opened)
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
                TvBrowseScreen(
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
                    onBack = {},
                    onRetryLibraries = {},
                    onRefreshLibraries = {},
                    onOpenLibrary = {},
                    onRetryEntries = {},
                    onRefreshEntries = {},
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
    fun `empty entries state shows refresh and back callback works`() {
        var backs = 0
        var refresh = 0
        composeRule.setContent {
            MarinerTheme {
                TvBrowseScreen(
                    state = TvBrowseUiState(
                        libraries = TvLibrariesState.Loaded(emptyList()),
                        selectedLibrary = TvLibraryUi(
                            "lib-1",
                            "Movies",
                            "movie",
                            "Movies",
                            "Items: 0"
                        ),
                        entries = TvEntriesState.Loaded(
                            entries = emptyList(),
                            total = 0,
                            nextOffset = 0,
                            hasMore = false
                        )
                    ),
                    onBack = { backs += 1 },
                    onRetryLibraries = {},
                    onRefreshLibraries = {},
                    onOpenLibrary = {},
                    onRetryEntries = {},
                    onRefreshEntries = { refresh += 1 },
                    onLoadMore = {},
                    onOpenItem = {},
                    onOpenShow = {}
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
                TvBrowseScreen(
                    state = TvBrowseUiState(
                        libraries = TvLibrariesState.Loaded(emptyList())
                    ),
                    onBack = {},
                    onRetryLibraries = {},
                    onRefreshLibraries = { refresh += 1 },
                    onOpenLibrary = {},
                    onRetryEntries = {},
                    onRefreshEntries = {},
                    onLoadMore = {},
                    onOpenItem = {},
                    onOpenShow = {}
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
        var showing by mutableStateOf(true)
        composeRule.setContent {
            MarinerTheme {
                val holder = rememberSaveableStateHolder()
                if (showing) {
                    holder.SaveableStateProvider("browse-libraries") {
                        TvBrowseScreen(
                            state = TvBrowseUiState(
                                libraries = TvLibrariesState.Loaded(libraries),
                                selectedLibrary = selected
                            ),
                            onBack = {},
                            onRetryLibraries = {},
                            onRefreshLibraries = {},
                            onOpenLibrary = { selected = it },
                            onRetryEntries = {},
                            onRefreshEntries = {},
                            onLoadMore = {},
                            onOpenItem = {},
                            onOpenShow = {}
                        )
                    }
                } else {
                    Text("Elsewhere")
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Movies").assertIsFocused()
        composeRule.onNodeWithText("Series")
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Series").assertIsFocused()
        composeRule.runOnIdle { showing = false }
        composeRule.waitForIdle()
        composeRule.runOnIdle { showing = true }
        composeRule.waitForIdle()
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
    fun `library row moves horizontally before shell takes toward-rail left`() {
        val libraries = listOf("First", "Second", "Third").mapIndexed { index, name ->
            TvLibraryUi("lib-${index + 1}", name, "movie", "Movies", "Items: 4")
        }
        composeRule.setContent {
            MarinerTheme {
                TvNavigationShell(
                    selected = TvPrimaryDestination.Library,
                    showRail = true,
                    onSelectTab = {}
                ) {
                    TvBrowseScreen(
                        state = TvBrowseUiState(
                            libraries = TvLibrariesState.Loaded(libraries)
                        ),
                        onBack = {},
                        onRetryLibraries = {},
                        onRefreshLibraries = {},
                        onOpenLibrary = {},
                        onRetryEntries = {},
                        onRefreshEntries = {},
                        onLoadMore = {},
                        onOpenItem = {},
                        onOpenShow = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Second")
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Second").performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("First").assertIsFocused()
        composeRule.onNodeWithText("First").performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Second").assertIsFocused()

        composeRule.onNodeWithText("First")
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("First").performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Library)).assertIsFocused()
    }

    @Test
    fun `rtl library row moves both directions before shell takes toward-rail right`() {
        val libraries = listOf("First", "Second", "Third").mapIndexed { index, name ->
            TvLibraryUi("lib-${index + 1}", name, "movie", "Movies", "Items: 4")
        }
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MarinerTheme {
                    TvNavigationShell(
                        selected = TvPrimaryDestination.Library,
                        showRail = true,
                        onSelectTab = {}
                    ) {
                        TvBrowseScreen(
                            state = TvBrowseUiState(
                                libraries = TvLibrariesState.Loaded(libraries)
                            ),
                            onBack = {},
                            onRetryLibraries = {},
                            onRefreshLibraries = {},
                            onOpenLibrary = {},
                            onRetryEntries = {},
                            onRefreshEntries = {},
                            onLoadMore = {},
                            onOpenItem = {},
                            onOpenShow = {}
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("First")
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()

        composeRule.onNodeWithText("First").performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Second").assertIsFocused()
        composeRule.onNodeWithText("Second").performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("First").assertIsFocused()

        composeRule.onNodeWithText("First").performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Library)).assertIsFocused()
    }

    @Test
    fun `rtl entries row moves horizontally before shell takes toward-rail right`() {
        val entries = listOf("First entry", "Second entry", "Third entry", "Fourth entry")
            .mapIndexed { index, title ->
                TvEntryUi("entry-$index", TvEntryKind.Item, title)
            }
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MarinerTheme {
                    TvNavigationShell(
                        selected = TvPrimaryDestination.Library,
                        showRail = true,
                        onSelectTab = {}
                    ) {
                        TvBrowseScreen(
                            state = TvBrowseUiState(
                                libraries = TvLibrariesState.Loaded(emptyList()),
                                selectedLibrary = TvLibraryUi(
                                    "lib-1",
                                    "Movies",
                                    "movie",
                                    "Movies",
                                    "Items: 4"
                                ),
                                entries = TvEntriesState.Loaded(
                                    entries = entries,
                                    total = 4,
                                    nextOffset = 4,
                                    hasMore = false
                                )
                            ),
                            onBack = {},
                            onRetryLibraries = {},
                            onRefreshLibraries = {},
                            onOpenLibrary = {},
                            onRetryEntries = {},
                            onRefreshEntries = {},
                            onLoadMore = {},
                            onOpenItem = {},
                            onOpenShow = {}
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("First entry")
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()

        composeRule.onNodeWithText("First entry").performKeyInput {
            pressKey(Key.DirectionLeft)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Second entry").assertIsFocused()
        composeRule.onNodeWithText("Second entry").performKeyInput {
            pressKey(Key.DirectionRight)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("First entry").assertIsFocused()

        composeRule.onNodeWithText("First entry").performKeyInput {
            pressKey(Key.DirectionRight)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(railItemTag(TvPrimaryDestination.Library)).assertIsFocused()
    }

    @Test
    fun `browse restores last focused entry on re-entry`() {
        val entryItem = TvEntryUi("item-1", TvEntryKind.Item, "Arrival")
        val entryShow = TvEntryUi("show-1", TvEntryKind.Show, "The Show")
        val state = TvBrowseUiState(
            libraries = TvLibrariesState.Loaded(emptyList()),
            selectedLibrary = TvLibraryUi("lib-1", "Movies", "movie", "Movies", "Items: 2"),
            entries = TvEntriesState.Loaded(
                entries = listOf(entryItem, entryShow),
                total = 2,
                nextOffset = 2,
                hasMore = false
            )
        )
        var showing by mutableStateOf(true)
        composeRule.setContent {
            MarinerTheme {
                val holder = rememberSaveableStateHolder()
                if (showing) {
                    holder.SaveableStateProvider("browse-entries") {
                        TvBrowseScreen(
                            state = state,
                            onBack = {},
                            onRetryLibraries = {},
                            onRefreshLibraries = {},
                            onOpenLibrary = {},
                            onRetryEntries = {},
                            onRefreshEntries = {},
                            onLoadMore = {},
                            onOpenItem = {},
                            onOpenShow = {}
                        )
                    }
                } else {
                    Text("Elsewhere")
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Arrival").assertIsFocused()
        composeRule.onNodeWithText("The Show")
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("The Show").assertIsFocused()
        composeRule.runOnIdle { showing = false }
        composeRule.waitForIdle()
        composeRule.runOnIdle { showing = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("The Show").assertIsFocused()
    }
}
