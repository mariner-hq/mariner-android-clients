package blue.mariner.mariner.favorites

import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.MediaItem
import blue.mariner.mariner.core.api.PaginatedMediaItems
import blue.mariner.mariner.discovery.BrowseState
import blue.mariner.mariner.discovery.DiscoveryLayout
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.testSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
internal class FavoritesViewModelTest : FavoritesViewModelFixture() {
    @Test
    fun `Back reuses loaded pages until a confirmed detail write invalidates them`() = runTest {
        breadth.browseFavoritesHandler = { request ->
            val item = if (request.offset == 0L) arrival else dune
            PaginatedMediaItems(items = listOf(item), total = 2)
        }
        viewModel.load()
        advanceUntilIdle()
        viewModel.loadMore()
        advanceUntilIdle()
        viewModel.setLayout(DiscoveryLayout.Grid)
        viewModel.load()
        advanceUntilIdle()
        assertEquals(2, breadth.browseFavoritesCalls.size)
        assertEquals(2, (viewModel.uiState.value.state as BrowseState.Loaded).entries.size)

        breadth.removeFavoriteHandler = {}
        breadth.removeFavorite("a")
        breadth.browseFavoritesHandler = { PaginatedMediaItems(items = listOf(dune), total = 1) }
        viewModel.load()
        advanceUntilIdle()
        val state = viewModel.uiState.value
        assertEquals(DiscoveryLayout.Grid, state.query.layout)
        assertEquals("b", (state.state as BrowseState.Loaded).entries.single().id)
        assertEquals(listOf(0L, 1L, 0L), breadth.browseFavoritesCalls.map { it.offset })
    }

    @Test
    fun `loads paged favorites via browse with added_desc default and dedupes pages`() = runTest {
        val firstPageGate = CompletableDeferred<Unit>()
        breadth.browseFavoritesHandler = { request ->
            when (request.offset) {
                0L -> {
                    firstPageGate.await()
                    PaginatedMediaItems(
                        items = listOf(
                            MediaItem(id = "a", title = "Arrival", year = 2016),
                            MediaItem(id = "b", title = "Dune", year = 2021)
                        ),
                        total = 3,
                        offset = 0,
                        limit = 0
                    )
                }
                else -> PaginatedMediaItems(
                    items = listOf(
                        MediaItem(id = "b", title = "Dune", year = 2021),
                        MediaItem(id = "c", title = "Moon", year = 2009)
                    ),
                    total = 3,
                    offset = request.offset ?: 0,
                    limit = 0
                )
            }
        }
        viewModel.load()
        assertEquals(BrowseState.Loading, viewModel.uiState.value.state)
        assertEquals(1, breadth.browseFavoritesCalls.size)
        val firstRequest = breadth.browseFavoritesCalls.single()
        assertEquals("favorites", firstRequest.scope.kind)
        assertNull(firstRequest.scope.id)
        assertEquals(listOf("added_desc"), firstRequest.sorts)
        assertNull(firstRequest.filter)
        assertEquals(0L, firstRequest.offset)
        assertEquals(20L, firstRequest.limit)
        assertNull(firstRequest.cursor)
        firstPageGate.complete(Unit)
        val loaded = viewModel.uiState.awaitState {
            (it.state as? BrowseState.Loaded)?.entries?.size == 2
        }
        val page = loaded.state as BrowseState.Loaded
        assertEquals(3, page.total)
        assertTrue(page.hasMore)
        assertEquals(listOf("added_desc"), loaded.query.sort.tokens)
        assertEquals(DiscoveryLayout.List, loaded.query.layout)

        viewModel.loadMore()
        viewModel.loadMore()
        val more = viewModel.uiState.awaitState {
            (it.state as? BrowseState.Loaded)?.hasMore == false
        }
        val morePage = more.state as BrowseState.Loaded
        assertEquals(listOf("a", "b", "c"), morePage.entries.map { it.id })
        assertEquals(3, morePage.total)
        assertFalse(morePage.isLoadingMore)
        assertEquals(2, breadth.browseFavoritesCalls.size)
        assertEquals(2L, breadth.browseFavoritesCalls.last().offset)
        assertEquals(listOf("added_desc"), breadth.browseFavoritesCalls.last().sorts)
    }

