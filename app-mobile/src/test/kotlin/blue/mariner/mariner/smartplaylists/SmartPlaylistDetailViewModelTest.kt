package blue.mariner.mariner.smartplaylists

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.MediaLibrary
import blue.mariner.mariner.core.api.PaginatedLibraryEntries
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.DiscoveryContentMapper
import blue.mariner.mariner.discovery.FakeDiscoveryBreadthGateway
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.GenreLabels
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.sampleGenre
import blue.mariner.mariner.discovery.sampleMediaEntry
import blue.mariner.mariner.discovery.sampleSmartPlaylist
import blue.mariner.mariner.discovery.testSession
import blue.mariner.mariner.error.MarinerErrorMessages
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SmartPlaylistDetailViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `loads header items and lookups that resolve summary names`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        val rules = Json.parseToJsonElement(
            """{"kind":"clause","field":"genre","operator":"in","value":{"type":"text_list","value":["g1"]}}"""
        )
        gateway.smartPlaylistHandler = { id ->
            sampleSmartPlaylist(id = id, name = "Dramas", rules = rules)
        }
        gateway.smartPlaylistItemsHandler = { _, offset, _ ->
            if (offset == 0L) {
                PaginatedLibraryEntries(
                    items = listOf(sampleMediaEntry(id = "m1", title = "Arrival")),
                    total = 2,
                    offset = 0,
                    limit = 0
                )
            } else {
                PaginatedLibraryEntries(
                    items = listOf(
                        sampleMediaEntry(id = "m1", title = "Arrival"),
                        sampleMediaEntry(id = "m2", title = "Dune")
                    ),
                    total = 2,
                    offset = offset ?: 0,
                    limit = 0
                )
            }
        }
        gateway.genresHandler = { listOf(sampleGenre(id = "g1", key = "drama", name = "Drama")) }
        gateway.librariesHandler = {
            listOf(MediaLibrary(id = "lib1", name = "Cinema", type = "movie", itemCount = 5))
        }
        val viewModel = createViewModel(gateway)
        viewModel.load("p1", "Route")
        val loaded = viewModel.uiState.awaitState {
            val state = it.state as? SmartPlaylistDetailState.Loaded
            state != null && state.entries.size == 1 && state.header.summary.contains("Drama")
        }
        val state = loaded.state as SmartPlaylistDetailState.Loaded
        assertEquals("Dramas", state.header.name)
        assertEquals(
            context.getString(R.string.smartPlaylists_autoUpdatingNote),
            state.header.autoUpdatingNote
        )
        assertTrue(state.header.summary.contains("Drama"))
        assertTrue(state.hasMore)
        assertEquals(2, state.total)
        assertTrue(gateway.smartPlaylistCalls.contains("p1"))
        assertTrue(gateway.genresCalls.isNotEmpty())
        assertTrue(gateway.librariesCalls.isNotEmpty())

        viewModel.loadMore()
        val more = viewModel.uiState.awaitState {
            (it.state as? SmartPlaylistDetailState.Loaded)?.hasMore == false
        }
        val moreState = more.state as SmartPlaylistDetailState.Loaded
        assertEquals(listOf("m1", "m2"), moreState.entries.map { it.id })
        assertEquals(2, gateway.smartPlaylistItemsCalls.size)
        assertEquals(1L, gateway.smartPlaylistItemsCalls.last().offset)
    }

    @Test
    fun `person lookup failure keeps playlist usable with id fallback`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        val rules = Json.parseToJsonElement(
            """{"kind":"clause","field":"person","operator":"in","value":{"type":"text_list","value":["person-1"]}}"""
        )
        gateway.smartPlaylistHandler = { id ->
            sampleSmartPlaylist(id = id, name = "Starring", rules = rules)
        }
        gateway.personHandler = { throw MarinerError.Server(404, "missing") }
        val viewModel = createViewModel(gateway)
        viewModel.load("p1", "Starring")
        val loaded = viewModel.uiState.awaitState {
            val state = it.state as? SmartPlaylistDetailState.Loaded
            state != null &&
                state.header.summary.contains(
                    context.getString(R.string.smartPlaylists_ruleUnknownValue)
                ) &&
                gateway.personCalls.contains("person-1")
        }
        val summary = (loaded.state as SmartPlaylistDetailState.Loaded).header.summary
        assertEquals("Starring", loaded.title)
        assertFalse(summary.contains("person-1"))
        assertTrue(
            summary.contains(context.getString(R.string.smartPlaylists_ruleUnknownValue))
        )
    }

    @Test
    fun `errors refresh failure delete signal and unauthorized are handled`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        var calls = 0
        gateway.smartPlaylistHandler = { id ->
            calls += 1
            if (calls == 1) throw MarinerError.Server(500, "raw")
            sampleSmartPlaylist(id = id, name = "Dramas")
        }
        gateway.smartPlaylistItemsHandler = { _, _, _ -> PaginatedLibraryEntries() }
        val session = FakeSessionGateway()
        val signal = SmartPlaylistChangeSignal()
        val viewModel = createViewModel(gateway, session, signal)
        viewModel.load("p1", "Fallback")
        val failed = viewModel.uiState.awaitState {
            it.state is SmartPlaylistDetailState.Error
        }
        assertEquals(
            context.getString(R.string.errors_requestFailed),
            (failed.state as SmartPlaylistDetailState.Error).message
        )
        viewModel.retry()
        viewModel.uiState.awaitState { it.state is SmartPlaylistDetailState.Loaded }
        val before = calls
        viewModel.refresh()
        val refreshed = viewModel.uiState.awaitState {
            (it.state as? SmartPlaylistDetailState.Loaded)?.isRefreshing == false && calls > before
        }
        assertEquals("Dramas", (refreshed.state as SmartPlaylistDetailState.Loaded).header.name)
        viewModel.onForeground()
        viewModel.uiState.awaitState { calls > before + 1 }

        viewModel.delete()
        val deleted = viewModel.uiState.awaitState { it.deleted }
        assertFalse(deleted.isMutating)
        assertEquals(listOf("p1"), gateway.deleteSmartPlaylistCalls)
        assertTrue(signal.revision.value > 0L)

        // Refresh failure preserves the current entries.
        gateway.smartPlaylistHandler = { throw MarinerError.Server(500, "raw") }
        viewModel.load("p1", "Dramas")
        viewModel.refresh()
        val refreshFailed = viewModel.uiState.awaitState {
            (it.state as? SmartPlaylistDetailState.Loaded)?.refreshError != null
        }
        val refreshError =
            (refreshFailed.state as SmartPlaylistDetailState.Loaded).refreshError.orEmpty()
        assertTrue(refreshError.isNotBlank())

        // 401 routes expiry once and resets state.
        gateway.smartPlaylistHandler = { throw MarinerError.Unauthorized() }
        viewModel.retry()
        viewModel.uiState.awaitState { it.playlistId.isBlank() }
        assertEquals(1, session.unauthorizedCalls)
    }

    @Test
    fun `account switch clears detail and fences stale load`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        gateway.smartPlaylistHandler = { id -> sampleSmartPlaylist(id = id, name = "Dramas") }
        gateway.smartPlaylistItemsHandler = { _, _, _ -> PaginatedLibraryEntries() }
        val session = FakeSessionGateway()
        val viewModel = createViewModel(gateway, session)
        viewModel.load("p1", "Dramas")
        viewModel.uiState.awaitState { it.state is SmartPlaylistDetailState.Loaded }
        session.sessionState.value = testSession(userId = "user-2", username = "other")
        viewModel.uiState.awaitState { it.playlistId.isBlank() }
        assertEquals(SmartPlaylistDetailState.Loading, viewModel.uiState.value.state)
    }

    @Test
    fun `route entry loads once then refreshes a retained loaded playlist`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        gateway.smartPlaylistHandler = { id -> sampleSmartPlaylist(id = id, name = "Dramas") }
        gateway.smartPlaylistItemsHandler = { _, _, _ -> PaginatedLibraryEntries() }
        val viewModel = createViewModel(gateway)
        viewModel.onRouteEntered("p1", "Route")
        viewModel.uiState.awaitState { it.state is SmartPlaylistDetailState.Loaded }
        assertEquals(listOf("p1"), gateway.smartPlaylistCalls)
        assertEquals(1, gateway.smartPlaylistItemsCalls.size)

        viewModel.onRouteEntered("p1", "Route")
        viewModel.uiState.awaitState {
            (it.state as? SmartPlaylistDetailState.Loaded)?.isRefreshing == false &&
                gateway.smartPlaylistCalls.size == 2
        }
        assertEquals(2, gateway.smartPlaylistCalls.size)
        assertEquals(2, gateway.smartPlaylistItemsCalls.size)
    }

    @Test
    fun `failing refresh clears an in-flight load more flag`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        gateway.smartPlaylistHandler = { id -> sampleSmartPlaylist(id = id, name = "Dramas") }
        val loadMoreStarted = CompletableDeferred<Unit>()
        val loadMoreGate = CompletableDeferred<Unit>()
        var itemCalls = 0
        gateway.smartPlaylistItemsHandler = { _, offset, _ ->
            itemCalls += 1
            when {
                itemCalls == 1 -> PaginatedLibraryEntries(
                    items = listOf(sampleMediaEntry(id = "m1")),
                    total = 3,
                    offset = 0,
                    limit = 0
                )
                itemCalls == 2 -> {
                    loadMoreStarted.complete(Unit)
                    loadMoreGate.await()
                    PaginatedLibraryEntries()
                }
                else -> throw MarinerError.Server(500, "raw")
            }
        }
        val viewModel = createViewModel(gateway)
        viewModel.load("p1", "Dramas")
        viewModel.uiState.awaitState {
            (it.state as? SmartPlaylistDetailState.Loaded)?.hasMore == true
        }
        viewModel.loadMore()
        loadMoreStarted.await()
        assertTrue(
            (viewModel.uiState.value.state as SmartPlaylistDetailState.Loaded).isLoadingMore
        )
        viewModel.refresh()
        val failed = viewModel.uiState.awaitState {
            (it.state as? SmartPlaylistDetailState.Loaded)?.refreshError != null
        }
        val loaded = failed.state as SmartPlaylistDetailState.Loaded
        assertFalse(loaded.isRefreshing)
        assertFalse(loaded.isLoadingMore)
        assertTrue(loaded.loadMoreError == null)
        assertEquals(listOf("m1"), loaded.entries.map { it.id })
        loadMoreGate.complete(Unit)
    }

    @Test
    fun `stale lookup 401 after account switch does not expire the new account`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        gateway.smartPlaylistHandler = { id -> sampleSmartPlaylist(id = id, name = "Dramas") }
        gateway.smartPlaylistItemsHandler = { _, _, _ -> PaginatedLibraryEntries() }
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        val finished = CompletableDeferred<Unit>()
        gateway.genresHandler = {
            started.complete(Unit)
            try {
                withContext(NonCancellable) { gate.await() }
                throw MarinerError.Unauthorized()
            } finally {
                finished.complete(Unit)
            }
        }
        val session = FakeSessionGateway()
        val viewModel = createViewModel(gateway, session)
        viewModel.load("p1", "Dramas")
        viewModel.uiState.awaitState { it.state is SmartPlaylistDetailState.Loaded }
        started.await()
        session.sessionState.value = testSession(userId = "user-2", username = "other")
        viewModel.uiState.awaitState { it.playlistId.isBlank() }
        gate.complete(Unit)
        finished.await()
        Thread.sleep(10)
        assertEquals(0, session.unauthorizedCalls)
        assertTrue(session.sessionState.value != null)
    }

    private fun createViewModel(
        gateway: FakeDiscoveryBreadthGateway,
        session: FakeSessionGateway = FakeSessionGateway(),
        signal: SmartPlaylistChangeSignal = SmartPlaylistChangeSignal()
    ): SmartPlaylistDetailViewModel = SmartPlaylistDetailViewModel(
        breadthGateway = gateway,
        sessionGateway = session,
        mapper = SmartPlaylistUiMapper(
            context,
            DiscoveryContentMapper(context),
            GenreLabels(context)
        ),
        errorMessages = MarinerErrorMessages(context),
        changeSignal = signal,
        context = context
    )
}
