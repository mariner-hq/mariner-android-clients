package blue.mariner.mariner.discovery

import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.LibraryEntry
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.MediaItem
import java.io.IOException
import java.time.Duration
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowSystemClock

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
internal class SearchRequestLifecycleTest : SearchRequestFixture() {
    @Test
    fun `stale search revalidates the same result identity and retries without stale rows`() =
        runTest {
            discovery.searchHandler = { _, _, offset, _ ->
                searchPage(listOf(sampleMediaEntry(id = "old-$offset")), total = 40)
            }
            submit("arrival")
            viewModel.loadMore()
            val before = viewModel.uiState.value.result as SearchResultState.Success
            assertEquals(2, before.items.size)
            viewModel.resume()
            assertEquals(2, discovery.searchRequests.size)
            ShadowSystemClock.advanceBy(Duration.ofSeconds(61))
            discovery.searchHandler = { _, _, offset, _ ->
                if (offset != 0) throw MarinerError.Server(500)
                searchPage(listOf(sampleMediaEntry(id = "new")), total = 40)
            }
            viewModel.resume()
            val failed = viewModel.uiState.value.result as SearchResultState.Success
            assertEquals(before.items, failed.items)
            assertTrue(failed.refreshError != null)
            viewModel.resume()
            assertEquals(4, discovery.searchRequests.size)
            discovery.searchHandler = { _, _, _, _ ->
                searchPage(listOf(sampleMediaEntry(id = "new")))
            }
            viewModel.retry()
            val fresh = viewModel.uiState.value.result as SearchResultState.Success
            assertEquals(before.resultId, fresh.resultId)
            assertEquals("new", fresh.items.single().id)
            assertFalse(fresh.hasMore)
            assertNull(fresh.refreshError)
        }

    @Test
    fun `same account sign-in drops pending search and clears query`() = runTest {
        val sessions = DiscoveryBreadthSessionFixture()
        val search = createViewModel(discovery, sessions)
        search.onQueryChange("arrival")
        sessions.relogin()
        advanceTimeBy(SEARCH_DEBOUNCE_MILLIS)
        runCurrent()
        assertTrue(discovery.searchRequests.isEmpty())
        assertEquals(SearchUiState(), search.uiState.value)
    }

    @Test
    fun `same account replacement during paging rejects old expiry and permits new search`() =
        runTest {
            val sessions = DiscoveryBreadthSessionFixture()
            val search = createViewModel(discovery, sessions)
            discovery.searchHandler = { _, _, offset, _ ->
                if (offset != null && offset > 0) {
                    sessions.relogin()
                    throw MarinerError.Unauthorized()
                }
                searchPage(listOf(sampleMediaEntry()), total = 45)
            }
            search.onQueryChange("arrival")
            search.submit()
            search.loadMore()
            runCurrent()
            assertEquals(2, discovery.searchRequests.size)
            assertEquals(0, sessions.unauthorizedCalls)
            assertEquals(SearchUiState(), search.uiState.value)
            search.onQueryChange("new")
            search.submit()
            assertTrue(search.uiState.value.result is SearchResultState.Success)
        }

    private fun musicEntry(id: String): LibraryEntry = LibraryEntry(
        kind = "music",
        item = MediaItem(id = id, title = "Track $id")
    )

