package blue.mariner.mariner.discovery

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PaginatedLibraryEntries
import java.io.IOException
import java.time.Duration
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowSystemClock

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
internal class BrowseRequestLifecycleTest : BrowseViewModelFixture() {
    @Test
    fun `repeated cursor falls back to offset and rejects unexpected server positions`() = runTest {
        discovery.browseHandler = { request ->
            when {
                request.offset == 0L -> firstPage.copy(total = 10, nextCursor = "again")
                request.cursor == "again" -> secondPage.copy(total = 10, nextCursor = "again")
                else -> secondPage.copy(offset = 7)
            }
        }
        loadMovies()
        advanceUntilIdle()
        viewModel.loadMore()
        advanceUntilIdle()
        viewModel.loadMore()
        advanceUntilIdle()
        assertEquals(3L, discovery.browseRequests.last().offset)
        val retained = viewModel.uiState.value.state as BrowseState.Loaded
        assertEquals(3L, retained.nextOffset)
        assertTrue(retained.loadMoreError != null)
    }

    @Test
    fun `stale Back rebuilds loaded pages atomically with new cursors and removes old rows`() =
        runTest {
            serveMoviesByOffset()
            loadMovies()
            advanceUntilIdle()
            viewModel.loadMore()
            advanceUntilIdle()
            loadMovies()
            advanceUntilIdle()
            assertEquals(2, discovery.browseRequests.size)
            ShadowSystemClock.advanceBy(Duration.ofSeconds(61))
            var fail = true
            discovery.browseHandler = { request ->
                when (request.cursor) {
                    null -> firstPage.copy(
                        items = listOf(sampleMediaEntry(id = "new")),
                        nextCursor = "fresh"
                    )
                    "fresh" -> if (fail) throw MarinerError.Server(500) else secondPage
                    else -> error("Unexpected cursor")
                }
            }
            loadMovies()
            advanceUntilIdle()
            val retained = viewModel.uiState.value.state as BrowseState.Loaded
            assertEquals(listOf("m1", "m2", "m3"), retained.entries.map { it.id })
            assertTrue(retained.refreshError != null)
            loadMovies()
            advanceUntilIdle()
            assertEquals(4, discovery.browseRequests.size)
            fail = false
            viewModel.refresh()
            advanceUntilIdle()
            val updated = viewModel.uiState.value.state as BrowseState.Loaded
            assertEquals(listOf("new", "m3"), updated.entries.map { it.id })
            assertFalse(updated.hasMore)
            assertEquals(6, discovery.browseRequests.size)
        }

    @Test
    fun `large library first load stays bounded to one page until more is requested`() = runTest {
        discovery.browseHandler = {
            moviePage(0, "Movie").copy(total = 1_000, nextCursor = "cursor-1")
        }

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
        discovery.browseHandler = {
            PaginatedLibraryEntries(items = listOf(sampleMediaEntry()), total = 1)
        }

        loadMovies()
        loadMovies()
        viewModel.uiState.awaitState { it.state is BrowseState.Loaded }
        advanceUntilIdle()
        loadMovies()
        advanceUntilIdle()

        assertEquals(1, discovery.browseRequests.size)
        assertEquals(0L, discovery.browseRequests.single().offset)
    }

    @Test
    fun `overlapping load more taps issue one page request`() = runTest {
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
        loadMovies()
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
        loadMovies()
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
        loadMovies()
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
