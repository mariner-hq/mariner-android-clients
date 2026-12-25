package blue.mariner.mariner.discovery

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PaginatedLibraryEntries
import blue.mariner.mariner.core.api.SearchResponse
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.smartplaylists.SmartPlaylistRuleField
import blue.mariner.mariner.smartplaylists.SmartPlaylistRuleNode
import blue.mariner.mariner.smartplaylists.SmartPlaylistUiMapper
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class BrowseViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `failed refresh during append leaves the library cursor retryable`() = runTest {
        val gateway = FakeDiscoveryGateway()
        var calls = 0
        gateway.browseHandler = { request ->
            when (++calls) {
                1 -> PaginatedLibraryEntries(
                    items = listOf(sampleMediaEntry(id = "a")),
                    total = 2,
                    nextCursor = "next"
                )
                2 -> CompletableDeferred<PaginatedLibraryEntries>().await()
                3 -> throw MarinerError.Server(500)
                else -> {
                    assertEquals("next", request.cursor)
                    PaginatedLibraryEntries(items = listOf(sampleMediaEntry(id = "b")), total = 2)
                }
            }
        }
        val model = createViewModel(gateway)
        model.load("lib", "Movies", "movie")
        advanceUntilIdle()
        model.loadMore()
        advanceUntilIdle()
        assertEquals(2, calls)
        model.refresh()
        advanceUntilIdle()
        val failed = model.uiState.value.state as BrowseState.Loaded
        assertFalse(failed.isLoadingMore)
        assertTrue(failed.refreshError != null)
        model.loadMore()
        advanceUntilIdle()
        assertEquals(
            listOf("a", "b"),
            (model.uiState.value.state as BrowseState.Loaded).entries.map {
                it.id
            }
        )
    }

    @Test
    fun `loads the first library page and maps header and entries`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.browseHandler = {
            PaginatedLibraryEntries(
                items = listOf(sampleMediaEntry(), sampleShowEntry()),
                total = 3,
                offset = 0,
                limit = 24
            )
        }
        val viewModel = createViewModel(discovery)

        viewModel.load("lib-1", "  Movies  ", "movie")

        val loaded = viewModel.uiState.awaitState { it.state is BrowseState.Loaded }
        assertEquals("Movies", loaded.libraryTitle)
        assertEquals("movie", loaded.libraryType)
        assertEquals(context.getString(R.string.home_libraryTypeMovie), loaded.typeLabel)
        val page = loaded.state as BrowseState.Loaded
        assertEquals(listOf("Arrival", "The Show"), page.entries.map { it.title })
        assertEquals(DiscoveryEntryKind.Item, page.entries[0].kind)
        assertEquals(DiscoveryEntryKind.Show, page.entries[1].kind)
        assertEquals(3L, page.total)
        assertEquals(0L, page.offset)
        assertEquals(null, page.nextCursor)
        assertEquals(2L, page.nextOffset)
        assertTrue(page.hasMore)

        val request = discovery.browseRequests.single()
        assertEquals("library", request.scope.kind)
        assertEquals("lib-1", request.scope.id)
        assertEquals(0L, request.offset)
        assertEquals(24L, request.limit)
        assertEquals(listOf("title_asc"), request.sorts)
        assertEquals(null, request.filter)
        assertEquals(null, request.cursor)
    }

    @Test
    fun `load more appends pages until total and then stops requesting`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.browseHandler = { request ->
            when (request.offset) {
                0L -> PaginatedLibraryEntries(
                    items = listOf(
                        sampleMediaEntry(id = "m1", title = "One"),
                        sampleMediaEntry(id = "m2", title = "Two")
                    ),
                    total = 3,
                    offset = 0,
                    limit = 24
                )
                2L -> PaginatedLibraryEntries(
                    items = listOf(sampleMediaEntry(id = "m3", title = "Three")),
                    total = 3,
                    offset = 2,
                    limit = 24
                )
                else -> error("Unexpected offset ${request.offset}")
            }
        }
        val viewModel = createViewModel(discovery)
        viewModel.load("lib-1", "Movies", "movie")
        viewModel.uiState.awaitState { it.state is BrowseState.Loaded }

        viewModel.loadMore()
        val loaded = viewModel.uiState.awaitState {
            val state = it.state as? BrowseState.Loaded
            state != null && state.entries.size == 3 && !state.isLoadingMore
        }.state as BrowseState.Loaded
        assertEquals(listOf("One", "Two", "Three"), loaded.entries.map { it.title })
        assertFalse(loaded.hasMore)
        assertEquals(listOf(0L, 2L), discovery.browseRequests.map { it.offset })

        viewModel.loadMore()
        assertEquals(2, discovery.browseRequests.size)
        assertFalse((viewModel.uiState.value.state as BrowseState.Loaded).hasMore)
    }

    @Test
    fun `cursor paging passes the cursor and returns the cursor state`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.browseHandler = { request ->
            when {
                request.cursor == null && request.offset == 0L -> PaginatedLibraryEntries(
                    items = listOf(
                        sampleMediaEntry(id = "m1", title = "One"),
                        sampleMediaEntry(id = "m2", title = "Two")
                    ),
                    total = 100,
                    offset = 0,
                    limit = 24,
                    nextCursor = "cursor-1"
                )
                request.cursor == "cursor-1" -> PaginatedLibraryEntries(
                    items = listOf(sampleMediaEntry(id = "m3", title = "Three")),
                    total = 100,
                    offset = 24,
                    limit = 24,
                    nextCursor = "cursor-2"
                )
                else -> error("Unexpected browse request $request")
            }
        }
        val viewModel = createViewModel(discovery)
        viewModel.load("lib-1", "Movies", "movie")
        val first = viewModel.uiState.awaitState {
            val state = it.state as? BrowseState.Loaded
            state != null && state.nextCursor == "cursor-1"
        }.state as BrowseState.Loaded
        assertTrue(first.hasMore)
        assertEquals(0L, first.offset)

        viewModel.loadMore()

        val loaded = viewModel.uiState.awaitState {
            val state = it.state as? BrowseState.Loaded
            state != null && state.entries.size == 3 && state.nextCursor == "cursor-2"
        }.state as BrowseState.Loaded
        assertEquals(listOf("One", "Two", "Three"), loaded.entries.map { it.title })
        assertEquals(24L, loaded.offset)
        assertEquals(25L, loaded.nextOffset)
        assertEquals("cursor-2", loaded.nextCursor)
        assertTrue(loaded.hasMore)
        val loadMoreRequest = discovery.browseRequests[1]
        assertEquals("cursor-1", loadMoreRequest.cursor)
        assertEquals(null, loadMoreRequest.offset)
        assertEquals(24L, loadMoreRequest.limit)
    }

    @Test
    fun `offset fallback paging omits the cursor when absent`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.browseHandler = { request ->
            when (request.offset) {
                0L -> PaginatedLibraryEntries(
                    items = listOf(
                        sampleMediaEntry(id = "m1", title = "One"),
                        sampleMediaEntry(id = "m2", title = "Two")
                    ),
                    total = 3,
                    offset = 0,
                    limit = 24
                )
                2L -> PaginatedLibraryEntries(
                    items = listOf(sampleMediaEntry(id = "m3", title = "Three")),
                    total = 3,
                    offset = 2,
                    limit = 24
                )
                else -> error("Unexpected offset ${request.offset}")
            }
        }
        val viewModel = createViewModel(discovery)
        viewModel.load("lib-1", "Movies", "movie")
        viewModel.uiState.awaitState { it.state is BrowseState.Loaded }

        viewModel.loadMore()

        viewModel.uiState.awaitState {
            val state = it.state as? BrowseState.Loaded
            state != null && state.entries.size == 3 && !state.hasMore
        }
        val secondRequest = discovery.browseRequests[1]
        assertEquals(null, secondRequest.cursor)
        assertEquals(2L, secondRequest.offset)
    }

    @Test
    fun `overlapping duplicate pages are deduplicated by kind and id`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.browseHandler = { request ->
            if (request.offset == 0L) {
                PaginatedLibraryEntries(
                    items = listOf(
                        sampleMediaEntry(id = "m1", title = "One"),
                        sampleMediaEntry(id = "m1", title = "One duplicate"),
                        sampleMediaEntry(id = "m2", title = "Two")
                    ),
                    total = 6,
                    offset = 0,
                    limit = 24
                )
            } else {
                PaginatedLibraryEntries(
                    items = listOf(
                        sampleMediaEntry(id = "m2", title = "Two again"),
                        sampleMediaEntry(id = "m3", title = "Three"),
                        sampleMediaEntry(id = "m1", title = "One again")
                    ),
                    total = 6,
                    offset = 3,
                    limit = 24
                )
            }
        }
        val viewModel = createViewModel(discovery)
        viewModel.load("lib-1", "Movies", "movie")
        val first = viewModel.uiState.awaitState { it.state is BrowseState.Loaded }
            .state as BrowseState.Loaded
        assertEquals(listOf("m1", "m2"), first.entries.map { it.id })
        assertEquals(3L, first.nextOffset)
        assertTrue(first.hasMore)

        viewModel.loadMore()

        val merged = viewModel.uiState.awaitState {
            val state = it.state as? BrowseState.Loaded
            state != null && !state.isLoadingMore
        }.state as BrowseState.Loaded
        assertEquals(listOf("m1", "m2", "m3"), merged.entries.map { it.id })
        assertFalse(merged.hasMore)
        assertEquals(3L, merged.offset)
        assertEquals(6L, merged.nextOffset)
    }

    @Test
    fun `empty page with non-zero total ends paging without looping`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.browseHandler = { request ->
            if (request.offset == 0L) {
                PaginatedLibraryEntries(
                    items = listOf(sampleMediaEntry(id = "m1", title = "One")),
                    total = 10,
                    offset = 0,
                    limit = 24
                )
            } else {
                PaginatedLibraryEntries(
                    items = emptyList(),
                    total = 10,
                    offset = 1,
                    limit = 24
                )
            }
        }
        val viewModel = createViewModel(discovery)
        viewModel.load("lib-1", "Movies", "movie")
        viewModel.uiState.awaitState { it.state is BrowseState.Loaded }

        viewModel.loadMore()

        val ended = viewModel.uiState.awaitState {
            val state = it.state as? BrowseState.Loaded
            state != null && !state.isLoadingMore
        }.state as BrowseState.Loaded
        assertEquals(listOf("m1"), ended.entries.map { it.id })
        assertFalse(ended.hasMore)
        assertEquals(10L, ended.total)

        viewModel.loadMore()
        assertEquals(2, discovery.browseRequests.size)
    }

    @Test
    fun `empty library reaches a loaded empty state without more pages`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.browseHandler = {
            PaginatedLibraryEntries(items = emptyList(), total = 0, offset = 0, limit = 24)
        }
        val viewModel = createViewModel(discovery)

        viewModel.load("lib-1", "", "music")

        val loaded = viewModel.uiState.awaitState { it.state is BrowseState.Loaded }
        assertEquals(context.getString(R.string.common_unknownLibrary), loaded.libraryTitle)
        assertEquals(context.getString(R.string.home_libraryTypeMusic), loaded.typeLabel)
        val page = loaded.state as BrowseState.Loaded
        assertTrue(page.entries.isEmpty())
        assertFalse(page.hasMore)
    }

    @Test
    fun `initial failure maps a localized error and retry reloads`() = runTest {
        val discovery = FakeDiscoveryGateway()
        var calls = 0
        discovery.browseHandler = {
            calls += 1
            if (calls == 1) {
                throw MarinerError.Server(500, "raw server prose")
            }
            PaginatedLibraryEntries(items = listOf(sampleMediaEntry()), total = 1)
        }
        val viewModel = createViewModel(discovery)

        viewModel.load("lib-1", "Movies", "movie")
        val errorState = viewModel.uiState.awaitState { it.state is BrowseState.Error }
        val message = (errorState.state as BrowseState.Error).message
        assertEquals(context.getString(R.string.errors_requestFailed), message)
        assertFalse(message.contains("raw server prose"))

        viewModel.retry()
        val loaded = viewModel.uiState.awaitState { it.state is BrowseState.Loaded }
        assertEquals(1, (loaded.state as BrowseState.Loaded).entries.size)
        assertEquals(2, calls)
    }

    @Test
    fun `load more failure keeps entries and can be retried`() = runTest {
        val discovery = FakeDiscoveryGateway()
        var loadMoreCalls = 0
        discovery.browseHandler = { request ->
            if (request.offset == 0L) {
                PaginatedLibraryEntries(
                    items = listOf(sampleMediaEntry(id = "m1"), sampleMediaEntry(id = "m2")),
                    total = 3
                )
            } else {
                loadMoreCalls += 1
                if (loadMoreCalls == 1) throw MarinerError.Network(IOException("offline"))
                PaginatedLibraryEntries(items = listOf(sampleMediaEntry(id = "m3")), total = 3)
            }
        }
        val viewModel = createViewModel(discovery)
        viewModel.load("lib-1", "Movies", "movie")
        viewModel.uiState.awaitState { it.state is BrowseState.Loaded }

        viewModel.loadMore()
        val failed = viewModel.uiState.awaitState {
            val state = it.state as? BrowseState.Loaded
            state != null && state.loadMoreError != null
        }.state as BrowseState.Loaded
        assertEquals(2, failed.entries.size)
        assertFalse(failed.isLoadingMore)
        assertEquals(context.getString(R.string.browse_loadMoreFailed), failed.loadMoreError)

        viewModel.loadMore()
        val recovered = viewModel.uiState.awaitState {
            val state = it.state as? BrowseState.Loaded
            state != null && state.entries.size == 3 && state.loadMoreError == null
        }.state as BrowseState.Loaded
        assertEquals(3, recovered.entries.size)
        assertFalse(recovered.hasMore)
    }

    @Test
    fun `refresh failure preserves content and reports localized refresh error`() = runTest {
        val discovery = FakeDiscoveryGateway()
        var calls = 0
        discovery.browseHandler = {
            calls += 1
            if (calls == 2) throw MarinerError.Server(500)
            PaginatedLibraryEntries(items = listOf(sampleMediaEntry()), total = 1)
        }
        val viewModel = createViewModel(discovery)
        viewModel.load("lib-1", "Movies", "movie")
        viewModel.uiState.awaitState { it.state is BrowseState.Loaded }

        viewModel.refresh()
        val failed = viewModel.uiState.awaitState {
            val state = it.state as? BrowseState.Loaded
            state != null && state.refreshError != null
        }.state as BrowseState.Loaded
        assertEquals(1, failed.entries.size)
        assertFalse(failed.isRefreshing)
        assertEquals(context.getString(R.string.browse_refreshFailed), failed.refreshError)
    }

    @Test
    fun `unauthorized refresh delegates to session handling and clears stale content`() = runTest {
        val discovery = FakeDiscoveryGateway()
        var calls = 0
        discovery.browseHandler = {
            calls += 1
            if (calls == 1) {
                PaginatedLibraryEntries(items = listOf(sampleMediaEntry()), total = 1)
            } else {
                throw MarinerError.Unauthorized()
            }
        }
        val session = FakeSessionGateway()
        val viewModel = createViewModel(discovery, session)
        viewModel.load("lib-1", "Movies", "movie")
        viewModel.uiState.awaitState { it.state is BrowseState.Loaded }

        viewModel.refresh()

        val cleared = viewModel.uiState.awaitState {
            it.state is BrowseState.Loading && it.libraryTitle.isEmpty()
        }
        assertEquals(1, session.unauthorizedCalls)
        assertEquals(null, session.session.value)
        assertTrue(cleared.state is BrowseState.Loading)
    }

    @Test
    fun `stale first page response from a previous library is ignored`() = runTest {
        val discovery = FakeDiscoveryGateway()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        discovery.browseHandler = { request ->
            if (request.scope.id == "lib-1") {
                started.complete(Unit)
                release.await()
                PaginatedLibraryEntries(items = listOf(sampleMediaEntry(title = "Old")), total = 1)
            } else {
                PaginatedLibraryEntries(items = listOf(sampleMediaEntry(title = "New")), total = 1)
            }
        }
        val viewModel = createViewModel(discovery)

        viewModel.load("lib-1", "Old Library", "movie")
        started.await()
        viewModel.load("lib-2", "New Library", "movie")
        viewModel.uiState.awaitState {
            val state = it.state as? BrowseState.Loaded
            state != null && state.entries.singleOrNull()?.title == "New"
        }

        release.complete(Unit)
        val finalState = viewModel.uiState.value.state as BrowseState.Loaded
        assertEquals("New", finalState.entries.single().title)
        assertEquals("New Library", viewModel.uiState.value.libraryTitle)
    }

    @Test
    fun `account switch resets browse state before any new request`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.browseHandler = {
            PaginatedLibraryEntries(
                items = listOf(sampleMediaEntry(title = "Old Account")),
                total = 1
            )
        }
        val session = FakeSessionGateway()
        val viewModel = createViewModel(discovery, session)
        viewModel.load("lib-1", "Movies", "movie")
        viewModel.uiState.awaitState { it.state is BrowseState.Loaded }

        session.sessionState.value = testSession(userId = "user-2", username = "other")

        val reset = viewModel.uiState.awaitState {
            it.state is BrowseState.Loading && it.libraryTitle.isEmpty()
        }
        assertNotNull(reset)
    }

    @Test
    fun `filter and sort changes reset paging encode filter and clear resets`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.browseHandler = { request ->
            if (request.filter != null) {
                PaginatedLibraryEntries(items = emptyList(), total = 0, offset = 0, limit = 24)
            } else {
                PaginatedLibraryEntries(
                    items = listOf(sampleMediaEntry(id = "m1", title = "Arrival")),
                    total = 3,
                    offset = 0,
                    limit = 24,
                    nextCursor = "cursor-1"
                )
            }
        }
        val viewModel = createViewModel(discovery)
        viewModel.load("lib-1", "Movies", "movie")
        val initial = viewModel.uiState.awaitState {
            (it.state as? BrowseState.Loaded)?.nextCursor == "cursor-1"
        }
        assertEquals(listOf("title_asc"), discovery.browseRequests.single().sorts)

        viewModel.openFilters()
        val rootId = viewModel.uiState.value.query.filter.sheetDraft!!.root.id
        viewModel.addFilterClause(rootId)
        advanceUntilIdle()
        val clauseId = firstClauseId(
            viewModel.uiState.value.query.filter.sheetDraft!!.root
        )
        viewModel.updateFilterField(clauseId, SmartPlaylistRuleField.Title)
        viewModel.onFilterTextChange(clauseId, "Arrival")
        viewModel.applyFilter()

        val filtered = viewModel.uiState.awaitState {
            (it.state as? BrowseState.Loaded)?.entries?.isEmpty() == true &&
                it.query.filter.appliedCount == 1
        }
        val filterRequest = discovery.browseRequests.last()
        assertEquals(
            Json.parseToJsonElement(
                """{"kind":"group","conjunction":"and","children":[
                {"kind":"clause","field":"title","operator":"contains",
                 "value":{"type":"text","value":"Arrival"}}]}"""
            ),
            filterRequest.filter
        )
        assertEquals(listOf("title_asc"), filterRequest.sorts)
        assertEquals(0L, filterRequest.offset)
        assertNull(filterRequest.cursor)
        assertEquals("library", filterRequest.scope.kind)
        assertEquals("lib-1", filterRequest.scope.id)
        assertEquals(1, filtered.query.filter.chips.size)
        assertTrue(filtered.query.filter.chips.single().label.contains("Arrival"))
        assertTrue(filtered.hasActiveFilters)

        viewModel.removeFilterChip(filtered.query.filter.chips.single().nodeId)
        val cleared = viewModel.uiState.awaitState {
            val state = it.state as? BrowseState.Loaded
            state != null && state.entries.map { entry -> entry.id } == listOf("m1")
        }
        assertNull(discovery.browseRequests.last().filter)
        assertFalse(cleared.hasActiveFilters)
        assertNull(discovery.browseRequests.last().cursor)

        val countBefore = discovery.browseRequests.size
        viewModel.applySort(
            DiscoverySortDraft.fromTokens(listOf("rating_desc", "year_asc"), "title_asc")
        )
        viewModel.uiState.awaitState { discovery.browseRequests.size == countBefore + 1 }
        val sortRequest = discovery.browseRequests.last()
        assertEquals(listOf("rating_desc", "year_asc"), sortRequest.sorts)
        assertEquals(0L, sortRequest.offset)
        assertNull(sortRequest.cursor)
        assertEquals(listOf("rating_desc", "year_asc"), viewModel.uiState.value.query.sort.tokens)

        viewModel.applySort(
            DiscoverySortDraft.fromTokens(listOf("rating_desc", "year_asc"), "title_asc")
        )
        assertEquals(countBefore + 1, discovery.browseRequests.size)
        assertNotNull(initial)
    }

    @Test
    fun `filter sheet loads lookups once searches people and compiles person clause`() =
        runFilterTest {
            val breadth = FakeDiscoveryBreadthGateway()
            breadth.genresHandler =
                { listOf(sampleGenre(id = "g1", key = "drama", name = "Drama")) }
            breadth.librariesHandler = {
                listOf(blue.mariner.mariner.core.api.MediaLibrary("lib1", "Cinema", "movie", 4))
            }
            val discovery = FakeDiscoveryGateway()
            discovery.browseHandler = { PaginatedLibraryEntries(total = 0) }
            discovery.searchHandler = { query, _, _, _ ->
                assertEquals("ja", query)
                SearchResponse(
                    items = emptyList(),
                    people = listOf(samplePerson(id = "p9", name = "Jane Doe")),
                    total = 1
                )
            }
            val viewModel = createViewModel(discovery, breadth = breadth)
            viewModel.load("lib-1", "Movies", "movie")
            viewModel.uiState.awaitState { it.state is BrowseState.Loaded }

            viewModel.openFilters()
            advanceUntilIdle()
            val openState = viewModel.uiState.value
            assertEquals(
                listOf("Drama"),
                openState.query.filter.lookup.lookups.genres.map {
                    it.label
                }
            )
            assertEquals("Cinema", openState.query.filter.lookup.lookups.libraries.single().label)
            assertEquals(1, breadth.genresCalls.size)
            assertEquals(1, breadth.librariesCalls.size)
            viewModel.closeFilters()
            viewModel.openFilters()
            advanceUntilIdle()
            assertEquals(1, breadth.genresCalls.size)
            assertEquals(1, breadth.librariesCalls.size)

            val rootId = viewModel.uiState.value.query.filter.sheetDraft!!.root.id
            viewModel.addFilterClause(rootId)
            advanceUntilIdle()
            val clauseId = firstClauseId(
                viewModel.uiState.value.query.filter.sheetDraft!!.root
            )
            viewModel.updateFilterField(clauseId, SmartPlaylistRuleField.Person)
            viewModel.onPersonQueryChange("j")
            advanceUntilIdle()
            assertTrue(discovery.searchRequests.isEmpty())
            viewModel.onPersonQueryChange("ja")
            advanceUntilIdle()
            val searchState = viewModel.uiState.value.query.filter.lookup
            assertEquals("ja", searchState.personQuery)
            assertEquals("Jane Doe", searchState.lookups.personResults.single().label)
            assertEquals("Jane Doe", searchState.lookups.personNames["p9"])
            assertEquals(1, discovery.searchRequests.size)

            viewModel.toggleFilterListValue(clauseId, "p9")
            viewModel.applyFilter()
            advanceUntilIdle()
            val request = discovery.browseRequests.last()
            assertEquals(
                Json.parseToJsonElement(
                    """{"kind":"group","conjunction":"and","children":[
                    {"kind":"clause","field":"person","operator":"in",
                     "value":{"type":"text_list","value":["p9"]}}]}"""
                ),
                request.filter
            )
            val chip = viewModel.uiState.value.query.filter.chips.single()
            assertTrue(chip.label.contains("Jane Doe"))
            assertFalse(chip.label.contains("p9"))
        }

    @Test
    fun `invalid filter response 422 is localized and stale filter response is ignored`() =
        runTest {
            val discovery = FakeDiscoveryGateway()
            discovery.browseHandler = { throw MarinerError.Server(422, "raw invalid filter") }
            val invalidViewModel = createViewModel(discovery)
            invalidViewModel.load("lib-1", "Movies", "movie")
            val failed = invalidViewModel.uiState.awaitState { it.state is BrowseState.Error }
            assertEquals(
                context.getString(R.string.errors_invalidQuery),
                (failed.state as BrowseState.Error).message
            )
            assertFalse(failed.state.message.contains("raw"))

            val staleDiscovery = FakeDiscoveryGateway()
            val started = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            staleDiscovery.browseHandler = { request ->
                if (request.filter != null) {
                    started.complete(Unit)
                    gate.await()
                    PaginatedLibraryEntries(
                        items = listOf(sampleMediaEntry(id = "stale", title = "Stale")),
                        total = 1,
                        offset = 0,
                        limit = 24
                    )
                } else {
                    PaginatedLibraryEntries(
                        items = listOf(sampleMediaEntry(id = "fresh", title = "Fresh")),
                        total = 1,
                        offset = 0,
                        limit = 24
                    )
                }
            }
            val viewModel = createViewModel(staleDiscovery)
            viewModel.load("lib-1", "Movies", "movie")
            viewModel.uiState.awaitState {
                (it.state as? BrowseState.Loaded)?.entries?.singleOrNull()?.id == "fresh"
            }
            viewModel.openFilters()
            advanceUntilIdle()
            val rootId = viewModel.uiState.value.query.filter.sheetDraft!!.root.id
            viewModel.addFilterClause(rootId)
            advanceUntilIdle()
            val clauseId = firstClauseId(
                viewModel.uiState.value.query.filter.sheetDraft!!.root
            )
            viewModel.updateFilterField(clauseId, SmartPlaylistRuleField.Title)
            viewModel.onFilterTextChange(clauseId, "Old")
            viewModel.applyFilter()
            started.await()
            viewModel.clearFilters()
            val fresh = viewModel.uiState.awaitState {
                val state = it.state as? BrowseState.Loaded
                state != null &&
                    state.entries.singleOrNull()?.id == "fresh" &&
                    !it.hasActiveFilters
            }
            gate.complete(Unit)
            assertEquals("fresh", (fresh.state as BrowseState.Loaded).entries.single().id)
        }

    @Test
    fun `layout toggle persists across refresh`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.browseHandler = {
            PaginatedLibraryEntries(
                items = listOf(sampleMediaEntry(id = "m1", title = "Arrival")),
                total = 1,
                offset = 0,
                limit = 24
            )
        }
        val viewModel = createViewModel(discovery)
        viewModel.load("lib-1", "Movies", "movie")
        viewModel.uiState.awaitState { it.state is BrowseState.Loaded }
        assertEquals(DiscoveryLayout.Grid, viewModel.uiState.value.query.layout)
        viewModel.setLayout(DiscoveryLayout.List)
        viewModel.refresh()
        val refreshed = viewModel.uiState.awaitState {
            (it.state as? BrowseState.Loaded)?.isRefreshing == false
        }
        assertEquals(DiscoveryLayout.List, refreshed.query.layout)
    }

    @Test
    fun `422 on filtered or sorted load keeps recovery query and reset restores defaults`() =
        runFilterTest {
            val discovery = FakeDiscoveryGateway()
            discovery.browseHandler = { request ->
                if (request.filter != null || request.sorts != listOf("title_asc")) {
                    throw MarinerError.Server(422, "raw invalid query")
                }
                PaginatedLibraryEntries(
                    items = listOf(sampleMediaEntry(id = "m1", title = "Arrival")),
                    total = 1,
                    offset = 0,
                    limit = 24
                )
            }
            val viewModel = createViewModel(discovery)
            viewModel.load("lib-1", "Movies", "movie")
            advanceUntilIdle()
            viewModel.openFilters()
            advanceUntilIdle()
            val rootId = viewModel.uiState.value.query.filter.sheetDraft!!.root.id
            viewModel.addFilterClause(rootId)
            advanceUntilIdle()
            val clauseId = firstClauseId(
                viewModel.uiState.value.query.filter.sheetDraft!!.root
            )
            viewModel.updateFilterField(clauseId, SmartPlaylistRuleField.Title)
            viewModel.onFilterTextChange(clauseId, "Arrival")
            viewModel.applyFilter()
            advanceUntilIdle()
            val failed = viewModel.uiState.value
            assertTrue(failed.state is BrowseState.Error)
            assertEquals(
                context.getString(R.string.errors_invalidQuery),
                (failed.state as BrowseState.Error).message
            )
            assertTrue(failed.query.hasActiveFilters)
            assertTrue(failed.query.needsQueryRecovery)

            viewModel.applySort(
                DiscoverySortDraft.fromTokens(listOf("rating_desc"), "title_asc")
            )
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.state is BrowseState.Error)
            assertTrue(viewModel.uiState.value.query.hasNonDefaultSort)

            viewModel.resetQuery()
            advanceUntilIdle()
            val loaded = viewModel.uiState.value
            assertTrue(loaded.state is BrowseState.Loaded)
            assertFalse(loaded.hasActiveFilters)
            assertEquals(listOf("title_asc"), loaded.query.sort.tokens)
            val lastRequest = discovery.browseRequests.last()
            assertNull(lastRequest.filter)
            assertEquals(listOf("title_asc"), lastRequest.sorts)
            assertNull(lastRequest.cursor)
            assertEquals(0L, lastRequest.offset)
        }

    @Test
    fun `filter lookup failure exposes retry without latching and then succeeds`() = runFilterTest {
        val breadth = FakeDiscoveryBreadthGateway()
        var genreCalls = 0
        breadth.genresHandler = {
            genreCalls += 1
            if (genreCalls <= 2) throw MarinerError.Server(500, "raw")
            listOf(sampleGenre(id = "g1", key = "drama", name = "Drama"))
        }
        breadth.librariesHandler = {
            listOf(blue.mariner.mariner.core.api.MediaLibrary("lib1", "Cinema", "movie", 2))
        }
        val viewModel = createViewModel(FakeDiscoveryGateway(), breadth = breadth)
        viewModel.load("lib-1", "Movies", "movie")
        advanceUntilIdle()
        viewModel.openFilters()
        advanceUntilIdle()
        assertNotNull(viewModel.uiState.value.query.filter.lookup.lookupsError)
        assertTrue(viewModel.uiState.value.query.filter.lookup.lookups.genres.isEmpty())

        viewModel.closeFilters()
        viewModel.openFilters()
        advanceUntilIdle()
        assertEquals(2, genreCalls)
        val secondFailure = viewModel.uiState.value.query.filter.lookup
        assertEquals(
            context.getString(R.string.browse_lookupFailed),
            secondFailure.lookupsError
        )

        viewModel.retryFilterLookups()
        advanceUntilIdle()
        val recovered = viewModel.uiState.value.query.filter.lookup
        assertNull(recovered.lookupsError)
        assertEquals(listOf("Drama"), recovered.lookups.genres.map { it.label })
        assertEquals("Cinema", recovered.lookups.libraries.single().label)
        assertEquals(3, genreCalls)
    }

    @Test
    fun `stale genre and library 401 after account switch do not expire the new account`() =
        checkStaleFilterLookups(listing)

    @Test
    fun `stale person search 401 after account switch does not expire the new account`() =
        checkStalePersonSearch(listing)

    @Test
    fun `stale person name 401 after account switch does not expire the new account`() =
        checkStalePersonName(listing)

    @Test
    fun `late first page 401 cannot expire a replacement account`() = checkStalePage(listing)

    private val listing = FilterListing { discovery, breadth, session ->
        createViewModel(discovery, session, breadth).apply { load("lib-1", "Movies", "movie") }
    }

    private fun firstClauseId(node: SmartPlaylistRuleNode): String = when (val kind = node.kind) {
        is SmartPlaylistRuleNode.Kind.Clause -> node.id
        is SmartPlaylistRuleNode.Kind.Group -> firstClauseId(kind.group.children.first())
        is SmartPlaylistRuleNode.Kind.Opaque -> error("no clause")
    }

    private fun createViewModel(
        discovery: FakeDiscoveryGateway,
        session: FakeSessionGateway = FakeSessionGateway(),
        breadth: FakeDiscoveryBreadthGateway = FakeDiscoveryBreadthGateway()
    ): BrowseViewModel = BrowseViewModel(
        discoveryGateway = discovery,
        sessionGateway = session,
        contentMapper = DiscoveryContentMapper(context),
        errorMessages = MarinerErrorMessages(context),
        context = context,
        breadthGateway = breadth,
        mapper = SmartPlaylistUiMapper(
            context,
            DiscoveryContentMapper(context),
            GenreLabels(context)
        )
    )

    @Test
    fun `load more failure retry sends one request at failed offset with active query`() = runTest {
        val discovery = FakeDiscoveryGateway()
        var pageTwoAttempts = 0
        discovery.browseHandler = { request ->
            when (request.offset) {
                0L -> PaginatedLibraryEntries(
                    items = (1..24).map { index ->
                        sampleMediaEntry(id = "movie-$index", title = "Movie $index")
                    },
                    total = 72,
                    offset = 0,
                    limit = 24
                )
                24L -> {
                    pageTwoAttempts += 1
                    if (pageTwoAttempts == 1) {
                        throw MarinerError.Network(IOException("offline"))
                    }
                    PaginatedLibraryEntries(
                        items = (25..48).map { index ->
                            sampleMediaEntry(id = "movie-$index", title = "Movie $index")
                        },
                        total = 72,
                        offset = 24,
                        limit = 24
                    )
                }
                else -> error("Unexpected offset ${request.offset}")
            }
        }
        val viewModel = createViewModel(discovery)
        viewModel.setLayout(DiscoveryLayout.List)
        viewModel.applySort(
            DiscoverySortDraft.fromTokens(listOf("year_desc"), DiscoverySortDraft.TITLE_ASC)
        )
        viewModel.load("lib-1", "Movies", "movie")
        viewModel.uiState.awaitState { it.state is BrowseState.Loaded }

        viewModel.loadMore()
        val failed = viewModel.uiState.awaitState {
            val state = it.state as? BrowseState.Loaded
            state != null && state.loadMoreError != null
        }
        val failedContent = failed.state as BrowseState.Loaded
        assertEquals(24, failedContent.entries.size)
        assertEquals(24L, failedContent.nextOffset)
        assertEquals(0L, failedContent.offset)
        assertEquals(DiscoveryLayout.List, failed.query.layout)
        assertEquals(listOf("year_desc"), failed.query.sort.tokens)

        viewModel.loadMore()
        val recovered = viewModel.uiState.awaitState {
            val state = it.state as? BrowseState.Loaded
            state != null && state.entries.size == 48 && !state.isLoadingMore
        }
        advanceUntilIdle()
        assertEquals(3, discovery.browseRequests.size)
        assertEquals(listOf(0L, 24L, 24L), discovery.browseRequests.map { it.offset })
        assertTrue(discovery.browseRequests.all { it.sorts == listOf("year_desc") })
        assertNull((recovered.state as BrowseState.Loaded).loadMoreError)
        assertFalse(recovered.state.isLoadingMore)
        assertEquals(DiscoveryLayout.List, recovered.query.layout)
    }

    @Test
    fun `refresh failure retry sends one offset zero request with preserved query`() = runTest {
        val discovery = FakeDiscoveryGateway()
        var calls = 0
        discovery.browseHandler = {
            calls += 1
            when (calls) {
                1 -> PaginatedLibraryEntries(
                    items = (1..24).map { index ->
                        sampleMediaEntry(id = "movie-$index", title = "Initial $index")
                    },
                    total = 72,
                    offset = 0,
                    limit = 24
                )
                2 -> throw MarinerError.Server(500)
                else -> PaginatedLibraryEntries(
                    items = (1..24).map { index ->
                        sampleMediaEntry(id = "movie-$index", title = "Refreshed $index")
                    },
                    total = 72,
                    offset = 0,
                    limit = 24
                )
            }
        }
        val viewModel = createViewModel(discovery)
        viewModel.setLayout(DiscoveryLayout.List)
        viewModel.applySort(
            DiscoverySortDraft.fromTokens(listOf("year_desc"), DiscoverySortDraft.TITLE_ASC)
        )
        viewModel.load("lib-1", "Movies", "movie")
        viewModel.uiState.awaitState {
            val state = it.state as? BrowseState.Loaded
            state != null && state.entries.size == 24
        }

        viewModel.refresh()
        val failed = viewModel.uiState.awaitState {
            val state = it.state as? BrowseState.Loaded
            state != null && state.refreshError != null
        }
        val failedContent = failed.state as BrowseState.Loaded
        assertEquals(24, failedContent.entries.size)
        assertFalse(failedContent.isRefreshing)
        assertNull(failedContent.loadMoreError)
        assertEquals(DiscoveryLayout.List, failed.query.layout)
        assertEquals(listOf("year_desc"), failed.query.sort.tokens)

        viewModel.refresh()
        val recovered = viewModel.uiState.awaitState {
            val state = it.state as? BrowseState.Loaded
            state != null &&
                !state.isRefreshing &&
                state.refreshError == null &&
                state.entries.firstOrNull()?.title == "Refreshed 1"
        }
        advanceUntilIdle()
        assertEquals(3, discovery.browseRequests.size)
        assertEquals(listOf(0L, 0L, 0L), discovery.browseRequests.map { it.offset })
        assertTrue(discovery.browseRequests.all { it.sorts == listOf("year_desc") })
        val recoveredContent = recovered.state as BrowseState.Loaded
        assertEquals(24, recoveredContent.entries.size)
        assertEquals(DiscoveryLayout.List, recovered.query.layout)
        assertEquals(listOf("year_desc"), recovered.query.sort.tokens)
    }
}
