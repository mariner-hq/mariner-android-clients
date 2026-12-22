package blue.mariner.mariner.collections

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.AddCollectionItemRequest
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.AddItemCall
import blue.mariner.mariner.discovery.DiscoveryBreadthMapper
import blue.mariner.mariner.discovery.DiscoveryContentMapper
import blue.mariner.mariner.discovery.FakeDiscoveryBreadthGateway
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.GenreLabels
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.sampleCollection
import blue.mariner.mariner.discovery.testSession
import blue.mariner.mariner.error.MarinerErrorMessages
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AddToCollectionViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `loads membership probe for item and show targets`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        gateway.collectionsHandler = { _, _ ->
            listOf(
                sampleCollection(id = "c1", name = "In", itemCount = 2, containsTarget = true),
                sampleCollection(id = "c2", name = "Out", itemCount = 1, containsTarget = false)
            )
        }
        val viewModel = createViewModel(gateway)

        viewModel.load(CollectionTargetKind.Item, "item-1", "Arrival")
        val itemLoaded = viewModel.uiState.awaitState {
            it.state is AddToCollectionState.Loaded
        }
        assertEquals(listOf("item-1" to null), gateway.collectionsCalls)
        val itemCollections =
            (itemLoaded.state as AddToCollectionState.Loaded).collections
        assertEquals(listOf(true, false), itemCollections.map { it.containsTarget })
        assertEquals(
            context.getString(R.string.common_itemCount, 2L),
            itemCollections[0].itemCountLabel
        )

        viewModel.load(CollectionTargetKind.Show, "show-1", "The Show")
        viewModel.uiState.awaitState {
            it.target?.kind == CollectionTargetKind.Show &&
                it.state is AddToCollectionState.Loaded
        }
        assertTrue(gateway.collectionsCalls.contains(null to "show-1"))
    }

    @Test
    fun `toggle adds or removes with exactly one target field and updates counts`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        gateway.collectionsHandler = { _, _ ->
            listOf(
                sampleCollection(id = "c1", name = "In", itemCount = 2, containsTarget = true),
                sampleCollection(id = "c2", name = "Out", itemCount = 1, containsTarget = false)
            )
        }
        val viewModel = createViewModel(gateway)
        viewModel.load(CollectionTargetKind.Item, "item-1", "Arrival")
        val initial = viewModel.uiState.awaitState {
            it.state is AddToCollectionState.Loaded
        }
        val collections = (initial.state as AddToCollectionState.Loaded).collections

        viewModel.toggle(collections[1])
        val added = viewModel.uiState.awaitState {
            val loaded = it.state as? AddToCollectionState.Loaded
            loaded?.collections?.get(1)?.containsTarget == true && it.busyCollectionIds.isEmpty()
        }
        val request = gateway.addCollectionItemCalls.single().request
        assertEquals(AddCollectionItemRequest(mediaItemId = "item-1", showId = null), request)
        val addedCollection = (added.state as AddToCollectionState.Loaded).collections[1]
        assertEquals(2, addedCollection.itemCount)
        assertEquals(
            context.getString(R.string.common_itemCount, 2L),
            addedCollection.itemCountLabel
        )

        viewModel.toggle((added.state as AddToCollectionState.Loaded).collections[0])
        val removed = viewModel.uiState.awaitState {
            val loaded = it.state as? AddToCollectionState.Loaded
            loaded?.collections?.get(0)?.containsTarget == false && it.busyCollectionIds.isEmpty()
        }
        assertEquals(
            AddItemCall("c2", AddCollectionItemRequest(mediaItemId = "item-1")),
            gateway.addCollectionItemCalls.first()
        )
        assertEquals("c1", gateway.removeCollectionItemCalls.single().id)
        assertEquals("item-1", gateway.removeCollectionItemCalls.single().itemId)
        val removedCollection = (removed.state as AddToCollectionState.Loaded).collections[0]
        assertEquals(1, removedCollection.itemCount)

        viewModel.load(CollectionTargetKind.Show, "show-1", "Show")
        val showLoaded = viewModel.uiState.awaitState {
            it.target?.kind == CollectionTargetKind.Show && it.state is AddToCollectionState.Loaded
        }
        viewModel.toggle((showLoaded.state as AddToCollectionState.Loaded).collections[1])
        viewModel.uiState.awaitState {
            val loaded = it.state as? AddToCollectionState.Loaded
            loaded?.collections?.get(1)?.containsTarget == true && it.busyCollectionIds.isEmpty()
        }
        assertEquals(
            AddCollectionItemRequest(showId = "show-1"),
            gateway.addCollectionItemCalls.last().request
        )
    }

    @Test
    fun `create and add creates collection then adds target and trims name`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        gateway.collectionsHandler = { _, _ -> emptyList() }
        gateway.createCollectionHandler = { name ->
            sampleCollection(id = "created", name = name, itemCount = 0)
        }
        val viewModel = createViewModel(gateway)
        viewModel.load(CollectionTargetKind.Item, "item-1", "Arrival")
        viewModel.uiState.awaitState { it.state is AddToCollectionState.Loaded }

        viewModel.onNewNameChange("   ")
        viewModel.createAndAdd()
        assertTrue(gateway.createCollectionCalls.isEmpty())
        viewModel.onNewNameChange("  Favorites list  ")
        viewModel.createAndAdd()
        val created = viewModel.uiState.awaitState {
            val loaded = it.state as? AddToCollectionState.Loaded
            loaded?.collections?.any { it.id == "created" && it.containsTarget == true } == true &&
                !it.isCreating
        }
        assertEquals(listOf("Favorites list"), gateway.createCollectionCalls)
        assertEquals(
            AddCollectionItemRequest(mediaItemId = "item-1"),
            gateway.addCollectionItemCalls.single().request
        )
        assertEquals("", created.newName)
        val collection = (created.state as AddToCollectionState.Loaded).collections.single()
        assertEquals(1, collection.itemCount)
        assertEquals(context.getString(R.string.common_itemCount, 1L), collection.itemCountLabel)
    }

    @Test
    fun `toggle and create errors unauthorized and account switch fence`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        gateway.collectionsHandler = { _, _ ->
            listOf(sampleCollection(id = "c1", containsTarget = false))
        }
        gateway.addCollectionItemHandler = { _, _ -> throw MarinerError.Server(500, "raw") }
        gateway.createCollectionHandler = { throw MarinerError.Unauthorized() }
        val session = FakeSessionGateway()
        val viewModel = createViewModel(gateway, session)
        viewModel.load(CollectionTargetKind.Item, "item-1", "Arrival")
        val loaded = viewModel.uiState.awaitState { it.state is AddToCollectionState.Loaded }
        val collection = (loaded.state as AddToCollectionState.Loaded).collections.single()

        viewModel.toggle(collection)
        val toggleFailed = viewModel.uiState.awaitState { it.collectionErrors.containsKey("c1") }
        assertEquals(
            context.getString(R.string.addToCollection_toggleFailed),
            toggleFailed.collectionErrors["c1"]
        )
        assertTrue(toggleFailed.busyCollectionIds.isEmpty())

        viewModel.onNewNameChange("New")
        viewModel.createAndAdd()
        viewModel.uiState.awaitState {
            it.mutationError == null &&
                it.state is AddToCollectionState.Loading
        }
        assertEquals(1, session.unauthorizedCalls)

        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        val fencedGateway = FakeDiscoveryBreadthGateway()
        fencedGateway.collectionsHandler = { _, _ ->
            listOf(sampleCollection(id = "c1", containsTarget = false))
        }
        fencedGateway.addCollectionItemHandler = { _, _ ->
            started.complete(Unit)
            gate.await()
        }
        val fenceSession = FakeSessionGateway()
        val fencedViewModel = createViewModel(fencedGateway, fenceSession)
        fencedViewModel.load(CollectionTargetKind.Item, "item-1", "Arrival")
        val initial = fencedViewModel.uiState.awaitState {
            it.state is AddToCollectionState.Loaded
        }
        val target = (initial.state as AddToCollectionState.Loaded).collections.single()
        fencedViewModel.toggle(target)
        started.await()
        assertTrue(fencedViewModel.uiState.value.busyCollectionIds.contains("c1"))
        fenceSession.sessionState.value = testSession(userId = "user-2", username = "other")
        fencedViewModel.uiState.awaitState {
            it.target == null &&
                it.state is AddToCollectionState.Loading
        }
        gate.complete(Unit)
        fencedViewModel.uiState.awaitState { it.busyCollectionIds.isEmpty() }
        assertNull(fencedViewModel.uiState.value.target)
        assertFalse(fencedViewModel.uiState.value.collectionErrors.isNotEmpty())
        assertNotNull(fencedGateway.collectionsCalls.first())
    }

    private fun createViewModel(
        gateway: FakeDiscoveryBreadthGateway,
        session: FakeSessionGateway = FakeSessionGateway()
    ): AddToCollectionViewModel = AddToCollectionViewModel(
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
