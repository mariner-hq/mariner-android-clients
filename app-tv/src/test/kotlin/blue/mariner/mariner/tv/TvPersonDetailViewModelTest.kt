package blue.mariner.mariner.tv

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.LibraryEntry
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.MediaItem
import blue.mariner.mariner.core.api.PaginatedLibraryEntries
import blue.mariner.mariner.core.api.Person
import blue.mariner.mariner.core.api.Show
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.tv.browse.TvEntriesState
import blue.mariner.mariner.tv.discovery.TvDiscoveryMapper
import blue.mariner.mariner.tv.discovery.TvEntryKind
import blue.mariner.mariner.tv.discovery.TvPersonDetailState
import blue.mariner.mariner.tv.discovery.TvPersonDetailViewModel
import blue.mariner.mariner.tv.error.TvErrorMessages
import java.net.ConnectException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TvPersonDetailViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val gateway = FakeTvGateway()
    private val session = FakeTvSessionGateway()
    private val model by lazy {
        TvPersonDetailViewModel(
            gateway,
            session,
            TvDiscoveryMapper(context),
            TvErrorMessages(context)
        )
    }

    private suspend fun page(predicate: (TvEntriesState.Loaded) -> Boolean): TvEntriesState.Loaded {
        val result = model.uiState.awaitTvState {
            it is TvPersonDetailState.Loaded &&
                it.credits is TvEntriesState.Loaded &&
                predicate(it.credits)
        } as TvPersonDetailState.Loaded
        return result.credits as TvEntriesState.Loaded
    }

    @Test
    fun `filmography advances by raw count and retries the failed page without losing titles`() =
        runTest {
            val movie = LibraryEntry(kind = "movie", item = MediaItem("one", title = "Movie"))
            val show = LibraryEntry(kind = "tv", show = Show("one", title = "Series"))
            val offsets = mutableListOf<Long>()
            gateway.fetchCredits = { id, offset, limit ->
                assertEquals("person", id)
                assertEquals(24L, limit)
                offsets += offset
                when (offsets.size) {
                    1 -> PaginatedLibraryEntries(
                        listOf(movie, movie, movie.copy(item = MediaItem("../bad"))),
                        total = 5
                    )
                    2 -> throw MarinerError.Network(ConnectException())
                    else -> PaginatedLibraryEntries(listOf(movie, show), total = 5, offset = 3)
                }
            }
            model.load("person")
            assertEquals(1, page { it.hasMore }.entries.size)
            model.loadMore()
            assertEquals(1, page { it.loadMoreError != null }.entries.size)
            model.loadMore()
            val last = page { !it.hasMore }
            assertEquals(listOf(TvEntryKind.Item, TvEntryKind.Show), last.entries.map { it.kind })
            assertEquals(listOf(0L, 3L, 3L), offsets)
        }

    @Test
    fun `unsafe routes and mismatched profile identities never load credits`() = runTest {
        var profiles = 0
        gateway.fetchPerson = {
            profiles++
            Person("other", "Other")
        }
        gateway.fetchCredits = { _, _, _ -> throw AssertionError("Unexpected credit request") }
        model.load("../bad")
        assertTrue(model.uiState.value is TvPersonDetailState.Error)
        assertEquals(0, profiles)
        model.load("person")
        model.uiState.awaitTvState { it is TvPersonDetailState.Error }
        assertEquals(1, profiles)
    }

    @Test
    fun `credit failure preserves profile for retry and an empty response stops paging`() =
        runTest {
            var profiles = 0
            gateway.fetchPerson = {
                profiles++
                Person(it, "Lee")
            }
            gateway.fetchCredits = { _, _, _ -> throw MarinerError.Network(ConnectException()) }
            model.load("person")
            model.uiState.awaitTvState {
                it is TvPersonDetailState.Loaded && it.credits is TvEntriesState.Error
            }
            gateway.fetchCredits = { _, _, _ -> PaginatedLibraryEntries(total = 9) }
            model.retry()
            assertFalse(page { true }.hasMore)
            assertEquals(1, profiles)
        }

    @Test
    fun `late filmography unauthorized cannot expire a replacement session`() = runTest {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        gateway.fetchCredits = { _, _, _ ->
            started.complete(Unit)
            withContext(NonCancellable) { release.await() }
            throw MarinerError.Unauthorized()
        }
        model.load("person")
        started.await()
        session.sessionState.value = testTvSession(userId = "other")
        release.complete(Unit)
        testScheduler.advanceUntilIdle()
        assertEquals(TvPersonDetailState.Loading, model.uiState.value)
        assertEquals(0, session.unauthorizedCalls)
    }
}
