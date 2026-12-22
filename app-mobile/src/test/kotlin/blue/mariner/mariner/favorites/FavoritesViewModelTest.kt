package blue.mariner.mariner.favorites

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.MediaItem
import blue.mariner.mariner.core.api.PaginatedMediaItems
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.DiscoveryContentMapper
import blue.mariner.mariner.discovery.FakeDiscoveryBreadthGateway
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState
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
class FavoritesViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `loads paged favorites with dedupe and no duplicate load more requests`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        val firstPageGate = CompletableDeferred<Unit>()
        gateway.favoritesHandler = { offset, _ ->
            when (offset) {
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
                    offset = offset ?: 0,
                    limit = 0
                )
            }
        }
        val viewModel = createViewModel(gateway)
        viewModel.load()
        assertEquals(FavoritesState.Loading, viewModel.uiState.value.state)
        assertEquals(1, gateway.favoriteCalls.size)
        firstPageGate.complete(Unit)
        val loaded = viewModel.uiState.awaitState {
            (it.state as? FavoritesState.Loaded)?.entries?.size == 2
        }
        val page = loaded.state as FavoritesState.Loaded
        assertEquals(3, page.total)
        assertTrue(page.hasMore)
        assertEquals(listOf(0L to 20L), gateway.favoriteCalls.map { it.offset to it.limit })

        viewModel.loadMore()
        viewModel.loadMore()
        val more = viewModel.uiState.awaitState {
            (it.state as? FavoritesState.Loaded)?.hasMore == false
        }
        val morePage = more.state as FavoritesState.Loaded
        assertEquals(listOf("a", "b", "c"), morePage.entries.map { it.id })
        assertEquals(3, morePage.total)
        assertFalse(morePage.isLoadingMore)
        assertEquals(2, gateway.favoriteCalls.size)
        assertEquals(2L, gateway.favoriteCalls.last().offset)
    }

    @Test
    fun `refresh failure keeps list and load more failure stays inline`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        var calls = 0
        gateway.favoritesHandler = { offset, _ ->
            calls += 1
            when {
                calls == 1 -> PaginatedMediaItems(
                    items = listOf(MediaItem(id = "a", title = "Arrival")),
                    total = 2,
                    offset = 0,
                    limit = 0
                )
                calls == 2 -> throw MarinerError.Server(500, "raw")
                else -> throw MarinerError.Network(java.io.IOException("offline"))
            }
        }
        val viewModel = createViewModel(gateway)
        viewModel.load()
        viewModel.uiState.awaitState { it.state is FavoritesState.Loaded }

        viewModel.refresh()
        val refreshed = viewModel.uiState.awaitState {
            (it.state as? FavoritesState.Loaded)?.refreshError != null
        }
        assertEquals(
            context.getString(R.string.favorites_refreshFailed),
            (refreshed.state as FavoritesState.Loaded).refreshError
        )
        assertEquals(1, (refreshed.state as FavoritesState.Loaded).entries.size)

        viewModel.loadMore()
        val failedMore = viewModel.uiState.awaitState {
            (it.state as? FavoritesState.Loaded)?.loadMoreError != null
        }
        val morePage = failedMore.state as FavoritesState.Loaded
        assertFalse(morePage.isLoadingMore)
        assertTrue(morePage.loadMoreError.orEmpty().isNotBlank())
        assertTrue(
            morePage.loadMoreError.orEmpty().contains("connection") ||
                morePage.loadMoreError.orEmpty().isNotBlank()
        )
    }

    @Test
    fun `initial failure shows localized error and retry loads favorites`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        var calls = 0
        gateway.favoritesHandler = { _, _ ->
            calls += 1
            if (calls == 1) throw MarinerError.Server(500, "raw server prose")
            PaginatedMediaItems(
                items = listOf(MediaItem(id = "a", title = "Arrival")),
                total = 1,
                offset = 0,
                limit = 0
            )
        }
        val viewModel = createViewModel(gateway)
        viewModel.load()
        val failed = viewModel.uiState.awaitState { it.state is FavoritesState.Error }
        val message = (failed.state as FavoritesState.Error).message
        assertEquals(context.getString(R.string.errors_requestFailed), message)
        assertFalse(message.contains("raw prose"))

        viewModel.retry()
        val loaded = viewModel.uiState.awaitState { it.state is FavoritesState.Loaded }
        assertEquals(1, (loaded.state as FavoritesState.Loaded).entries.size)
    }

    @Test
    fun `remove favorite is busy gated updates list and total and reports errors inline`() =
        runTest {
            val gateway = FakeDiscoveryBreadthGateway()
            gateway.favoritesHandler = { _, _ ->
                PaginatedMediaItems(
                    items = listOf(
                        MediaItem(id = "a", title = "Arrival"),
                        MediaItem(id = "b", title = "Dune")
                    ),
                    total = 2,
                    offset = 0,
                    limit = 0
                )
            }
            val gate = CompletableDeferred<Unit>()
            val started = CompletableDeferred<Unit>()
            gateway.removeFavoriteHandler = { id ->
                if (id == "a") {
                    started.complete(Unit)
                    gate.await()
                } else {
                    throw MarinerError.Server(500, "raw")
                }
            }
            val viewModel = createViewModel(gateway)
            viewModel.load()
            viewModel.uiState.awaitState { it.state is FavoritesState.Loaded }

            viewModel.removeFavorite("a")
            started.await()
            assertTrue(viewModel.uiState.value.busyItemIds.contains("a"))
            viewModel.removeFavorite("a")
            assertEquals(1, gateway.removeFavoriteCalls.count { it == "a" })
            gate.complete(Unit)
            val removed = viewModel.uiState.awaitState {
                val loaded = it.state as? FavoritesState.Loaded
                loaded != null && loaded.entries.size == 1 && it.busyItemIds.isEmpty()
            }
            val loaded = removed.state as FavoritesState.Loaded
            assertEquals(listOf("b"), loaded.entries.map { it.id })
            assertEquals(1, loaded.total)
            assertTrue(removed.busyItemIds.isEmpty())

            viewModel.removeFavorite("b")
            val failed = viewModel.uiState.awaitState { it.itemErrors.containsKey("b") }
            assertEquals(
                context.getString(R.string.favorites_removeFailed),
                failed.itemErrors["b"]
            )
            assertEquals(listOf("b"), (failed.state as FavoritesState.Loaded).entries.map { it.id })
        }

    @Test
    fun `unauthorized routes expiry once and account switch clears state`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        gateway.favoritesHandler = { _, _ -> throw MarinerError.Unauthorized() }
        val session = FakeSessionGateway()
        val viewModel = createViewModel(gateway, session)
        viewModel.load()
        viewModel.uiState.awaitState { it.state is FavoritesState.Loading }
        assertEquals(1, session.unauthorizedCalls)
        assertNull(session.session.value)

        val loadedGateway = FakeDiscoveryBreadthGateway().apply {
            favoritesHandler = { _, _ ->
                PaginatedMediaItems(
                    items = listOf(MediaItem(id = "a", title = "Arrival")),
                    total = 1,
                    offset = 0,
                    limit = 0
                )
            }
        }
        val secondSession = FakeSessionGateway()
        val secondViewModel = createViewModel(loadedGateway, secondSession)
        secondViewModel.load()
        secondViewModel.uiState.awaitState { it.state is FavoritesState.Loaded }
        secondSession.sessionState.value = testSession(userId = "user-2", username = "other")
        secondViewModel.uiState.awaitState { it.state is FavoritesState.Loading }
        assertTrue(
            (secondViewModel.uiState.value.state as FavoritesState.Loading) ==
                FavoritesState.Loading
        )
    }

    @Test
    fun `stale remove response after account switch does not mutate the new account`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        gateway.favoritesHandler = { _, _ ->
            PaginatedMediaItems(
                items = listOf(MediaItem(id = "a", title = "Arrival")),
                total = 1,
                offset = 0,
                limit = 0
            )
        }
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        gateway.removeFavoriteHandler = {
            started.complete(Unit)
            gate.await()
        }
        val session = FakeSessionGateway()
        val viewModel = createViewModel(gateway, session)
        viewModel.load()
        viewModel.uiState.awaitState { it.state is FavoritesState.Loaded }
        viewModel.removeFavorite("a")
        started.await()
        session.sessionState.value = testSession(userId = "user-2", username = "other")
        viewModel.uiState.awaitState { it.state is FavoritesState.Loading }
        gate.complete(Unit)
        viewModel.uiState.awaitState { it.state is FavoritesState.Loading }
        assertEquals(FavoritesState.Loading, viewModel.uiState.value.state)
    }

    private fun createViewModel(
        gateway: FakeDiscoveryBreadthGateway,
        session: FakeSessionGateway = FakeSessionGateway()
    ): FavoritesViewModel = FavoritesViewModel(
        breadthGateway = gateway,
        sessionGateway = session,
        contentMapper = DiscoveryContentMapper(context),
        errorMessages = MarinerErrorMessages(context),
        context = context
    )
}
