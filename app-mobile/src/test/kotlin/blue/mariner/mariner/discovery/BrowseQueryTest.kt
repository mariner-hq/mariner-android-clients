package blue.mariner.mariner.discovery

import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PaginatedLibraryEntries
import blue.mariner.mariner.core.api.SearchResponse
import blue.mariner.mariner.smartplaylists.SmartPlaylistRuleField
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
internal class BrowseQueryTest : BrowseViewModelFixture() {
    @Test
    fun `filter and sort changes reset paging encode filter and clear resets`() = runTest {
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
        loadMovies()
        val initial = viewModel.uiState.awaitState {
            (it.state as? BrowseState.Loaded)?.nextCursor == "cursor-1"
        }
        assertEquals(listOf("title_asc"), discovery.browseRequests.single().sorts)

        viewModel.openFilters()
        applyTitle("Arrival")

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
            breadth.genresHandler =
                { listOf(sampleGenre(id = "g1", key = "drama", name = "Drama")) }
            breadth.librariesHandler = {
                listOf(blue.mariner.mariner.core.api.MediaLibrary("lib1", "Cinema", "movie", 4))
            }
            discovery.browseHandler = { PaginatedLibraryEntries(total = 0) }
            discovery.searchHandler = { query, _, _, _ ->
                assertEquals("ja", query)
                SearchResponse(
                    items = emptyList(),
                    people = listOf(samplePerson(id = "p9", name = "Jane Doe")),
                    total = 1
                )
            }
            loadMovies()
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

            val clauseId = addClause(SmartPlaylistRuleField.Person)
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
            discovery.browseHandler = { throw MarinerError.Server(422, "raw invalid filter") }
            loadMovies()
            val failed = viewModel.uiState.awaitState { it.state is BrowseState.Error }
            assertEquals(
                context.getString(R.string.errors_invalidQuery),
                (failed.state as BrowseState.Error).message
            )
            assertFalse(failed.state.message.contains("raw"))

            val started = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            discovery.browseHandler = { request ->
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
            viewModel.retry()
            viewModel.uiState.awaitState {
                (it.state as? BrowseState.Loaded)?.entries?.singleOrNull()?.id == "fresh"
            }
            viewModel.openFilters()
            advanceUntilIdle()
            applyTitle("Old")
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
        discovery.browseHandler = {
            PaginatedLibraryEntries(
                items = listOf(sampleMediaEntry(id = "m1", title = "Arrival")),
                total = 1,
                offset = 0,
                limit = 24
            )
        }
        loadMovies()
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
            loadMovies()
            advanceUntilIdle()
            viewModel.openFilters()
            advanceUntilIdle()
            applyTitle("Arrival")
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
        var genreCalls = 0
        breadth.genresHandler = {
            genreCalls += 1
            if (genreCalls <= 2) throw MarinerError.Server(500, "raw")
            listOf(sampleGenre(id = "g1", key = "drama", name = "Drama"))
        }
        breadth.librariesHandler = {
            listOf(blue.mariner.mariner.core.api.MediaLibrary("lib1", "Cinema", "movie", 2))
        }
        loadMovies()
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
        createViewModel(discovery, breadth, session).apply { load("lib-1", "Movies", "movie") }
    }

    @Test
    fun `late library 401 cannot expire a same-user login`() =
        checkStalePage(listing, sameUser = true)
}
