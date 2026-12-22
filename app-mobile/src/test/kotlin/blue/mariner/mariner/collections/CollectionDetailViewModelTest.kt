package blue.mariner.mariner.collections

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PaginatedLibraryEntries
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.DiscoveryBreadthMapper
import blue.mariner.mariner.discovery.DiscoveryContentMapper
import blue.mariner.mariner.discovery.FakeDiscoveryBreadthGateway
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.GenreLabels
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.sampleCollection
import blue.mariner.mariner.discovery.sampleMediaEntry
import blue.mariner.mariner.discovery.sampleShowEntry
import blue.mariner.mariner.discovery.testSession
import blue.mariner.mariner.error.MarinerErrorMessages
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CollectionDetailViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `loads collection metadata and pages deduped entries with title fallback`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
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
        val viewModel = createViewModel(gateway)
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
        val gateway = FakeDiscoveryBreadthGateway()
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
        val viewModel = createViewModel(gateway)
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
        val gateway = FakeDiscoveryBreadthGateway()
        gateway.collectionHandler = { id -> sampleCollection(id = id, name = "Old", itemCount = 0) }
        gateway.collectionItemsHandler = { _, _, _ -> PaginatedLibraryEntries() }
        gateway.updateCollectionHandler = { id, name ->
            sampleCollection(id = id, name = name, itemCount = 0)
        }
        val viewModel = createViewModel(gateway)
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
    fun `errors unauthorized foreground refresh and account fencing`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        var calls = 0
        gateway.collectionHandler = { id ->
            calls += 1
            when (calls) {
                1 -> throw MarinerError.Server(500, "raw")
                else -> sampleCollection(id = id, name = "Name $calls", itemCount = 0)
            }
        }
        gateway.collectionItemsHandler = { _, _, _ -> PaginatedLibraryEntries() }
        val session = FakeSessionGateway()
        val viewModel = createViewModel(gateway, session)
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

        val freshGateway = FakeDiscoveryBreadthGateway()
        freshGateway.collectionHandler =
            { id -> sampleCollection(id = id, name = "X", itemCount = 0) }
        freshGateway.collectionItemsHandler = { _, _, _ -> PaginatedLibraryEntries() }
        val freshSession = FakeSessionGateway()
        val freshViewModel = createViewModel(freshGateway, freshSession)
        freshViewModel.load("collection-1", "X")
        freshViewModel.uiState.awaitState { it.state is CollectionDetailState.Loaded }
        freshSession.sessionState.value = testSession(userId = "user-2", username = "other")
        freshViewModel.uiState.awaitState { it.state is CollectionDetailState.Loading }
        assertEquals("", freshViewModel.uiState.value.collectionId)
    }

    @Test
    fun `removing a collection entry shifts pagination so load more does not skip an item`() =
        runTest {
            val gateway = FakeDiscoveryBreadthGateway()
            val serverItems = (1..21).map { index ->
                sampleMediaEntry(id = "item-$index", title = "Item $index")
            }.toMutableList()
            gateway.collectionHandler = { id ->
                sampleCollection(id = id, name = "Weekend", itemCount = serverItems.size.toLong())
            }
            gateway.collectionItemsHandler = { _, offset, limit ->
                val start = (offset ?: 0L).toInt()
                val size = (limit ?: 20L).toInt()
                PaginatedLibraryEntries(
                    items = serverItems.drop(start).take(size),
                    total = serverItems.size.toLong(),
                    offset = offset ?: 0L,
                    limit = limit ?: 20L
                )
            }
            gateway.removeCollectionItemHandler = { _, itemId ->
                serverItems.removeAll { it.item?.id == itemId }
            }
            val viewModel = createViewModel(gateway)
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
        val gateway = FakeDiscoveryBreadthGateway()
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
        val viewModel = createViewModel(gateway)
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
        val gateway = FakeDiscoveryBreadthGateway()
        var calls = 0
        gateway.collectionHandler = { id ->
            calls += 1
            sampleCollection(id = id, name = "Weekend", itemCount = calls.toLong())
        }
        gateway.collectionItemsHandler = { _, _, _ -> PaginatedLibraryEntries() }
        val viewModel = createViewModel(gateway)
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

    private fun createViewModel(
        gateway: FakeDiscoveryBreadthGateway,
        session: FakeSessionGateway = FakeSessionGateway()
    ): CollectionDetailViewModel = CollectionDetailViewModel(
        breadthGateway = gateway,
        sessionGateway = session,
        mapper = DiscoveryBreadthMapper(
            context,
            DiscoveryContentMapper(context),
            GenreLabels(context)
        ),
        errorMessages = MarinerErrorMessages(context),
        context = context
    )
}
