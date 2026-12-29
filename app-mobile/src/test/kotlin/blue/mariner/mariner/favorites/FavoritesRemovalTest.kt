package blue.mariner.mariner.favorites

import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.MediaItem
import blue.mariner.mariner.core.api.PaginatedMediaItems
import blue.mariner.mariner.discovery.BrowseState
import blue.mariner.mariner.discovery.DiscoveryLayout
import blue.mariner.mariner.discovery.DiscoverySortDraft
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.runFilterTest
import blue.mariner.mariner.discovery.testSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
internal class FavoritesRemovalTest : FavoritesViewModelFixture() {
    @Test
    fun `a refresh captured before removal cannot resurrect the removed favorite`() = runTest {
        val stale = CompletableDeferred<Unit>()
        val initial = singleFavorite
        var calls = 0
        breadth.browseFavoritesHandler = {
            when (++calls) {
                1 -> initial
                2 -> withContext(NonCancellable) {
                    stale.await()
                    initial
                }
                else -> PaginatedMediaItems()
            }
        }
        breadth.removeFavoriteHandler = {}
        viewModel.load()
        advanceUntilIdle()
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(2, calls)
        viewModel.removeFavorite("a")
        advanceUntilIdle()
        stale.complete(Unit)
        advanceUntilIdle()
        val loaded = viewModel.uiState.value.state as BrowseState.Loaded
        assertTrue(loaded.entries.isEmpty())
        assertEquals(0L, loaded.total)
        assertFalse(loaded.isRefreshing)
        assertTrue(viewModel.uiState.value.busyItemIds.isEmpty())
    }

