package blue.mariner.mariner.smartplaylists

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.MediaLibrary
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.DiscoveryContentMapper
import blue.mariner.mariner.discovery.FakeDiscoveryBreadthGateway
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.GenreLabels
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.sampleGenre
import blue.mariner.mariner.discovery.samplePerson
import blue.mariner.mariner.discovery.sampleSmartPlaylist
import blue.mariner.mariner.discovery.testSession
import blue.mariner.mariner.error.MarinerErrorMessages
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SmartPlaylistsViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `loads refresh failure retry and unauthorized for list`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        var calls = 0
        gateway.smartPlaylistsHandler = {
            calls += 1
            when (calls) {
                1 -> throw MarinerError.Server(500, "raw")
                2 -> listOf(sampleSmartPlaylist(id = "p1", name = "Dramas"))
                else -> throw MarinerError.Unauthorized()
            }
        }
        val session = FakeSessionGateway()
        val signal = SmartPlaylistChangeSignal()
        val viewModel = createListViewModel(gateway, session, signal)
        viewModel.load()
        val failed = viewModel.uiState.awaitState { it.state is SmartPlaylistsState.Error }
        assertEquals(
            context.getString(R.string.errors_requestFailed),
            (failed.state as SmartPlaylistsState.Error).message
        )
        viewModel.retry()
        val loaded = viewModel.uiState.awaitState { it.state is SmartPlaylistsState.Loaded }
        val ui = (loaded.state as SmartPlaylistsState.Loaded).playlists.single()
        assertEquals("Dramas", ui.name)
        assertTrue(ui.autoUpdating)
        assertTrue(ui.summary.isNotBlank())

        viewModel.refresh()
        viewModel.uiState.awaitState { it.state is SmartPlaylistsState.Loading }
        assertEquals(1, session.unauthorizedCalls)
    }

    @Test
    fun `list summaries resolve genre library and person names with neutral placeholders`() =
        runTest {
            val rules = Json.parseToJsonElement(
                """{"kind":"group","conjunction":"and","children":[
                    {"kind":"clause","field":"genre","operator":"in","value":{"type":"text_list","value":["g1","missing-genre"]}},
                    {"kind":"clause","field":"library","operator":"in","value":{"type":"text_list","value":["lib1"]}},
                    {"kind":"clause","field":"person","operator":"in","value":{"type":"text_list","value":["person-1","missing-person"]}}
                ]}"""
            )
            val gateway = FakeDiscoveryBreadthGateway()
            gateway.smartPlaylistsHandler = {
                listOf(sampleSmartPlaylist(id = "p1", name = "Picked", rules = rules))
            }
            gateway.genresHandler = {
                listOf(sampleGenre(id = "g1", key = "drama", name = "Drama"))
            }
            gateway.librariesHandler = {
                listOf(MediaLibrary(id = "lib1", name = "Cinema", type = "movie", itemCount = 4))
            }
            gateway.personHandler = { id ->
                if (id == "person-1") {
                    samplePerson(id = id, name = "Jane Doe")
                } else {
                    throw MarinerError.Server(404, "missing")
                }
            }
            val viewModel = createListViewModel(gateway)
            viewModel.load()
            val loaded = viewModel.uiState.awaitState {
                val state = it.state as? SmartPlaylistsState.Loaded
                state != null && state.playlists.single().summary.contains("Jane Doe")
            }
            val summary = (loaded.state as SmartPlaylistsState.Loaded).playlists.single().summary
            assertTrue(summary.contains(context.getString(R.string.genres_drama)))
            assertTrue(summary.contains("Cinema"))
            assertTrue(summary.contains("Jane Doe"))
            assertTrue(
                summary.contains(context.getString(R.string.smartPlaylists_ruleUnknownValue))
            )
            listOf("g1", "lib1", "person-1", "missing-genre", "missing-person").forEach { raw ->
                assertFalse("summary leaked $raw: $summary", summary.contains(raw))
            }
            assertTrue(gateway.genresCalls.isNotEmpty())
            assertTrue(gateway.librariesCalls.isNotEmpty())
            assertEquals(listOf("person-1", "missing-person"), gateway.personCalls.toList())
        }

    @Test
    fun `rename preserves rules and sorts while updating row with busy fencing`() = runTest {
        val rules = Json.parseToJsonElement(
            """{"kind":"clause","field":"title","operator":"contains","value":{"type":"text","value":"x"}}"""
        )
        val gateway = FakeDiscoveryBreadthGateway()
        gateway.smartPlaylistsHandler = {
            listOf(
                sampleSmartPlaylist(
                    id = "p1",
                    name = "Old",
                    rules = rules,
                    sorts = "rating_desc,mystery_desc"
                )
            )
        }
        gateway.smartPlaylistHandler = { id ->
            sampleSmartPlaylist(
                id = id,
                name = "Old",
                rules = rules,
                sorts = "rating_desc,mystery_desc"
            )
        }
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        gateway.updateSmartPlaylistHandler = { id, request ->
            started.complete(Unit)
            gate.await()
            sampleSmartPlaylist(id = id, name = request.name, request = request)
        }
        val viewModel = createListViewModel(gateway)
        viewModel.load()
        viewModel.uiState.awaitState { it.state is SmartPlaylistsState.Loaded }

        viewModel.rename("p1", "  ")
        assertTrue(gateway.saveSmartPlaylistCalls.isEmpty())
        viewModel.rename("p1", "  Renamed  ")
        started.await()
        assertTrue(viewModel.uiState.value.isMutating)
        viewModel.rename("p1", "Another")
        assertEquals(1, gateway.saveSmartPlaylistCalls.size)
        gate.complete(Unit)
        val renamed = viewModel.uiState.awaitState {
            val loaded = it.state as? SmartPlaylistsState.Loaded
            loaded != null && loaded.playlists.single().name == "Renamed" && !it.isMutating
        }
        val call = gateway.saveSmartPlaylistCalls.single()
        assertEquals("p1", call.id)
        assertEquals("Renamed", call.request.name)
        assertEquals(rules, call.request.rules)
        assertEquals(listOf("rating_desc", "mystery_desc"), call.request.sorts)
        assertEquals(
            "Renamed",
            (renamed.state as SmartPlaylistsState.Loaded).playlists.single().name
        )
    }

    @Test
    fun `delete removes row and failures or signal refresh behave as localized states`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        var listCalls = 0
        gateway.smartPlaylistsHandler = {
            listCalls += 1
            if (listCalls == 1) {
                listOf(
                    sampleSmartPlaylist(id = "p1", name = "One"),
                    sampleSmartPlaylist(id = "p2", name = "Two")
                )
            } else {
                listOf(sampleSmartPlaylist(id = "p2", name = "Two"))
            }
        }
        val signal = SmartPlaylistChangeSignal()
        val viewModel = createListViewModel(gateway, FakeSessionGateway(), signal)
        viewModel.load()
        viewModel.uiState.awaitState {
            (it.state as? SmartPlaylistsState.Loaded)?.playlists?.size == 2
        }
        signal.notifyChanged()
        val refreshed = viewModel.uiState.awaitState { listCalls == 2 }
        assertEquals(1, (refreshed.state as SmartPlaylistsState.Loaded).playlists.size)

        viewModel.delete("p2")
        val deleted = viewModel.uiState.awaitState {
            val loaded = it.state as? SmartPlaylistsState.Loaded
            loaded != null && loaded.playlists.isEmpty() && !it.isMutating
        }
        assertEquals(listOf("p2"), gateway.deleteSmartPlaylistCalls)
        assertFalse(deleted.isMutating)

        gateway.smartPlaylistHandler = { throw MarinerError.Server(500, "raw") }
        viewModel.rename("p1", "Name")
        val failed = viewModel.uiState.awaitState { it.mutationError != null }
        assertEquals(
            context.getString(R.string.smartPlaylists_renameFailed),
            failed.mutationError
        )
        gateway.smartPlaylistsHandler = { listOf(sampleSmartPlaylist(id = "p3", name = "Three")) }
        viewModel.refresh()
        viewModel.uiState.awaitState {
            (it.state as? SmartPlaylistsState.Loaded)?.playlists?.singleOrNull()?.id == "p3"
        }
        gateway.deleteSmartPlaylistHandler = { throw MarinerError.Server(500, "raw") }
        viewModel.delete("p3")
        assertEquals(
            context.getString(R.string.smartPlaylists_deleteFailed),
            viewModel.uiState.awaitState { it.mutationError != null }.mutationError
        )
    }

    @Test
    fun `account switch clears list and fences stale responses`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        gateway.smartPlaylistsHandler = {
            started.complete(Unit)
            gate.await()
            listOf(sampleSmartPlaylist(id = "p1", name = "One"))
        }
        val session = FakeSessionGateway()
        val viewModel = createListViewModel(gateway, session, SmartPlaylistChangeSignal())
        viewModel.load()
        started.await()
        session.sessionState.value = testSession(userId = "user-2", username = "other")
        viewModel.uiState.awaitState { it.state is SmartPlaylistsState.Loading }
        gate.complete(Unit)
        viewModel.uiState.awaitState { it.state is SmartPlaylistsState.Loading }
        assertEquals(SmartPlaylistsState.Loading, viewModel.uiState.value.state)
    }

    private fun createListViewModel(
        gateway: FakeDiscoveryBreadthGateway,
        session: FakeSessionGateway = FakeSessionGateway(),
        signal: SmartPlaylistChangeSignal = SmartPlaylistChangeSignal()
    ): SmartPlaylistsViewModel = SmartPlaylistsViewModel(
        breadthGateway = gateway,
        sessionGateway = session,
        mapper = mapper(),
        errorMessages = MarinerErrorMessages(context),
        changeSignal = signal,
        context = context
    )

    private fun mapper(): SmartPlaylistUiMapper = SmartPlaylistUiMapper(
        context,
        DiscoveryContentMapper(context),
        GenreLabels(context)
    )
}
