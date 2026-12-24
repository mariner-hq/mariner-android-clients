package blue.mariner.mariner.discovery

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.LibraryEntry
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.MediaItem
import blue.mariner.mariner.core.api.SearchResponse
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.error.MarinerErrorMessages
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SearchRequestLifecycleTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun musicEntry(id: String): LibraryEntry = LibraryEntry(
        kind = "music",
        item = MediaItem(id = id, title = "Track $id")
    )

    private fun createViewModel(
        discovery: FakeDiscoveryGateway,
        session: FakeSessionGateway = FakeSessionGateway()
    ): SearchViewModel = SearchViewModel(
        discoveryGateway = discovery,
        sessionGateway = session,
        contentMapper = DiscoveryContentMapper(context),
        errorMessages = MarinerErrorMessages(context),
        context = context
    )

    @Test
    fun `typed queries debounce to the final query and cancel earlier pending search`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.searchHandler = { query, _, _, _ ->
            SearchResponse(
                items = listOf(sampleMediaEntry(title = query)),
                total = 1,
                offset = 0,
                limit = 20
            )
        }
        val viewModel = createViewModel(discovery)

        viewModel.onQueryChange("a")
        advanceTimeBy(100)
        viewModel.onQueryChange("ar")
        advanceTimeBy(100)
        viewModel.onQueryChange("arrival")
        advanceTimeBy(SEARCH_DEBOUNCE_MILLIS - 1)
        runCurrent()
        assertTrue(discovery.searchRequests.isEmpty())
        assertEquals("arrival", viewModel.uiState.value.query)
        assertEquals(SearchResultState.Idle, viewModel.uiState.value.result)

        advanceTimeBy(1)
        runCurrent()

        val loaded = viewModel.uiState.awaitState { it.result is SearchResultState.Success }
        assertEquals("arrival", (loaded.result as SearchResultState.Success).query)
        assertEquals(listOf("arrival"), discovery.searchRequests.map { it.first })
        assertEquals(listOf(null), discovery.searchRequests.map { it.second })
    }

    @Test
    fun `explicit submit bypasses the debounce and does not schedule a duplicate`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.searchHandler = { query, _, _, _ ->
            SearchResponse(
                items = listOf(sampleMediaEntry(title = query)),
                total = 1,
                offset = 0,
                limit = 20
            )
        }
        val viewModel = createViewModel(discovery)
        viewModel.onQueryChange("arrival")

        viewModel.submit()
        viewModel.uiState.awaitState { it.result is SearchResultState.Success }

        advanceTimeBy(SEARCH_DEBOUNCE_MILLIS * 2)
        runCurrent()
        assertEquals(1, discovery.searchRequests.size)
        assertEquals("arrival", discovery.searchRequests.single().first)
    }

    @Test
    fun `duplicate submit and trailing whitespace during loading issue one request`() = runTest {
        val discovery = FakeDiscoveryGateway()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        discovery.searchHandler = { _, _, _, _ ->
            started.complete(Unit)
            release.await()
            SearchResponse(
                items = listOf(sampleMediaEntry()),
                total = 1,
                offset = 0,
                limit = 20
            )
        }
        val viewModel = createViewModel(discovery)
        viewModel.onQueryChange("arrival")
        viewModel.submit()
        started.await()

        viewModel.submit()
        viewModel.onQueryChange(" arrival ")
        viewModel.submit()
        advanceTimeBy(SEARCH_DEBOUNCE_MILLIS)
        runCurrent()
        assertEquals(SearchResultState.Loading("arrival"), viewModel.uiState.value.result)
        assertEquals(1, discovery.searchRequests.size)

        release.complete(Unit)
        viewModel.uiState.awaitState { it.result is SearchResultState.Success }
        assertEquals(1, discovery.searchRequests.size)
    }

    @Test
    fun `scope changes send server types and replace pending debounce immediately`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.searchHandler = { _, type, _, _ ->
            when (type) {
                "tv" -> SearchResponse(
                    items = listOf(sampleShowEntry()),
                    total = 1,
                    offset = 0,
                    limit = 20
                )
                null -> SearchResponse(
                    people = listOf(samplePerson()),
                    total = 1,
                    offset = 0,
                    limit = 20
                )
                else -> SearchResponse(
                    items = listOf(sampleMediaEntry()),
                    total = 1,
                    offset = 0,
                    limit = 20
                )
            }
        }
        val viewModel = createViewModel(discovery)
        viewModel.onQueryChange("arrival")

        viewModel.onScopeChange(SearchScope.Movies)
        val movies = viewModel.uiState.awaitState { it.result is SearchResultState.Success }
        assertEquals(SearchScope.Movies, movies.scope)
        assertEquals("movie", discovery.searchRequests.last().second)

        viewModel.onScopeChange(SearchScope.Tv)
        viewModel.uiState.awaitState {
            val result = it.result as? SearchResultState.Success
            it.scope == SearchScope.Tv &&
                result?.items?.singleOrNull()?.kind ==
                DiscoveryEntryKind.Show
        }
        assertEquals("tv", discovery.searchRequests.last().second)

        viewModel.onScopeChange(SearchScope.People)
        val people = viewModel.uiState.awaitState {
            val result = it.result as? SearchResultState.Success
            it.scope == SearchScope.People && result?.people?.size == 1
        }
        assertNull(discovery.searchRequests.last().second)
        val peopleResult = people.result as SearchResultState.Success
        assertFalse(peopleResult.hasMore)
        val requestsAfterPeople = discovery.searchRequests.size
        advanceTimeBy(SEARCH_DEBOUNCE_MILLIS * 2)
        runCurrent()
        assertEquals(requestsAfterPeople, discovery.searchRequests.size)
        viewModel.loadMore()
        assertEquals(requestsAfterPeople, discovery.searchRequests.size)

        viewModel.onScopeChange(SearchScope.All)
        viewModel.uiState.awaitState {
            it.scope == SearchScope.All && it.result is SearchResultState.Success
        }
        assertEquals(4, discovery.searchRequests.size)
        assertEquals(
            listOf("movie", "tv", null, null),
            discovery.searchRequests.map { it.second }
        )
    }

    @Test
    fun `scope change cancels pending debounce without a second request`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.searchHandler = { _, _, _, _ ->
            SearchResponse(items = listOf(sampleMediaEntry()), total = 1, offset = 0, limit = 20)
        }
        val viewModel = createViewModel(discovery)
        viewModel.onQueryChange("arrival")
        advanceTimeBy(100)

        viewModel.onScopeChange(SearchScope.Movies)
        viewModel.uiState.awaitState { it.result is SearchResultState.Success }
        advanceTimeBy(SEARCH_DEBOUNCE_MILLIS * 2)
        runCurrent()

        assertEquals(1, discovery.searchRequests.size)
        assertEquals("movie", discovery.searchRequests.single().second)
    }

    @Test
    fun `clear query cancels pending and in-flight work while keeping scope`() = runTest {
        val discovery = FakeDiscoveryGateway()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        discovery.searchHandler = { _, _, _, _ ->
            started.complete(Unit)
            release.await()
            SearchResponse(items = listOf(sampleMediaEntry()), total = 1, offset = 0, limit = 20)
        }
        val viewModel = createViewModel(discovery)
        viewModel.onQueryChange("arrival")
        viewModel.onScopeChange(SearchScope.Movies)
        started.await()

        viewModel.clearQuery()
        assertEquals("", viewModel.uiState.value.query)
        assertEquals(SearchScope.Movies, viewModel.uiState.value.scope)
        assertEquals(SearchResultState.Idle, viewModel.uiState.value.result)
        release.complete(Unit)
        runCurrent()
        assertEquals(SearchResultState.Idle, viewModel.uiState.value.result)
        assertEquals(1, discovery.searchRequests.size)

        val next = FakeDiscoveryGateway()
        val nextViewModel = createViewModel(next)
        nextViewModel.onQueryChange("arrival")
        advanceTimeBy(100)
        nextViewModel.clearQuery()
        advanceTimeBy(SEARCH_DEBOUNCE_MILLIS * 2)
        runCurrent()
        assertTrue(next.searchRequests.isEmpty())
    }

    @Test
    fun `stale in-flight response cannot publish after a scope change`() = runTest {
        val discovery = FakeDiscoveryGateway()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        discovery.searchHandler = { _, type, _, _ ->
            if (type == null) {
                started.complete(Unit)
                release.await()
                SearchResponse(
                    items = listOf(sampleMediaEntry(id = "old", title = "Old")),
                    total = 1,
                    offset = 0,
                    limit = 20
                )
            } else {
                SearchResponse(
                    items = listOf(sampleShowEntry(id = "new", title = "New Show")),
                    total = 1,
                    offset = 0,
                    limit = 20
                )
            }
        }
        val viewModel = createViewModel(discovery)
        viewModel.onQueryChange("old")
        viewModel.submit()
        started.await()

        viewModel.onScopeChange(SearchScope.Tv)
        viewModel.uiState.awaitState {
            val result = it.result as? SearchResultState.Success
            it.scope == SearchScope.Tv && result?.items?.singleOrNull()?.id == "new"
        }
        release.complete(Unit)
        runCurrent()

        val settled = viewModel.uiState.value
        assertEquals(SearchScope.Tv, settled.scope)
        val result = settled.result as SearchResultState.Success
        assertEquals(listOf("new"), result.items.map { it.id })
        assertEquals(
            1,
            settled.presentation().let {
                (it as SearchPresentation.Results).items.size
            }
        )
    }

    @Test
    fun `stale load more cannot append after a scope change`() = runTest {
        val discovery = FakeDiscoveryGateway()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        discovery.searchHandler = { _, type, offset, _ ->
            when {
                type == "tv" -> SearchResponse(
                    items = listOf(sampleShowEntry()),
                    total = 1,
                    offset = 0,
                    limit = 20
                )
                offset == 0 -> SearchResponse(
                    items = listOf(sampleMediaEntry(id = "m1", title = "One")),
                    total = 40,
                    offset = 0,
                    limit = 20
                )
                else -> {
                    started.complete(Unit)
                    release.await()
                    SearchResponse(
                        items = listOf(sampleMediaEntry(id = "m2", title = "Stale")),
                        total = 40,
                        offset = 20,
                        limit = 20
                    )
                }
            }
        }
        val viewModel = createViewModel(discovery)
        viewModel.onQueryChange("arrival")
        viewModel.submit()
        viewModel.uiState.awaitState { it.result is SearchResultState.Success }
        viewModel.loadMore()
        started.await()

        viewModel.onScopeChange(SearchScope.Tv)
        viewModel.uiState.awaitState {
            val result = it.result as? SearchResultState.Success
            it.scope == SearchScope.Tv &&
                result?.items?.singleOrNull()?.kind ==
                DiscoveryEntryKind.Show
        }
        release.complete(Unit)
        runCurrent()

        val result = viewModel.uiState.value.result as SearchResultState.Success
        assertEquals(listOf("show-1"), result.items.map { it.id })
        assertEquals("tv", discovery.searchRequests.last().second)
    }

    @Test
    fun `music is filtered and hidden pages keep paging honest`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.searchHandler = { _, _, offset, _ ->
            when (offset) {
                0 -> SearchResponse(
                    items = listOf(musicEntry("mu1")),
                    suggestion = "arrival",
                    total = 60,
                    offset = 0,
                    limit = 20
                )
                20 -> SearchResponse(
                    items = listOf(musicEntry("mu2"), sampleMediaEntry(id = "m2", title = "Two")),
                    suggestion = "arrival",
                    total = 60,
                    offset = 20,
                    limit = 20
                )
                else -> SearchResponse(
                    items = listOf(sampleMediaEntry(id = "m3", title = "Three")),
                    total = 60,
                    offset = 40,
                    limit = 20
                )
            }
        }
        val viewModel = createViewModel(discovery)
        viewModel.onQueryChange("track")
        viewModel.submit()

        val filtered = viewModel.uiState.awaitState { it.result is SearchResultState.Success }
        val first = filtered.result as SearchResultState.Success
        assertTrue(first.items.isEmpty())
        assertTrue(first.hasMore)
        assertEquals("arrival", first.suggestion)
        assertTrue(filtered.presentation() is SearchPresentation.FilteredEmptyYet)

        viewModel.loadMore()
        val second = viewModel.uiState.awaitState {
            val result = it.result as? SearchResultState.Success
            result != null && result.items.isNotEmpty() && !result.isLoadingMore
        }
        val afterSecond = second.result as SearchResultState.Success
        assertEquals(listOf("m2"), afterSecond.items.map { it.id })
        assertTrue(afterSecond.hasMore)
        assertEquals("arrival", afterSecond.suggestion)
    }

    @Test
    fun `all scope shows people on a filtered first media page and keeps paging media`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.searchHandler = { _, _, offset, _ ->
            when (offset) {
                0 -> SearchResponse(
                    items = listOf(musicEntry("mu1")),
                    people = listOf(samplePerson()),
                    total = 60,
                    offset = 0,
                    limit = 20
                )
                else -> SearchResponse(
                    items = listOf(sampleMediaEntry(id = "m2", title = "Two")),
                    people = listOf(samplePerson()),
                    total = 60,
                    offset = 20,
                    limit = 20
                )
            }
        }
        val viewModel = createViewModel(discovery)
        viewModel.onQueryChange("track")
        viewModel.submit()

        val firstState = viewModel.uiState.awaitState { it.result is SearchResultState.Success }
        val first = firstState.result as SearchResultState.Success
        assertTrue(first.items.isEmpty())
        assertEquals(listOf("person-1"), first.people.map { it.id })
        assertTrue(first.hasMore)
        assertTrue(first.resultId > 0L)
        val firstPresentation = firstState.presentation() as SearchPresentation.Results
        assertTrue(firstPresentation.items.isEmpty())
        assertEquals(listOf("person-1"), firstPresentation.people.map { it.id })
        assertEquals(1L, firstPresentation.count)

        viewModel.loadMore()
        val second = viewModel.uiState.awaitState {
            val result = it.result as? SearchResultState.Success
            result != null && result.items.isNotEmpty() && !result.isLoadingMore
        }.result as SearchResultState.Success
        assertEquals(listOf("m2"), second.items.map { it.id })
        assertEquals(listOf("person-1"), second.people.map { it.id })
        assertEquals(first.resultId, second.resultId)
        assertEquals(listOf(0, 20), discovery.searchRequests.map { it.third.first })
        val secondPresentation =
            viewModel.uiState.value.presentation() as SearchPresentation.Results
        assertEquals(2L, secondPresentation.count)
    }

    @Test
    fun `new settled search gets a new opaque result identity`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.searchHandler = { query, _, _, _ ->
            SearchResponse(
                items = listOf(sampleMediaEntry(title = query)),
                total = 1,
                offset = 0,
                limit = 20
            )
        }
        val viewModel = createViewModel(discovery)
        viewModel.onQueryChange("old")
        viewModel.submit()
        val firstState = viewModel.uiState.awaitState {
            it.result is SearchResultState.Success
        }
        val first = firstState.result as SearchResultState.Success
        viewModel.clearQuery()
        viewModel.onQueryChange("new")
        viewModel.submit()
        val secondState = viewModel.uiState.awaitState {
            val result = it.result as? SearchResultState.Success
            result != null && result.query == "new"
        }
        val second = secondState.result as SearchResultState.Success

        assertTrue(first.resultId > 0L)
        assertTrue(second.resultId > first.resultId)
        assertFalse(first.resultId == second.resultId)
    }

    @Test
    fun `music and other media are filtered out of movie scope`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.searchHandler = { _, _, _, _ ->
            SearchResponse(
                items = listOf(
                    sampleMediaEntry(id = "m1", title = "Movie"),
                    sampleShowEntry(id = "s1", title = "Show"),
                    musicEntry("mu1")
                ),
                total = 3,
                offset = 0,
                limit = 20
            )
        }
        val viewModel = createViewModel(discovery)
        viewModel.onQueryChange("all")
        viewModel.onScopeChange(SearchScope.Movies)
        val result = viewModel.uiState.awaitState {
            it.result is SearchResultState.Success
        }.result as SearchResultState.Success
        assertEquals(listOf("m1"), result.items.map { it.id })
        assertEquals("movie", discovery.searchRequests.single().second)
    }

    @Test
    fun `suggestion click cancels pending debounce and searches immediately`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.searchHandler = { query, _, _, _ ->
            SearchResponse(
                items = listOf(sampleMediaEntry(title = "Result for $query")),
                total = 1,
                offset = 0,
                limit = 20
            )
        }
        val viewModel = createViewModel(discovery)
        viewModel.onQueryChange("ariv")
        advanceTimeBy(100)

        viewModel.onSuggestionClick(" arrival ")

        assertEquals("arrival", viewModel.uiState.value.query)
        val result = viewModel.uiState.awaitState {
            it.result is SearchResultState.Success
        }.result as SearchResultState.Success
        assertEquals("arrival", result.query)
        advanceTimeBy(SEARCH_DEBOUNCE_MILLIS * 2)
        runCurrent()
        assertEquals(listOf("arrival"), discovery.searchRequests.map { it.first })
    }

    @Test
    fun `retry preserves scope and sends its server type`() = runTest {
        val discovery = FakeDiscoveryGateway()
        var fail = true
        discovery.searchHandler = { _, _, _, _ ->
            if (fail) throw MarinerError.Network(IOException("offline"))
            SearchResponse(items = listOf(sampleMediaEntry()), total = 1, offset = 0, limit = 20)
        }
        val viewModel = createViewModel(discovery)
        viewModel.onQueryChange("arrival")
        viewModel.onScopeChange(SearchScope.Movies)
        val failed = viewModel.uiState.awaitState { it.result is SearchResultState.Error }
        assertEquals(SearchScope.Movies, failed.scope)
        assertEquals(
            context.getString(R.string.errors_offline),
            (failed.result as SearchResultState.Error).message
        )

        fail = false
        viewModel.retry()
        val loaded = viewModel.uiState.awaitState { it.result is SearchResultState.Success }
        assertEquals(SearchScope.Movies, loaded.scope)
        assertEquals(
            listOf("movie", "movie"),
            discovery.searchRequests.map { it.second }
        )
    }

    @Test
    fun `blank edits cancel pending search and account switch clears scope and query`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.searchHandler = { _, _, _, _ ->
            SearchResponse(items = listOf(sampleMediaEntry()), total = 1, offset = 0, limit = 20)
        }
        val session = FakeSessionGateway()
        val viewModel = createViewModel(discovery, session)

        viewModel.onQueryChange("arrival")
        advanceTimeBy(100)
        viewModel.onQueryChange("   ")
        advanceTimeBy(SEARCH_DEBOUNCE_MILLIS * 2)
        runCurrent()
        assertTrue(discovery.searchRequests.isEmpty())
        assertEquals(SearchResultState.Idle, viewModel.uiState.value.result)

        viewModel.onQueryChange("arrival")
        viewModel.onScopeChange(SearchScope.Tv)
        viewModel.uiState.awaitState { it.result is SearchResultState.Success }
        session.sessionState.value = testSession(userId = "user-2", username = "other")

        val cleared = viewModel.uiState.awaitState {
            it.query.isEmpty() && it.scope == SearchScope.All && it.result == SearchResultState.Idle
        }
        assertEquals("", cleared.query)
        assertEquals(SearchScope.All, cleared.scope)
    }
}