    @Test
    fun `refresh failure keeps list and load more failure stays inline`() = runTest {
        var calls = 0
        breadth.browseFavoritesHandler = { _ ->
            calls += 1
            when {
                calls == 1 -> PaginatedMediaItems(
                    items = listOf(arrival),
                    total = 2,
                    offset = 0,
                    limit = 0
                )
                calls == 2 -> throw MarinerError.Server(500, "raw")
                else -> throw MarinerError.Network(java.io.IOException("offline"))
            }
        }
        viewModel.load()
        viewModel.uiState.awaitState { it.state is BrowseState.Loaded }

        viewModel.refresh()
        val refreshed = viewModel.uiState.awaitState {
            (it.state as? BrowseState.Loaded)?.refreshError != null
        }
        assertEquals(
            context.getString(R.string.favorites_refreshFailed),
            (refreshed.state as BrowseState.Loaded).refreshError
        )
        assertEquals(1, refreshed.state.entries.size)

        viewModel.loadMore()
        val failedMore = viewModel.uiState.awaitState {
            (it.state as? BrowseState.Loaded)?.loadMoreError != null
        }
        val morePage = failedMore.state as BrowseState.Loaded
        assertFalse(morePage.isLoadingMore)
        assertTrue(morePage.loadMoreError.orEmpty().isNotBlank())
    }

    @Test
    fun `unauthorized routes expiry once`() = runTest {
        breadth.browseFavoritesHandler = { _ -> throw MarinerError.Unauthorized() }
        viewModel.load()
        viewModel.uiState.awaitState { it.state is BrowseState.Loading }
        assertEquals(1, session.unauthorizedCalls)
        assertNull(session.session.value)
    }

    @Test
    fun `account switch clears loaded favorites`() = runTest {
        breadth.browseFavoritesHandler = { singleFavorite }
        viewModel.load()
        viewModel.uiState.awaitState { it.state is BrowseState.Loaded }
        session.sessionState.value = testSession(userId = "user-2", username = "other")
        viewModel.uiState.awaitState { it.state is BrowseState.Loading }
        assertEquals(DiscoveryLayout.List, viewModel.uiState.value.query.layout)
    }

    @Test
    fun `refresh failure while load more is in flight clears loading flags`() = runTest {
        val loadMoreStarted = CompletableDeferred<Unit>()
        val loadMoreGate = CompletableDeferred<Unit>()
        var calls = 0
        breadth.browseFavoritesHandler = { request ->
            calls += 1
            when {
                calls == 1 -> PaginatedMediaItems(
                    items = listOf(arrival),
                    total = 3,
                    offset = 0,
                    limit = 0
                )
                calls == 2 -> {
                    loadMoreStarted.complete(Unit)
                    loadMoreGate.await()
                    PaginatedMediaItems()
                }
                else -> {
                    assertTrue(request.offset == 0L)
                    throw MarinerError.Server(500, "raw")
                }
            }
        }
        viewModel.load()
        viewModel.uiState.awaitState {
            (it.state as? BrowseState.Loaded)?.hasMore == true
        }
        viewModel.loadMore()
        loadMoreStarted.await()
        assertTrue((viewModel.uiState.value.state as BrowseState.Loaded).isLoadingMore)

        viewModel.refresh()
        val failed = viewModel.uiState.awaitState {
            (it.state as? BrowseState.Loaded)?.refreshError != null
        }
        val loaded = failed.state as BrowseState.Loaded
        assertFalse(loaded.isRefreshing)
        assertFalse(loaded.isLoadingMore)
        assertNull(loaded.loadMoreError)
        assertEquals(listOf("a"), loaded.entries.map { it.id })
        loadMoreGate.complete(Unit)
    }
}
