package blue.mariner.mariner.discovery

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PaginatedLibraryEntries
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.smartplaylists.SmartPlaylistUiMapper
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class BrowseRequestLifecycleTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun createViewModel(discovery: FakeDiscoveryGateway): BrowseViewModel = BrowseViewModel(
        discoveryGateway = discovery,
        sessionGateway = FakeSessionGateway(),
        contentMapper = DiscoveryContentMapper(context),
        errorMessages = MarinerErrorMessages(context),
        context = context,
        breadthGateway = FakeDiscoveryBreadthGateway(),
        mapper = SmartPlaylistUiMapper(
            context,
            DiscoveryContentMapper(context),
            GenreLabels(context)
        )
    )

    @Test
    fun `large library first load stays bounded to one page until more is requested`() = runTest {
        val discovery = FakeDiscoveryGateway()
        val pageItems = (1..24).map { index ->
            sampleMediaEntry(id = "movie-$index", title = "Movie $index")
        }
        discovery.browseHandler = {
            PaginatedLibraryEntries(
                items = pageItems,
                total = 1_000,
                offset = 0,
                limit = 24,
                nextCursor = "cursor-1"
            )
        }
        val viewModel = createViewModel(discovery)

        viewModel.load("lib-1", "Big Library", "movie")
        val loaded = viewModel.uiState.awaitState { it.state is BrowseState.Loaded }
            .state as BrowseState.Loaded
        advanceUntilIdle()

        assertEquals(24, loaded.entries.size)
        assertTrue(loaded.hasMore)
        assertEquals(listOf(0L), discovery.browseRequests.map { it.offset })
        assertTrue(discovery.browseRequests.all { it.limit == 24L })
    }

    @Test
    fun `repeated load for the same library issues one page request`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.browseHandler = {
            PaginatedLibraryEntries(items = listOf(sampleMediaEntry()), total = 1)
        }
        val viewModel = createViewModel(discovery)

        viewModel.load("lib-1", "Movies", "movie")
        viewModel.load("lib-1", "Movies", "movie")
        viewModel.uiState.awaitState { it.state is BrowseState.Loaded }
        advanceUntilIdle()
        viewModel.load("lib-1", "Movies", "movie")
        advanceUntilIdle()

        assertEquals(1, discovery.browseRequests.size)
        assertEquals(0L, discovery.browseRequests.single().offset)
    }

    @Test
    fun `overlapping load more taps issue one page request`() = runTest {
        val discovery = FakeDiscoveryGateway()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        discovery.browseHandler = { request ->
            if (request.offset == 0L) {
                PaginatedLibraryEntries(
                    items = listOf(sampleMediaEntry(id = "m1", title = "One")),
                    total = 2,
                    offset = 0,
                    limit = 24
                )
            } else {
                started.complete(Unit)
                release.await()
                PaginatedLibraryEntries(
                    items = listOf(sampleMediaEntry(id = "m2", title = "Two")),
                    total = 2,
                    offset = 1,
                    limit = 24
                )
            }
        }
        val viewModel = createViewModel(discovery)
        viewModel.load("lib-1", "Movies", "movie")
        viewModel.uiState.awaitState { it.state is BrowseState.Loaded }

        viewModel.loadMore()
        viewModel.loadMore()
        started.await()
        viewModel.loadMore()
        assertEquals(2, discovery.browseRequests.size)
        release.complete(Unit)
        val loaded = viewModel.uiState.awaitState {
            val state = it.state as? BrowseState.Loaded
            state != null && state.entries.size == 2 && !state.isLoadingMore
        }.state as BrowseState.Loaded
        advanceUntilIdle()
        assertEquals(listOf("One", "Two"), loaded.entries.map { it.title })
        assertFalse(loaded.hasMore)
        assertEquals(listOf(0L, 1L), discovery.browseRequests.map { it.offset })
    }

    @Test
    fun `refresh while refreshing does not repeat the first page request`() = runTest {
        val discovery = FakeDiscoveryGateway()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var calls = 0
        discovery.browseHandler = {
            calls += 1
            if (calls == 1) {
                PaginatedLibraryEntries(
                    items = listOf(sampleMediaEntry(id = "m1", title = "One")),
                    total = 1
                )
            } else {
                started.complete(Unit)
                release.await()
                PaginatedLibraryEntries(
                    items = listOf(sampleMediaEntry(id = "m1", title = "One refreshed")),
                    total = 1
                )
            }
        }
        val viewModel = createViewModel(discovery)
        viewModel.load("lib-1", "Movies", "movie")
        viewModel.uiState.awaitState { it.state is BrowseState.Loaded }

        viewModel.refresh()
        viewModel.refresh()
        started.await()
        viewModel.refresh()
        assertEquals(2, discovery.browseRequests.size)
        release.complete(Unit)
        val refreshed = viewModel.uiState.awaitState {
            val state = it.state as? BrowseState.Loaded
            state != null &&
                !state.isRefreshing &&
                state.entries.singleOrNull()?.title == "One refreshed"
        }.state as BrowseState.Loaded
        advanceUntilIdle()
        assertEquals(2, discovery.browseRequests.size)
        assertEquals("One refreshed", refreshed.entries.single().title)
    }

    @Test
    fun `retry while reloading does not duplicate the first page request`() = runTest {
        val discovery = FakeDiscoveryGateway()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var calls = 0
        discovery.browseHandler = {
            calls += 1
            if (calls == 1) {
                throw MarinerError.Network(IOException("offline"))
            }
            started.complete(Unit)
            release.await()
            PaginatedLibraryEntries(
                items = listOf(sampleMediaEntry(id = "m1", title = "Arrived")),
                total = 1
            )
        }
        val viewModel = createViewModel(discovery)
        viewModel.load("lib-1", "Movies", "movie")
        viewModel.uiState.awaitState { it.state is BrowseState.Error }

        viewModel.retry()
        viewModel.retry()
        started.await()
        viewModel.retry()
        assertEquals(2, discovery.browseRequests.size)
        release.complete(Unit)
        val loaded = viewModel.uiState.awaitState { it.state is BrowseState.Loaded }
            .state as BrowseState.Loaded
        advanceUntilIdle()
        assertEquals(2, discovery.browseRequests.size)
        assertEquals("Arrived", loaded.entries.single().title)
    }
}