    @Test
    fun `failed refresh cannot strand a pending removal`() = runTest {
        val removal = CompletableDeferred<Unit>()
        breadth.removeFavoriteHandler = { removal.await() }
        breadth.browseFavoritesHandler = {
            singleFavorite
        }
        viewModel.load()
        advanceUntilIdle()
        viewModel.removeFavorite("a")
        advanceUntilIdle()
        breadth.browseFavoritesHandler = { throw MarinerError.Server(500) }
        viewModel.refresh()
        advanceUntilIdle()
        assertTrue((viewModel.uiState.value.state as BrowseState.Loaded).refreshError != null)
        assertEquals(setOf("a"), viewModel.uiState.value.busyItemIds)
        removal.complete(Unit)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.busyItemIds.isEmpty())
        assertTrue((viewModel.uiState.value.state as BrowseState.Loaded).entries.isEmpty())
    }

    @Test
    fun `remove favorite is busy gated updates list and total and reports errors inline`() =
        runTest {
            breadth.browseFavoritesHandler = { _ ->
                PaginatedMediaItems(
                    items = listOf(arrival, dune),
                    total = 2,
                    offset = 0,
                    limit = 0
                )
            }
            val gate = CompletableDeferred<Unit>()
            val started = CompletableDeferred<Unit>()
            breadth.removeFavoriteHandler = { id ->
                if (id == "a") {
                    started.complete(Unit)
                    gate.await()
                } else {
                    throw MarinerError.Server(500, "raw")
                }
            }
            viewModel.load()
            viewModel.uiState.awaitState { it.state is BrowseState.Loaded }

            viewModel.removeFavorite("a")
            started.await()
            assertTrue(viewModel.uiState.value.busyItemIds.contains("a"))
            viewModel.removeFavorite("a")
            assertEquals(1, breadth.removeFavoriteCalls.count { it == "a" })
            gate.complete(Unit)
            val removed = viewModel.uiState.awaitState {
                val loaded = it.state as? BrowseState.Loaded
                loaded != null && loaded.entries.size == 1 && it.busyItemIds.isEmpty()
            }
            val loaded = removed.state as BrowseState.Loaded
            assertEquals(listOf("b"), loaded.entries.map { it.id })
            assertEquals(1, loaded.total)
            assertTrue(removed.busyItemIds.isEmpty())

            viewModel.removeFavorite("b")
            val failed = viewModel.uiState.awaitState { it.itemErrors.containsKey("b") }
            assertEquals(
                context.getString(R.string.favorites_removeFailed),
                failed.itemErrors["b"]
            )
            assertEquals(listOf("b"), (failed.state as BrowseState.Loaded).entries.map { it.id })
        }

    @Test
    fun `stale remove response after account switch does not mutate the new account`() = runTest {
        breadth.browseFavoritesHandler = { _ ->
            singleFavorite
        }
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        breadth.removeFavoriteHandler = {
            started.complete(Unit)
            gate.await()
        }
        viewModel.load()
        viewModel.uiState.awaitState { it.state is BrowseState.Loaded }
        viewModel.removeFavorite("a")
        started.await()
        session.sessionState.value = testSession(userId = "user-2", username = "other")
        viewModel.uiState.awaitState { it.state is BrowseState.Loading }
        gate.complete(Unit)
        viewModel.uiState.awaitState { it.state is BrowseState.Loading }
        assertEquals(BrowseState.Loading, viewModel.uiState.value.state)
    }

    @Test
    fun `removing a favorite shifts pagination so load more does not skip an item`() =
        checkRemoval(RemovalOrder.BeforePaging)

    @Test
    fun `removing a favorite keeps active filter sort and layout`() = runTest {
        breadth.browseFavoritesHandler = { request ->
            PaginatedMediaItems(
                items = listOf(arrival),
                total = 2,
                offset = request.offset ?: 0,
                limit = request.limit ?: 20
            )
        }
        viewModel.load()
        viewModel.uiState.awaitState { it.state is BrowseState.Loaded }
        viewModel.setLayout(DiscoveryLayout.Grid)
        viewModel.applySort(DiscoverySortDraft.fromTokens(listOf("rating_desc"), "added_desc"))
        viewModel.uiState.awaitState {
            breadth.browseFavoritesCalls.last().sorts ==
                listOf("rating_desc")
        }
        viewModel.openFilters()
        applyTitle("Arrival")
        viewModel.uiState.awaitState {
            it.query.filter.appliedCount == 1 && it.state is BrowseState.Loaded
        }

        viewModel.removeFavorite("a")
        val removed = viewModel.uiState.awaitState {
            val loaded = it.state as? BrowseState.Loaded
            loaded != null && loaded.entries.isEmpty() && it.busyItemIds.isEmpty()
        }
        assertEquals(1L, (removed.state as BrowseState.Loaded).total)
        assertTrue(removed.query.hasActiveFilters)
        assertEquals(listOf("rating_desc"), removed.query.sort.tokens)
        assertEquals(DiscoveryLayout.Grid, removed.query.layout)
        assertEquals(
            Json.parseToJsonElement(
                """{"kind":"group","conjunction":"and","children":[{"kind":"clause","field":"title","operator":"contains","value":{"type":"text","value":"Arrival"}}]}"""
            ),
            breadth.browseFavoritesCalls.last().filter
        )
    }

    @Test
    fun `same-user login cancels queued favorite removal before dispatch`() = runFilterTest {
        breadth.browseFavoritesHandler = {
            singleFavorite
        }
        viewModel.load()
        advanceUntilIdle()
        viewModel.removeFavorite("a")
        assertEquals(setOf("a"), viewModel.uiState.value.busyItemIds)
        session.relogin()
        advanceUntilIdle()
        assertTrue(breadth.removeFavoriteCalls.isEmpty())
        val reset = viewModel.uiState.value
        assertEquals(BrowseState.Loading, reset.state)
        assertTrue(reset.busyItemIds.isEmpty())
        assertTrue(reset.itemErrors.isEmpty())
    }

    @Test
    fun `removal while load more is in flight discards stale pre-removal page`() =
        checkRemoval(RemovalOrder.BeforePageDelivery)

    @Test
    fun `removal while load more is in flight ignores post-removal empty page`() =
        checkRemoval(RemovalOrder.BeforePageRead)

    @Test
    fun `removal finishing after load more applies keeps totals and next offset consistent`() =
        checkRemoval(RemovalOrder.AfterPaging)

    @Test
    fun `page arriving during removal preserves busy state until the removal completes`() =
        checkRemoval(RemovalOrder.DuringRemoval)

    private enum class RemovalOrder {
        BeforePaging,
        BeforePageDelivery,
        BeforePageRead,
        AfterPaging,
        DuringRemoval
    }

    private fun checkRemoval(order: RemovalOrder) = runTest {
        val items = (1..21).map { MediaItem(id = "item-$it", title = "Item $it") }.toMutableList()
        val releasePage = CompletableDeferred<Unit>()
        val releaseRemoval = CompletableDeferred<Unit>()
        breadth.browseFavoritesHandler = { request ->
            val offset = request.offset ?: 0L
            val limit = request.limit ?: 20L
            fun page() = PaginatedMediaItems(
                items = items.drop(offset.toInt()).take(limit.toInt()),
                total = items.size.toLong(),
                offset = offset,
                limit = limit
            )
            if (offset == 20L) {
                val snapshot = if (order == RemovalOrder.BeforePageRead) null else page()
                withContext(NonCancellable) { releasePage.await() }
                snapshot ?: page()
            } else {
                page()
            }
        }
        breadth.removeFavoriteHandler = { id ->
            releaseRemoval.await()
            items.removeAll { it.id == id }
        }
        fun loaded(): BrowseState.Loaded = viewModel.uiState.value.state as BrowseState.Loaded
        fun requestPage() {
            viewModel.loadMore()
            advanceUntilIdle()
            assertEquals(20L, breadth.browseFavoritesCalls.last().offset)
            assertTrue(loaded().isLoadingMore)
        }
        fun deliverPage() {
            releasePage.complete(Unit)
            advanceUntilIdle()
            assertEquals(21, loaded().entries.size)
            assertFalse(loaded().isLoadingMore)
        }
        viewModel.load()
        advanceUntilIdle()
        assertEquals(20, loaded().entries.size)
        assertEquals(20, loaded().nextOffset)
        assertTrue(loaded().hasMore)
        if (order != RemovalOrder.BeforePaging) requestPage()
        if (order == RemovalOrder.AfterPaging) deliverPage()
        viewModel.removeFavorite("item-1")
        advanceUntilIdle()
        if (order == RemovalOrder.DuringRemoval) deliverPage()
        assertEquals(setOf("item-1"), viewModel.uiState.value.busyItemIds)
        releaseRemoval.complete(Unit)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.busyItemIds.isEmpty())
        if (!releasePage.isCompleted) {
            // Drain the late response before checking that it cannot restore the old offset.
            releasePage.complete(Unit)
            advanceUntilIdle()
            val shifted = loaded()
            assertEquals((2..20).map { "item-$it" }, shifted.entries.map { it.id })
            assertEquals(20L, shifted.total)
            assertEquals(19, shifted.nextOffset)
            assertTrue(shifted.hasMore)
            assertFalse(shifted.isLoadingMore)
            viewModel.loadMore()
            advanceUntilIdle()
            assertEquals(19L, breadth.browseFavoritesCalls.last().offset)
        }
        val all = loaded()
        assertEquals((2..21).map { "item-$it" }, all.entries.map { it.id })
        assertEquals(20L, all.total)
        assertEquals(20, all.nextOffset)
        assertFalse(all.hasMore)
        assertFalse(all.isLoadingMore)
    }
}