    @Test
    fun `typed queries debounce to the final query and cancel earlier pending search`() = runTest {
        discovery.searchHandler = { query, _, _, _ ->
            searchPage(listOf(sampleMediaEntry(title = query)))
        }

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
    fun `edits just before and at the pending deadline restart the full debounce`() = runTest {
        viewModel.onQueryChange("a")
        advanceTimeBy(299)
        viewModel.onQueryChange("ar")
        advanceTimeBy(300)
        // The edit wins if it arrives at the deadline before the timer resumes.
        viewModel.onQueryChange("arrival")
        runCurrent()
        advanceTimeBy(299)
        runCurrent()
        assertTrue(discovery.searchRequests.isEmpty())
        advanceTimeBy(1)
        runCurrent()
        assertEquals(listOf("arrival"), discovery.searchRequests.map { it.first })
    }

    @Test
    fun `submit at the deadline coalesces until settled then permits the same query`() = runTest {
        val gate = SearchRequestGate()
        discovery.searchHandler = { _, _, _, _ ->
            gate.pause()
            searchPage()
        }
        viewModel.onQueryChange("a")
        advanceTimeBy(299)
        viewModel.onQueryChange("arrival")
        advanceTimeBy(300)
        viewModel.submit()
        runCurrent()
        gate.awaitStart()
        viewModel.submit()
        advanceTimeBy(301)
        runCurrent()
        assertEquals(listOf("arrival"), discovery.searchRequests.map { it.first })
        gate.resume()
        runCurrent()
        val first = viewModel.uiState.value.result as SearchResultState.Success
        submit(" arrival ")
        runCurrent()
        val second = viewModel.uiState.value.result as SearchResultState.Success
        assertTrue(second.resultId > first.resultId)
        assertEquals(listOf("arrival", "arrival"), discovery.searchRequests.map { it.first })
    }

    @Test
    fun `explicit submit bypasses the debounce and does not schedule a duplicate`() = runTest {
        discovery.searchHandler = { query, _, _, _ ->
            searchPage(listOf(sampleMediaEntry(title = query)))
        }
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
        val gate = SearchRequestGate()
        discovery.searchHandler = { _, _, _, _ ->
            gate.pause()
            searchPage(listOf(sampleMediaEntry()))
        }
        submit("arrival")
        gate.awaitStart()

        viewModel.submit()
        submit(" arrival ")
        advanceTimeBy(SEARCH_DEBOUNCE_MILLIS)
        runCurrent()
        assertEquals(SearchResultState.Loading("arrival"), viewModel.uiState.value.result)
        assertEquals(1, discovery.searchRequests.size)

        gate.resume()
        viewModel.uiState.awaitState { it.result is SearchResultState.Success }
        assertEquals(1, discovery.searchRequests.size)
    }

    @Test
    fun `scope changes send server types and replace pending debounce immediately`() = runTest {
        discovery.searchHandler = { _, type, _, _ ->
            when (type) {
                "tv" -> searchPage(listOf(sampleShowEntry()))
                null -> searchPage(
                    people = listOf(samplePerson()),
                    total = 1
                )
                else -> searchPage(listOf(sampleMediaEntry()))
            }
        }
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
        discovery.searchHandler = { _, _, _, _ ->
            searchPage(listOf(sampleMediaEntry()))
        }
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
        val gate = SearchRequestGate()
        discovery.searchHandler = { _, _, _, _ ->
            gate.pause()
            searchPage(listOf(sampleMediaEntry()))
        }
        viewModel.onQueryChange("arrival")
        viewModel.onScopeChange(SearchScope.Movies)
        gate.awaitStart()

        viewModel.clearQuery()
        assertEquals("", viewModel.uiState.value.query)
        assertEquals(SearchScope.Movies, viewModel.uiState.value.scope)
        assertEquals(SearchResultState.Idle, viewModel.uiState.value.result)
        gate.resume()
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
        val gate = SearchRequestGate()
        discovery.searchHandler = { _, type, _, _ ->
            if (type == null) {
                gate.pause()
                searchPage(listOf(sampleMediaEntry(id = "old", title = "Old")))
            } else {
                searchPage(listOf(sampleShowEntry(id = "new", title = "New Show")))
            }
        }
        submit("old")
        gate.awaitStart()

        viewModel.onScopeChange(SearchScope.Tv)
        viewModel.uiState.awaitState {
            val result = it.result as? SearchResultState.Success
            it.scope == SearchScope.Tv && result?.items?.singleOrNull()?.id == "new"
        }
        gate.resume()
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
        val gate = SearchRequestGate()
        discovery.searchHandler = { _, type, offset, _ ->
            when {
                type == "tv" -> searchPage(listOf(sampleShowEntry()))
                offset == 0 -> searchPage(
                    items = listOf(sampleMediaEntry(id = "m1", title = "One")),
                    total = 40
                )
                else -> {
                    gate.pause()
                    searchPage(
                        items = listOf(sampleMediaEntry(id = "m2", title = "Stale")),
                        total = 40,
                        offset = 20
                    )
                }
            }
        }
        submit("arrival")
        viewModel.uiState.awaitState { it.result is SearchResultState.Success }
        viewModel.loadMore()
        gate.awaitStart()

        viewModel.onScopeChange(SearchScope.Tv)
        viewModel.uiState.awaitState {
            val result = it.result as? SearchResultState.Success
            it.scope == SearchScope.Tv &&
                result?.items?.singleOrNull()?.kind ==
                DiscoveryEntryKind.Show
        }
        gate.resume()
        runCurrent()

        val result = viewModel.uiState.value.result as SearchResultState.Success
        assertEquals(listOf("show-1"), result.items.map { it.id })
        assertEquals("tv", discovery.searchRequests.last().second)
    }

    @Test
    fun `music is filtered and hidden pages keep paging honest`() = runTest {
        discovery.searchHandler = { _, _, offset, _ ->
            when (offset) {
                0 -> searchPage(
                    items = listOf(musicEntry("mu1")),
                    suggestion = "arrival",
                    total = 60
                )
                20 -> searchPage(
                    items = listOf(musicEntry("mu2"), sampleMediaEntry(id = "m2", title = "Two")),
                    suggestion = "arrival",
                    total = 60,
                    offset = 20
                )
                else -> searchPage(
                    items = listOf(sampleMediaEntry(id = "m3", title = "Three")),
                    total = 60,
                    offset = 40
                )
            }
        }
        submit("track")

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
        discovery.searchHandler = { _, _, offset, _ ->
            when (offset) {
                0 -> searchPage(
                    items = listOf(musicEntry("mu1")),
                    people = listOf(samplePerson()),
                    total = 60
                )
                else -> searchPage(
                    items = listOf(sampleMediaEntry(id = "m2", title = "Two")),
                    people = listOf(samplePerson()),
                    total = 60,
                    offset = 20
                )
            }
        }
        submit("track")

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
        discovery.searchHandler = { query, _, _, _ ->
            searchPage(listOf(sampleMediaEntry(title = query)))
        }
        submit("old")
        val firstState = viewModel.uiState.awaitState {
            it.result is SearchResultState.Success
        }
        val first = firstState.result as SearchResultState.Success
        viewModel.clearQuery()
        submit("new")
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
        discovery.searchHandler = { _, _, _, _ ->
            searchPage(
                items = listOf(
                    sampleMediaEntry(id = "m1", title = "Movie"),
                    sampleShowEntry(id = "s1", title = "Show"),
                    musicEntry("mu1")
                ),
                total = 3
            )
        }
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
        discovery.searchHandler = { query, _, _, _ ->
            searchPage(listOf(sampleMediaEntry(title = "Result for $query")))
        }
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
        var fail = true
        discovery.searchHandler = { _, _, _, _ ->
            if (fail) throw MarinerError.Network(IOException("offline"))
            searchPage(listOf(sampleMediaEntry()))
        }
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
        discovery.searchHandler = { _, _, _, _ ->
            searchPage(listOf(sampleMediaEntry()))
        }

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
