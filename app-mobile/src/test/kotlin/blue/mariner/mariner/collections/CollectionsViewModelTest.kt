package blue.mariner.mariner.collections

import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.sampleCollection
import blue.mariner.mariner.discovery.testSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class CollectionsViewModelTest : CollectionViewModelFixture<CollectionsViewModel>() {
    override fun createViewModel() = CollectionsViewModel(
        breadthGateway = gateway,
        sessionGateway = session,
        mapper = mapper,
        errorMessages = errors,
        context = context
    )

    @Test
    fun `loads collections with refresh failure preserved and retry`() = runTest {
        var calls = 0
        gateway.collectionsHandler = { _, _ ->
            calls += 1
            when (calls) {
                1 -> throw MarinerError.Server(500, "raw")
                2 -> listOf(sampleCollection(id = "c1", name = "Weekend", itemCount = 1))
                else -> throw MarinerError.Network(java.io.IOException("offline"))
            }
        }
        viewModel.load()
        val failed = viewModel.uiState.awaitState { it.state is CollectionsState.Error }
        assertEquals(
            context.getString(R.string.errors_requestFailed),
            (failed.state as CollectionsState.Error).message
        )

        viewModel.retry()
        val loaded = viewModel.uiState.awaitState {
            (it.state as? CollectionsState.Loaded)?.collections?.size == 1
        }
        assertEquals("Weekend", (loaded.state as CollectionsState.Loaded).collections.single().name)
        viewModel.refresh()
        val refreshFailed = viewModel.uiState.awaitState {
            (it.state as? CollectionsState.Loaded)?.refreshError != null
        }
        assertEquals(1, (refreshFailed.state as CollectionsState.Loaded).collections.size)
    }

    @Test
    fun `create rename delete mutate the list with trimming and busy gating`() = runTest {
        gateway.collectionsHandler = { _, _ ->
            listOf(sampleCollection(id = "c1", name = "Old", itemCount = 2))
        }
        val createGate = CompletableDeferred<Unit>()
        val createStarted = CompletableDeferred<Unit>()
        gateway.createCollectionHandler = { name ->
            createStarted.complete(Unit)
            createGate.await()
            sampleCollection(id = "c2", name = name, itemCount = 0)
        }
        gateway.updateCollectionHandler = { id, name ->
            sampleCollection(id = id, name = name, itemCount = 2)
        }
        viewModel.load()
        viewModel.uiState.awaitState { it.state is CollectionsState.Loaded }

        viewModel.create("   ")
        assertTrue(gateway.createCollectionCalls.isEmpty())

        viewModel.create("  New  ")
        createStarted.await()
        assertTrue(viewModel.uiState.value.isMutating)
        viewModel.create("Second")
        assertEquals(1, gateway.createCollectionCalls.size)
        assertEquals(listOf("New"), gateway.createCollectionCalls)
        createGate.complete(Unit)
        val afterCreate = viewModel.uiState.awaitState {
            val loaded = it.state as? CollectionsState.Loaded
            loaded != null && loaded.collections.size == 2 && !it.isMutating
        }
        assertEquals(
            listOf("Old", "New"),
            (afterCreate.state as CollectionsState.Loaded).collections.map { it.name }
        )

        viewModel.rename("c1", "Renamed")
        val renamed = viewModel.uiState.awaitState {
            val loaded = it.state as? CollectionsState.Loaded
            loaded != null && loaded.collections.any { it.name == "Renamed" } && !it.isMutating
        }
        assertEquals(
            listOf("c1" to "Renamed"),
            gateway.updateCollectionCalls
        )
        assertEquals(2, (renamed.state as CollectionsState.Loaded).collections.size)

        viewModel.delete("c2")
        val deleted = viewModel.uiState.awaitState {
            val loaded = it.state as? CollectionsState.Loaded
            loaded != null && loaded.collections.size == 1 && !it.isMutating
        }
        assertEquals("c1", (deleted.state as CollectionsState.Loaded).collections.single().id)
        assertEquals(listOf("c2"), gateway.deleteCollectionCalls)
    }

    @Test
    fun `mutation failures stay inline and unauthorized routes expiry once`() = runTest {
        gateway.collectionsHandler = { _, _ ->
            listOf(sampleCollection(id = "c1", name = "Old"))
        }
        gateway.createCollectionHandler = { throw MarinerError.Server(500, "raw") }
        gateway.deleteCollectionHandler = { throw MarinerError.Unauthorized() }
        viewModel.load()
        viewModel.uiState.awaitState { it.state is CollectionsState.Loaded }

        viewModel.create("New")
        val failed = viewModel.uiState.awaitState { it.mutationError != null }
        assertEquals(
            context.getString(R.string.collections_createFailed),
            failed.mutationError
        )
        assertFalse(failed.isMutating)

        viewModel.delete("c1")
        viewModel.uiState.awaitState { it.state is CollectionsState.Loading }
        assertEquals(1, session.unauthorizedCalls)
        assertNull(session.session.value)
    }

    @Test
    fun `account switch clears and fences stale mutation responses`() = runTest {
        gateway.collectionsHandler = { _, _ -> listOf(sampleCollection()) }
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        gateway.createCollectionHandler = { name ->
            started.complete(Unit)
            gate.await()
            sampleCollection(id = "new", name = name)
        }
        viewModel.load()
        viewModel.uiState.awaitState { it.state is CollectionsState.Loaded }
        viewModel.create("New")
        started.await()
        session.sessionState.value = testSession(userId = "user-2", username = "other")
        viewModel.uiState.awaitState { it.state is CollectionsState.Loading }
        gate.complete(Unit)
        viewModel.uiState.awaitState { it.state is CollectionsState.Loading }
        assertEquals(CollectionsState.Loading, viewModel.uiState.value.state)
    }
}
