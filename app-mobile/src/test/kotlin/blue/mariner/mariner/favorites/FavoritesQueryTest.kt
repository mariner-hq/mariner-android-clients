package blue.mariner.mariner.favorites

import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.MediaItem
import blue.mariner.mariner.core.api.PaginatedMediaItems
import blue.mariner.mariner.discovery.BrowseState
import blue.mariner.mariner.discovery.DiscoveryLayout
import blue.mariner.mariner.discovery.DiscoverySortDraft
import blue.mariner.mariner.discovery.FilterListing
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.checkStaleFilterLookups
import blue.mariner.mariner.discovery.checkStalePage
import blue.mariner.mariner.discovery.checkStalePersonName
import blue.mariner.mariner.discovery.checkStalePersonSearch
import blue.mariner.mariner.discovery.runFilterTest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
internal class FavoritesQueryTest : FavoritesViewModelFixture() {
    @Test
    fun `applied filter serializes to server tree chips remove cleanly and clear resets paging`() =
        runTest {
            breadth.browseFavoritesHandler = { request ->
                if (request.filter != null) {
                    PaginatedMediaItems(items = emptyList(), total = 0, offset = 0, limit = 20)
                } else {
                    PaginatedMediaItems(
                        items = listOf(arrival),
                        total = 1,
                        offset = 0,
                        limit = 20,
                        nextCursor = "cursor-1"
                    )
                }
            }
            viewModel.load()
            viewModel.uiState.awaitState { it.state is BrowseState.Loaded }

            viewModel.openFilters()
            advanceUntilIdle()
            applyTitle("Arrival")

            val filtered = viewModel.uiState.awaitState {
                (it.state as? BrowseState.Loaded)?.entries?.isEmpty() == true &&
                    it.query.filter.appliedCount == 1
            }
            val request = breadth.browseFavoritesCalls.last()
            assertEquals(
                Json.parseToJsonElement(
                    """{"kind":"group","conjunction":"and","children":[{"kind":"clause","field":"title","operator":"contains","value":{"type":"text","value":"Arrival"}}]}"""
                ),
                request.filter
            )
            assertEquals(listOf("added_desc"), request.sorts)
            assertNull(request.cursor)
            assertEquals(0L, request.offset)
            assertEquals(1, filtered.query.filter.chips.size)
            assertTrue(filtered.query.filter.chips.single().label.contains("Arrival"))
            assertTrue(filtered.query.hasActiveFilters)

            viewModel.removeFilterChip(filtered.query.filter.chips.single().nodeId)
            val clearedByChip = viewModel.uiState.awaitState {
                val state = it.state as? BrowseState.Loaded
                state != null && state.entries.map { entry -> entry.id } == listOf("a")
            }
            assertNull(breadth.browseFavoritesCalls.last().filter)
            assertFalse(clearedByChip.query.hasActiveFilters)

            viewModel.clearFilters()
            val afterClear = viewModel.uiState.awaitState {
                (it.state as? BrowseState.Loaded)?.entries?.size == 1
            }
            assertFalse(afterClear.query.hasActiveFilters)
        }

    @Test
    fun `cursor paging passes cursor and sort filter changes reset cursor and dedupe`() = runTest {
        breadth.browseFavoritesHandler = { request ->
            when {
                request.sorts == listOf("rating_desc") -> PaginatedMediaItems(
                    items = listOf(MediaItem(id = "z", title = "Fresh")),
                    total = 1,
                    offset = 0,
                    limit = 20
                )
                request.cursor == null -> PaginatedMediaItems(
                    items = listOf(arrival, dune),
                    total = 10,
                    offset = 0,
                    limit = 20,
                    nextCursor = "cursor-1"
                )
                request.cursor == "cursor-1" -> PaginatedMediaItems(
                    items = listOf(
                        dune,
                        moon
                    ),
                    total = 10,
                    offset = 20,
                    limit = 20,
                    nextCursor = "cursor-2"
                )
                else -> PaginatedMediaItems()
            }
        }
        viewModel.load()
        val first = viewModel.uiState.awaitState {
            (it.state as? BrowseState.Loaded)?.nextCursor == "cursor-1"
        }.state as BrowseState.Loaded
        assertTrue(first.hasMore)

        viewModel.loadMore()
        val more = viewModel.uiState.awaitState {
            (it.state as? BrowseState.Loaded)?.entries?.size == 3
        }.state as BrowseState.Loaded
        assertEquals(listOf("a", "b", "c"), more.entries.map { it.id })
        val secondRequest = breadth.browseFavoritesCalls[1]
        assertEquals("cursor-1", secondRequest.cursor)
        assertNull(secondRequest.offset)
        assertEquals(10L, more.total)

        viewModel.applySort(DiscoverySortDraft.fromTokens(listOf("rating_desc"), "added_desc"))
        val reset = viewModel.uiState.awaitState {
            val state = it.state as? BrowseState.Loaded
            state != null && state.entries.map { entry -> entry.id } == listOf("z")
        }.state as BrowseState.Loaded
        assertNull(reset.nextCursor)
        assertEquals(0L, reset.offset)
        val sortRequest = breadth.browseFavoritesCalls.last()
        assertEquals(listOf("rating_desc"), sortRequest.sorts)
        assertNull(sortRequest.cursor)
        assertEquals(0L, sortRequest.offset)
    }

