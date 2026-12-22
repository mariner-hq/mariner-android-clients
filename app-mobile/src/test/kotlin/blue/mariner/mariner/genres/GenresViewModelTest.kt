package blue.mariner.mariner.genres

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
import blue.mariner.mariner.discovery.sampleGenre
import blue.mariner.mariner.discovery.sampleMediaEntry
import blue.mariner.mariner.discovery.sampleShowEntry
import blue.mariner.mariner.discovery.testSession
import blue.mariner.mariner.error.MarinerErrorMessages
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GenresViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `loads localized genres with refresh failure retry and unauthorized`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        var calls = 0
        gateway.genresHandler = {
            calls += 1
            when (calls) {
                1 -> throw MarinerError.Server(500, "raw")
                2 -> listOf(sampleGenre(key = "science_fiction", name = "Sci-Fi", itemCount = 2))
                else -> throw MarinerError.Unauthorized()
            }
        }
        val session = FakeSessionGateway()
        val viewModel = createViewModel(gateway, session)
        viewModel.load()
        val failed = viewModel.uiState.awaitState { it.state is GenresState.Error }
        assertEquals(
            context.getString(R.string.errors_requestFailed),
            (failed.state as GenresState.Error).message
        )
        viewModel.retry()
        val loaded = viewModel.uiState.awaitState { it.state is GenresState.Loaded }
        val genre = (loaded.state as GenresState.Loaded).genres.single()
        assertEquals(context.getString(R.string.genres_scienceFiction), genre.label)
        assertEquals(context.getString(R.string.genres_itemCount, 2L), genre.itemCountLabel)

        viewModel.refresh()
        viewModel.uiState.awaitState { it.state is GenresState.Loading }
        assertEquals(1, session.unauthorizedCalls)
    }

    @Test
    fun `account switch clears genres`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        gateway.genresHandler = { listOf(sampleGenre()) }
        val session = FakeSessionGateway()
        val viewModel = createViewModel(gateway, session)
        viewModel.load()
        viewModel.uiState.awaitState { it.state is GenresState.Loaded }
        session.sessionState.value = testSession(userId = "user-2", username = "other")
        viewModel.uiState.awaitState { it.state is GenresState.Loading }
        assertEquals(GenresState.Loading, viewModel.uiState.value.state)
    }

    @Test
    fun `genre detail loads metadata paging and falls back to route title`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        gateway.genreHandler = { id -> sampleGenre(id = id, key = "drama", name = "Drama") }
        gateway.genreItemsHandler = { _, offset, _ ->
            when (offset) {
                0L -> PaginatedLibraryEntries(
                    items = listOf(sampleMediaEntry(id = "m1", title = "Arrival")),
                    total = 2,
                    offset = 0,
                    limit = 0
                )
                else -> PaginatedLibraryEntries(
                    items = listOf(
                        sampleMediaEntry(id = "m1", title = "Arrival"),
                        sampleShowEntry(id = "s1", title = "Show")
                    ),
                    total = 2,
                    offset = offset ?: 0,
                    limit = 0
                )
            }
        }
        val viewModel = createGenreDetailViewModel(gateway)
        viewModel.load("g1", "Route Name")
        val loaded = viewModel.uiState.awaitState {
            (it.state as? GenreDetailState.Loaded)?.entries?.size == 1
        }
        assertEquals(context.getString(R.string.genres_drama), loaded.title)
        assertEquals("g1", gateway.genreCalls.single())
        val page = loaded.state as GenreDetailState.Loaded
        assertTrue(page.hasMore)
        assertEquals(2, page.total)

        viewModel.loadMore()
        val more = viewModel.uiState.awaitState {
            (it.state as? GenreDetailState.Loaded)?.hasMore == false
        }
        val morePage = more.state as GenreDetailState.Loaded
        assertEquals(listOf("m1", "s1"), morePage.entries.map { it.id })
        assertEquals(2, morePage.entries.size)
    }

    @Test
    fun `genre detail error keeps route title and 401 account fence resets`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        gateway.genreHandler = { throw MarinerError.Server(404, "raw") }
        val session = FakeSessionGateway()
        val viewModel = createGenreDetailViewModel(gateway, session)
        viewModel.load("g1", "Fallback")
        val failed = viewModel.uiState.awaitState { it.state is GenreDetailState.Error }
        assertEquals("Fallback", failed.title)
        assertTrue(failed.state is GenreDetailState.Error)

        gateway.genreHandler = { id -> sampleGenre(id = id) }
        gateway.genreItemsHandler = { _, _, _ -> PaginatedLibraryEntries() }
        viewModel.retry()
        viewModel.uiState.awaitState { it.state is GenreDetailState.Loaded }
        session.sessionState.value = testSession(userId = "user-2", username = "other")
        viewModel.uiState.awaitState { it.state is GenreDetailState.Loading }
        assertEquals("", viewModel.uiState.value.genreId)

        val loadMoreGateway = FakeDiscoveryBreadthGateway()
        loadMoreGateway.genreHandler = { id -> sampleGenre(id = id) }
        var loads = 0
        loadMoreGateway.genreItemsHandler = { _, offset, _ ->
            loads += 1
            if (offset == 0L) {
                PaginatedLibraryEntries(
                    items = listOf(sampleMediaEntry(id = "m1")),
                    total = 2,
                    offset = 0,
                    limit = 0
                )
            } else {
                throw MarinerError.Network(java.io.IOException("offline"))
            }
        }
        val moreViewModel = createGenreDetailViewModel(loadMoreGateway)
        moreViewModel.load("g1", "Drama")
        moreViewModel.uiState.awaitState {
            (it.state as? GenreDetailState.Loaded)?.hasMore == true
        }
        moreViewModel.loadMore()
        val moreFailed = moreViewModel.uiState.awaitState {
            (it.state as? GenreDetailState.Loaded)?.loadMoreError != null
        }
        assertTrue(
            (moreFailed.state as GenreDetailState.Loaded).loadMoreError.orEmpty().isNotBlank()
        )
        assertEquals(2, loads)
    }

    @Test
    fun `genre detail refresh failure while load more is in flight clears loading flags`() =
        runTest {
            val gateway = FakeDiscoveryBreadthGateway()
            gateway.genreHandler = { id -> sampleGenre(id = id) }
            val loadMoreStarted = kotlinx.coroutines.CompletableDeferred<Unit>()
            val loadMoreGate = kotlinx.coroutines.CompletableDeferred<Unit>()
            var calls = 0
            gateway.genreItemsHandler = { _, offset, _ ->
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
            val viewModel = createGenreDetailViewModel(gateway)
            viewModel.load("g1", "Drama")
            viewModel.uiState.awaitState {
                (it.state as? GenreDetailState.Loaded)?.hasMore == true
            }
            viewModel.loadMore()
            loadMoreStarted.await()
            assertTrue(
                (viewModel.uiState.value.state as GenreDetailState.Loaded).isLoadingMore
            )

            viewModel.refresh()
            val failed = viewModel.uiState.awaitState {
                (it.state as? GenreDetailState.Loaded)?.refreshError != null
            }
            val loaded = failed.state as GenreDetailState.Loaded
            assertEquals(false, loaded.isRefreshing)
            assertEquals(false, loaded.isLoadingMore)
            assertEquals(null, loaded.loadMoreError)
            assertEquals(listOf("m1"), loaded.entries.map { it.id })
            loadMoreGate.complete(Unit)
        }

    private fun createViewModel(
        gateway: FakeDiscoveryBreadthGateway,
        session: FakeSessionGateway = FakeSessionGateway()
    ): GenresViewModel = GenresViewModel(
        breadthGateway = gateway,
        sessionGateway = session,
        mapper = mapper(),
        errorMessages = MarinerErrorMessages(context),
        context = context
    )

    private fun createGenreDetailViewModel(
        gateway: FakeDiscoveryBreadthGateway,
        session: FakeSessionGateway = FakeSessionGateway()
    ): GenreDetailViewModel = GenreDetailViewModel(
        breadthGateway = gateway,
        sessionGateway = session,
        mapper = mapper(),
        errorMessages = MarinerErrorMessages(context),
        context = context
    )

    private fun mapper(): DiscoveryBreadthMapper = DiscoveryBreadthMapper(
        context,
        DiscoveryContentMapper(context),
        GenreLabels(context)
    )
}
