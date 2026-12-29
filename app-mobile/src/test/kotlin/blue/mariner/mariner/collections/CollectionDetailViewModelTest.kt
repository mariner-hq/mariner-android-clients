package blue.mariner.mariner.collections

import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PaginatedLibraryEntries
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.sampleCollection
import blue.mariner.mariner.discovery.sampleMediaEntry
import blue.mariner.mariner.discovery.sampleShowEntry
import blue.mariner.mariner.discovery.testSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class CollectionDetailViewModelTest : CollectionDetailFixture() {
    @Test
    fun `removing a member cancels a stale page and permits paging at the shifted offset`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            gateway.collectionItemsHandler = { _, offset, _ ->
                when (offset) {
                    0L -> collectionPage("m1", "m2").copy(total = 3)
                    2L -> {
                        withContext(NonCancellable) { gate.await() }
                        throw MarinerError.Unauthorized()
                    }
                    else -> collectionPage("m3").copy(offset = 1, total = 2)
                }
            }
            viewModel.load("c1", "Original")
            viewModel.loadMore()
            val initial = viewModel.uiState.value.state as CollectionDetailState.Loaded
            assertTrue(initial.isLoadingMore)
            viewModel.removeEntry(initial.entries.first())
            viewModel.loadMore()
            gate.complete(Unit)
            runCurrent()
            val page = viewModel.uiState.value.state as CollectionDetailState.Loaded
            assertFalse(page.isLoadingMore)
            assertEquals(0, session.unauthorizedCalls)
            assertEquals(listOf(0L, 2L, 1L), gateway.collectionItemsCalls.map { it.offset })
            assertEquals(listOf("m2", "m3"), page.entries.map { it.id })
        }

    @Test
    fun `rename does not orphan a pending entry removal`() = runTest {
        val gate = CompletableDeferred<Unit>()
        gateway.collectionItemsHandler = { _, _, _ -> collectionPage("m1", "m2") }
        gateway.removeCollectionItemHandler = { _, _ -> gate.await() }
        viewModel.load("c1", "Original")
        val initial = viewModel.uiState.value.state as CollectionDetailState.Loaded
        viewModel.removeEntry(initial.entries.first())
        viewModel.rename("Renamed")
        gate.complete(Unit)
        runCurrent()

        val result = viewModel.uiState.value
        assertEquals("Renamed", result.collectionName)
        assertTrue(result.removingEntryIds.isEmpty())
        val page = result.state as CollectionDetailState.Loaded
        assertEquals(listOf("m2"), page.entries.map { it.id })
        assertEquals(1, page.nextOffset)
    }

    @Test
    fun `foreground refresh cannot strand a rename or replace its title`() = runTest {
        val gate = CompletableDeferred<Unit>()
        gateway.updateCollectionHandler = { id, name ->
            gate.await()
            sampleCollection(id = id, name = name)
        }
        viewModel.load("c1", "Original")
        viewModel.rename("Renamed")
        viewModel.onForeground()
        gate.complete(Unit)
        runCurrent()
        assertFalse(viewModel.uiState.value.isMutating)
        assertEquals("Renamed", viewModel.uiState.value.collectionName)
    }

    @Test
    fun `loads collection metadata and pages deduped entries with title fallback`() = runTest {
        gateway.collectionHandler = { id ->
            sampleCollection(id = id, name = "Weekend", itemCount = 3)
        }
        gateway.collectionItemsHandler = { _, offset, _ ->
            when (offset) {
                0L -> PaginatedLibraryEntries(
                    items = listOf(
                        sampleMediaEntry(id = "m1", title = "Arrival"),
                        sampleShowEntry(id = "s1", title = "Show")
                    ),
                    total = 3,
                    offset = 0,
                    limit = 0
                )
                else -> PaginatedLibraryEntries(
                    items = listOf(
                        sampleShowEntry(id = "s1", title = "Show"),
                        sampleMediaEntry(id = "m2", title = "Dune")
                    ),
                    total = 3,
                    offset = offset ?: 0,
                    limit = 0
                )
            }
        }
        assertEquals("", viewModel.uiState.value.collectionName)
        viewModel.load("collection-1", "Route Name")
        val loaded = viewModel.uiState.awaitState {
            (it.state as? CollectionDetailState.Loaded)?.entries?.size == 2
        }
        assertEquals("collection-1", loaded.collectionId)
        assertEquals("Weekend", loaded.collectionName)
        val page = loaded.state as CollectionDetailState.Loaded
        assertEquals(3, page.total)
        assertTrue(page.hasMore)
        assertEquals(listOf("m1", "s1"), page.entries.map { it.id })

        viewModel.loadMore()
        val more = viewModel.uiState.awaitState {
            (it.state as? CollectionDetailState.Loaded)?.hasMore == false
        }
        val morePage = more.state as CollectionDetailState.Loaded
        assertEquals(listOf("m1", "s1", "m2"), morePage.entries.map { it.id })
        assertEquals(3, morePage.total)
        assertEquals(3, morePage.entries.size)
    }

    @Test
    fun `remove entry is busy per entry removes on success and errors inline`() = runTest {
        gateway.collectionHandler =
            { id -> sampleCollection(id = id, name = "Weekend", itemCount = 2) }
        gateway.collectionItemsHandler = { _, _, _ ->
            PaginatedLibraryEntries(
                items = listOf(
                    sampleMediaEntry(id = "m1", title = "Arrival"),
                    sampleShowEntry(id = "s1", title = "Show")
                ),
                total = 2,
                offset = 0,
                limit = 0
            )
        }
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        gateway.removeCollectionItemHandler = { _, itemId ->
            if (itemId == "m1") {
                started.complete(Unit)
                gate.await()
            } else {
                throw MarinerError.Server(500, "raw")
            }
        }
        viewModel.load("collection-1", "Weekend")
        val initial = viewModel.uiState.awaitState {
            it.state is CollectionDetailState.Loaded
        }
        val first = (initial.state as CollectionDetailState.Loaded).entries.first()

        viewModel.removeEntry(first)
        started.await()
        assertTrue(viewModel.uiState.value.removingEntryIds.contains("m1"))
        viewModel.removeEntry(first)
        assertEquals(1, gateway.removeCollectionItemCalls.size)
        gate.complete(Unit)
        val removed = viewModel.uiState.awaitState {
            val loaded = it.state as? CollectionDetailState.Loaded
            loaded != null && loaded.entries.size == 1 && it.removingEntryIds.isEmpty()
        }
        val loaded = removed.state as CollectionDetailState.Loaded
        assertEquals(listOf("s1"), loaded.entries.map { it.id })
        assertEquals(1, loaded.total)

        viewModel.removeEntry(loaded.entries.first())
        val failed = viewModel.uiState.awaitState { it.removeErrors.containsKey("s1") }
        assertEquals(
            context.getString(R.string.collections_removeItemFailed),
            failed.removeErrors["s1"]
        )
        assertEquals(1, (failed.state as CollectionDetailState.Loaded).entries.size)
    }

    @Test
    fun `rename updates name and delete marks deleted with busy and error states`() = runTest {
        gateway.collectionHandler = { id -> sampleCollection(id = id, name = "Old", itemCount = 0) }
        gateway.updateCollectionHandler = { id, name ->
            sampleCollection(id = id, name = name, itemCount = 0)
        }
        viewModel.load("collection-1", "Route")
        viewModel.uiState.awaitState { it.state is CollectionDetailState.Loaded }

        viewModel.rename("  Renamed  ")
        val renamed = viewModel.uiState.awaitState {
            it.collectionName == "Renamed" && !it.isMutating
        }
        assertEquals(listOf("collection-1" to "Renamed"), gateway.updateCollectionCalls)
        assertFalse(renamed.deleted)

        viewModel.delete()
        val deleted = viewModel.uiState.awaitState { it.deleted }
        assertEquals(listOf("collection-1"), gateway.deleteCollectionCalls)
        assertFalse(deleted.isMutating)
        assertNull(deleted.mutationError)
    }

    @Test
    fun `foreground refresh after retry and unauthorized delete`() = runTest {
        var calls = 0
        gateway.collectionHandler = { id ->
            calls += 1
            when (calls) {
                1 -> throw MarinerError.Server(500, "raw")
                else -> sampleCollection(id = id, name = "Name $calls", itemCount = 0)
            }
        }
        viewModel.load("collection-1", "Fallback")
        val failed = viewModel.uiState.awaitState { it.state is CollectionDetailState.Error }
        assertEquals("Fallback", failed.collectionName)
        assertEquals(
            context.getString(R.string.errors_requestFailed),
            (failed.state as CollectionDetailState.Error).message
        )

        viewModel.retry()
        viewModel.uiState.awaitState { it.state is CollectionDetailState.Loaded }
        val before = calls
        viewModel.onForeground()
        val refreshed = viewModel.uiState.awaitState {
            (it.state as? CollectionDetailState.Loaded)?.isRefreshing == false &&
                calls > before &&
                it.collectionName == "Name $calls"
        }
        assertTrue(refreshed.collectionName.startsWith("Name"))

        gateway.deleteCollectionHandler = { throw MarinerError.Unauthorized() }
        viewModel.delete()
        viewModel.uiState.awaitState { it.state is CollectionDetailState.Loading }
        assertEquals(1, session.unauthorizedCalls)
    }

    @Test
    fun `account switch clears the loaded collection`() = runTest {
        gateway.collectionHandler =
            { id -> sampleCollection(id = id, name = "X", itemCount = 0) }
        viewModel.load("collection-1", "X")
        viewModel.uiState.awaitState { it.state is CollectionDetailState.Loaded }
        session.sessionState.value = testSession(userId = "user-2", username = "other")
        viewModel.uiState.awaitState { it.state is CollectionDetailState.Loading }
        assertEquals("", viewModel.uiState.value.collectionId)
    }

    @Test
    fun `removing a collection entry shifts pagination so load more does not skip an item`() =
        runTest {
            val serverItems = (1..21).map { index ->
                sampleMediaEntry(id = "item-$index", title = "Item $index")
            }.toMutableList()
            serveCollection(serverItems)
            viewModel.load("collection-1", "Weekend")
            val initial = viewModel.uiState.awaitState {
                (it.state as? CollectionDetailState.Loaded)?.entries?.size == 20
            }
            val page = initial.state as CollectionDetailState.Loaded
            assertTrue(page.hasMore)
            assertEquals(20, page.nextOffset)

            viewModel.removeEntry(page.entries.first())
            val afterRemove = viewModel.uiState.awaitState {
                val loaded = it.state as? CollectionDetailState.Loaded
                loaded != null && loaded.entries.size == 19 && it.removingEntryIds.isEmpty()
            }
            val shifted = afterRemove.state as CollectionDetailState.Loaded
            assertEquals(20L, shifted.total)
            assertEquals(19, shifted.nextOffset)
            assertTrue(shifted.hasMore)

            viewModel.loadMore()
            val loadedAll = viewModel.uiState.awaitState {
                (it.state as? CollectionDetailState.Loaded)?.hasMore == false
            }
            val all = loadedAll.state as CollectionDetailState.Loaded
            assertEquals(19L, gateway.collectionItemsCalls.last().offset)
            assertEquals((2..21).map { "item-$it" }, all.entries.map { it.id })
            assertEquals(20L, all.total)
            assertFalse(all.hasMore)
        }

    @Test
    fun `refresh failure while load more is in flight clears loading flags`() = runTest {
        gateway.collectionHandler = { id -> sampleCollection(id = id, name = "Weekend") }
        val loadMoreStarted = CompletableDeferred<Unit>()
        val loadMoreGate = CompletableDeferred<Unit>()
        var calls = 0
        gateway.collectionItemsHandler = { _, offset, _ ->
            calls += 1
            when {
                calls == 1 -> PaginatedLibraryEntries(
                    items = listOf(sampleMediaEntry(id = "m1")),
                    total = 3,
                    offset = 0,
                    limit = 0
                )
                calls == 2 -> {
                    loadMoreStarted.complete(Unit)
                    loadMoreGate.await()
                    PaginatedLibraryEntries()
                }
                else -> {
                    assertTrue(offset == 0L)
                    throw MarinerError.Server(500, "raw")
                }
            }
        }
        viewModel.load("collection-1", "Weekend")
        viewModel.uiState.awaitState {
            (it.state as? CollectionDetailState.Loaded)?.hasMore == true
        }
        viewModel.loadMore()
        loadMoreStarted.await()
        assertTrue(
            (viewModel.uiState.value.state as CollectionDetailState.Loaded).isLoadingMore
        )

        viewModel.refresh()
        val failed = viewModel.uiState.awaitState {
            (it.state as? CollectionDetailState.Loaded)?.refreshError != null
        }
        val loaded = failed.state as CollectionDetailState.Loaded
        assertFalse(loaded.isRefreshing)
        assertFalse(loaded.isLoadingMore)
        assertNull(loaded.loadMoreError)
        assertEquals(listOf("m1"), loaded.entries.map { it.id })
        loadMoreGate.complete(Unit)
    }

    @Test
    fun `route entry refreshes a retained loaded collection`() = runTest {
        var calls = 0
        gateway.collectionHandler = { id ->
            calls += 1
            sampleCollection(id = id, name = "Weekend", itemCount = calls.toLong())
        }
        viewModel.onRouteEntered("collection-1", "Weekend")
        viewModel.uiState.awaitState { it.state is CollectionDetailState.Loaded }
        assertEquals(1, gateway.collectionCalls.size)

        viewModel.onRouteEntered("collection-1", "Weekend")
        viewModel.uiState.awaitState {
            (it.state as? CollectionDetailState.Loaded)?.isRefreshing == false && calls == 2
        }
        assertEquals(2, gateway.collectionCalls.size)
        assertEquals(2, gateway.collectionItemsCalls.size)
    }
}