    @Test
    fun `initial failure shows localized error and 422 invalid filter is localized`() = runTest {
        var calls = 0
        breadth.browseFavoritesHandler = { _ ->
            calls += 1
            when (calls) {
                1 -> throw MarinerError.Server(500, "raw server prose")
                2 -> throw MarinerError.Server(422, "raw invalid filter")
                else -> singleFavorite
            }
        }
        viewModel.load()
        val failed = viewModel.uiState.awaitState { it.state is BrowseState.Error }
        val message = (failed.state as BrowseState.Error).message
        assertEquals(context.getString(R.string.errors_requestFailed), message)
        assertFalse(message.contains("raw server prose"))

        viewModel.retry()
        val invalid = viewModel.uiState.awaitState { it.state is BrowseState.Error }
        assertEquals(
            context.getString(R.string.errors_invalidQuery),
            (invalid.state as BrowseState.Error).message
        )
        assertFalse(invalid.state.message.contains("raw"))

        viewModel.retry()
        val loaded = viewModel.uiState.awaitState { it.state is BrowseState.Loaded }
        assertEquals(1, (loaded.state as BrowseState.Loaded).entries.size)
    }

    @Test
    fun `stale filter response is ignored and layout toggles persist across refresh`() = runTest {
        val filterStarted = CompletableDeferred<Unit>()
        val filterGate = CompletableDeferred<Unit>()
        breadth.browseFavoritesHandler = { request ->
            if (request.filter != null) {
                filterStarted.complete(Unit)
                filterGate.await()
                PaginatedMediaItems(
                    items = listOf(MediaItem(id = "stale", title = "Stale")),
                    total = 1,
                    offset = 0,
                    limit = 20
                )
            } else {
                PaginatedMediaItems(
                    items = listOf(MediaItem(id = "fresh", title = "Fresh")),
                    total = 1,
                    offset = 0,
                    limit = 20
                )
            }
        }
        viewModel.load()
        viewModel.uiState.awaitState {
            (it.state as? BrowseState.Loaded)?.entries?.singleOrNull()?.id == "fresh"
        }
        viewModel.setLayout(DiscoveryLayout.Grid)
        viewModel.refresh()
        val refreshed = viewModel.uiState.awaitState {
            (it.state as? BrowseState.Loaded)?.isRefreshing == false
        }
        assertEquals(DiscoveryLayout.Grid, refreshed.query.layout)

        viewModel.openFilters()
        applyTitle("Old")
        filterStarted.await()
        viewModel.clearFilters()
        val finalState = viewModel.uiState.awaitState {
            val state = it.state as? BrowseState.Loaded
            state != null &&
                state.entries.singleOrNull()?.id == "fresh" &&
                !it.query.hasActiveFilters
        }
        filterGate.complete(Unit)
        assertEquals("fresh", (finalState.state as BrowseState.Loaded).entries.single().id)
    }

    @Test
    fun `422 on filtered or sorted favorites keeps recovery query and reset restores defaults`() =
        runFilterTest {
            breadth.browseFavoritesHandler = { request ->
                if (request.filter != null || request.sorts != listOf("added_desc")) {
                    throw MarinerError.Server(422, "raw invalid query")
                }
                singleFavorite.copy(limit = 20)
            }
            viewModel.load()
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
                DiscoverySortDraft.fromTokens(listOf("rating_desc"), "added_desc")
            )
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.state is BrowseState.Error)
            assertTrue(viewModel.uiState.value.query.hasNonDefaultSort)

            viewModel.resetQuery()
            advanceUntilIdle()
            val loaded = viewModel.uiState.value
            assertTrue(loaded.state is BrowseState.Loaded)
            assertFalse(loaded.hasActiveFilters)
            assertEquals(listOf("added_desc"), loaded.query.sort.tokens)
            val lastRequest = breadth.browseFavoritesCalls.last()
            assertNull(lastRequest.filter)
            assertEquals(listOf("added_desc"), lastRequest.sorts)
            assertNull(lastRequest.cursor)
            assertEquals(0L, lastRequest.offset)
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

    @Test
    fun `late favorites 401 cannot expire a same-user login`() =
        checkStalePage(listing, sameUser = true)

    private val listing = FilterListing { discovery, breadth, session ->
        createViewModel(discovery, breadth, session).apply { load() }
    }
}
