package blue.mariner.mariner.genres

import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PaginatedLibraryEntries
import blue.mariner.mariner.discovery.DirectoryResponseGate
import blue.mariner.mariner.discovery.DirectoryViewModelFixture
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.sampleGenre
import blue.mariner.mariner.discovery.sampleMediaEntry
import blue.mariner.mariner.discovery.sampleShowEntry
import blue.mariner.mariner.discovery.testSession
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class GenresViewModelTest : DirectoryViewModelFixture() {
    private val genres by model { GenresViewModel(gateway, session, mapper, errors, context) }
    private val detail by model { GenreDetailViewModel(gateway, session, mapper, errors, context) }

    @Test
    fun `same-user login rejects a late genre list expiry`() = runTest {
        val gate = DirectoryResponseGate()
        gateway.genresHandler = {
            gate.pause()
            throw MarinerError.Unauthorized()
        }
        genres.load()
        gate.awaitStart()
        session.relogin()
        gate.resume()
        assertEquals(0, session.unauthorizedCalls)
        assertEquals(GenresUiState(), genres.uiState.value)
    }

    @Test
    fun `same-user login between metadata and titles prevents the stale item request`() = runTest {
        val gate = DirectoryResponseGate()
        gateway.genreHandler = {
            gate.pause()
            sampleGenre(id = it)
        }
        detail.load("g1", "Old")
        gate.awaitStart()
        session.relogin()
        gate.resume()
        assertTrue(gateway.genreItemsCalls.isEmpty())
        assertEquals(GenreDetailUiState(), detail.uiState.value)
        detail.load("g1", "New")
        assertEquals(listOf("g1", "g1"), gateway.genreCalls)
        assertEquals("g1", gateway.genreItemsCalls.single().id)
    }

    @Test
    fun `a new genre uses its own fallback title and cancels previous metadata`() = runTest {
        val gate = DirectoryResponseGate()
        gateway.genreHandler = {
            if (it == "g2") throw MarinerError.Server(404, "raw")
            gate.pause()
            sampleGenre(id = it)
        }
        detail.load("g1", "Old")
        gate.awaitStart()
        detail.load("g2", "New")
        gate.resume()
        assertEquals("New", detail.uiState.value.title)
        assertTrue(detail.uiState.value.state is GenreDetailState.Error)
        assertTrue(gateway.genreItemsCalls.isEmpty())
    }

    @Test
    fun `same-user login during genre append drops late expiry`() = runTest {
        val gate = DirectoryResponseGate()
        gateway.genreItemsHandler = { _, offset, _ ->
            if (offset != 0L) {
                gate.pause()
                throw MarinerError.Unauthorized()
            }
            PaginatedLibraryEntries(
                items = listOf(sampleMediaEntry(id = "m1")),
                total = 2,
                limit = 20
            )
        }
        detail.load("g1", "Drama")
        detail.loadMore()
        gate.awaitStart()
        detail.loadMore()
        session.relogin()
        gate.resume()
        assertEquals(0, session.unauthorizedCalls)
        assertEquals(GenreDetailUiState(), detail.uiState.value)
        assertEquals(listOf(0L, 1L), gateway.genreItemsCalls.map { it.offset })
        assertEquals(listOf("g1"), gateway.genreCalls)
    }

    @Test
    fun `current genre item expiry clears the route and signed out retries do nothing`() = runTest {
        gateway.genreItemsHandler = { _, _, _ -> throw MarinerError.Unauthorized() }
        detail.load("g1", "Drama")
        detail.retry()
        genres.load()
        assertEquals(1, session.unauthorizedCalls)
        assertEquals(GenreDetailUiState(), detail.uiState.value)
        assertEquals(listOf("g1"), gateway.genreCalls)
        assertTrue(gateway.genresCalls.isEmpty())
    }

    @Test
    fun `loads localized genres with refresh failure retry and unauthorized`() = runTest {
        gateway.genresHandler = {
            when (gateway.genresCalls.size) {
                1 -> throw MarinerError.Server(500, "raw")
                2 -> listOf(sampleGenre(key = "science_fiction", name = "Sci-Fi", itemCount = 2))
                3 -> throw MarinerError.Server(500, "raw")
                else -> throw MarinerError.Unauthorized()
            }
        }
        genres.load()
        val failed = genres.uiState.awaitState { it.state is GenresState.Error }
        assertEquals(
            context.getString(R.string.errors_requestFailed),
            (failed.state as GenresState.Error).message
        )
        genres.retry()
        val loaded = genres.uiState.awaitState { it.state is GenresState.Loaded }
        val genre = (loaded.state as GenresState.Loaded).genres.single()
        assertEquals(context.getString(R.string.genres_scienceFiction), genre.label)
        assertEquals(context.getString(R.string.genres_itemCount, 2L), genre.itemCountLabel)

        genres.refresh()
        val retained = genres.uiState.value.state as GenresState.Loaded
        assertEquals(listOf(genre), retained.genres)
        assertEquals(context.getString(R.string.genres_refreshFailed), retained.refreshError)
        assertEquals(false, retained.isRefreshing)
        genres.refresh()
        genres.uiState.awaitState { it.state is GenresState.Loading }
        assertEquals(1, session.unauthorizedCalls)
    }

    @Test
    fun `account switch clears genres`() = runTest {
        gateway.genresHandler = { listOf(sampleGenre()) }
        genres.load()
        genres.uiState.awaitState { it.state is GenresState.Loaded }
        session.sessionState.value = testSession(userId = "user-2", username = "other")
        genres.uiState.awaitState { it.state is GenresState.Loading }
        assertEquals(GenresState.Loading, genres.uiState.value.state)
    }

    @Test
    fun `genre detail loads metadata paging and falls back to route title`() = runTest {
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
        detail.load("g1", "Route Name")
        val loaded = detail.uiState.awaitState {
            (it.state as? GenreDetailState.Loaded)?.entries?.size == 1
        }
        assertEquals(context.getString(R.string.genres_drama), loaded.title)
        assertEquals("g1", gateway.genreCalls.single())
        val page = loaded.state as GenreDetailState.Loaded
        assertTrue(page.hasMore)
        assertEquals(2, page.total)

        detail.loadMore()
        val more = detail.uiState.awaitState {
            (it.state as? GenreDetailState.Loaded)?.hasMore == false
        }
        val morePage = more.state as GenreDetailState.Loaded
        assertEquals(listOf("m1", "s1"), morePage.entries.map { it.id })
        assertEquals(2, morePage.entries.size)
        assertEquals(listOf("g1"), gateway.genreCalls)
        assertEquals(listOf(0L, 1L), gateway.genreItemsCalls.map { it.offset })
        assertTrue(gateway.genreItemsCalls.all { it.limit == 20L })
    }

    @Test
    fun `genre detail error keeps route title and account switch resets`() = runTest {
        gateway.genreHandler = { throw MarinerError.Server(404, "raw") }
        detail.load("g1", "Fallback")
        val failed = detail.uiState.awaitState { it.state is GenreDetailState.Error }
        assertEquals("Fallback", failed.title)
        assertTrue(failed.state is GenreDetailState.Error)

        gateway.genreHandler = { id -> sampleGenre(id = id) }
        detail.retry()
        detail.uiState.awaitState { it.state is GenreDetailState.Loaded }
        session.sessionState.value = testSession(userId = "user-2", username = "other")
        detail.uiState.awaitState { it.state is GenreDetailState.Loading }
        assertEquals("", detail.uiState.value.genreId)
    }

    @Test
    fun `genre append failure keeps the first page`() = runTest {
        gateway.genreItemsHandler = { _, offset, _ ->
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
        detail.load("g1", "Drama")
        detail.uiState.awaitState {
            (it.state as? GenreDetailState.Loaded)?.hasMore == true
        }
        detail.loadMore()
        val moreFailed = detail.uiState.awaitState {
            (it.state as? GenreDetailState.Loaded)?.loadMoreError != null
        }
        assertTrue(
            (moreFailed.state as GenreDetailState.Loaded).loadMoreError.orEmpty().isNotBlank()
        )
        assertEquals(2, gateway.genreItemsCalls.size)
    }

    @Test
    fun `genre detail refresh failure while load more is in flight clears loading flags`() =
        runTest {
            val loadMoreGate = DirectoryResponseGate()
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
                        loadMoreGate.pause()
                        PaginatedLibraryEntries()
                    }
                    else -> {
                        assertTrue(offset == 0L)
                        throw MarinerError.Server(500, "raw")
                    }
                }
            }
            detail.load("g1", "Drama")
            detail.uiState.awaitState {
                (it.state as? GenreDetailState.Loaded)?.hasMore == true
            }
            detail.loadMore()
            loadMoreGate.awaitStart()
            assertTrue(
                (detail.uiState.value.state as GenreDetailState.Loaded).isLoadingMore
            )

            detail.refresh()
            val failed = detail.uiState.awaitState {
                (it.state as? GenreDetailState.Loaded)?.refreshError != null
            }
            val loaded = failed.state as GenreDetailState.Loaded
            assertEquals(false, loaded.isRefreshing)
            assertEquals(false, loaded.isLoadingMore)
            assertEquals(null, loaded.loadMoreError)
            assertEquals(listOf("m1"), loaded.entries.map { it.id })
            loadMoreGate.resume()
            assertEquals(failed, detail.uiState.value)
        }
}
