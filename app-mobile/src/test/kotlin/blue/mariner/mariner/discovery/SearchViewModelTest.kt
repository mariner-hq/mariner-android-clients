package blue.mariner.mariner.discovery

import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class SearchViewModelTest : SearchRequestFixture() {
    @Test
    fun `blank query submit is ignored and clears previous results`() = runTest {
        discovery.searchHandler = { _, _, _, _ ->
            searchPage(listOf(sampleMediaEntry()))
        }
        submit("arrival")
        viewModel.uiState.awaitState { it.result is SearchResultState.Success }

        submit("   ")

        val state = viewModel.uiState.value
        assertEquals(SearchResultState.Idle, state.result)
        assertEquals("   ", state.query)
        assertEquals(1, discovery.searchRequests.size)
    }

    @Test
    fun `first search page maps items people suggestion and paging state`() = runTest {
        discovery.searchHandler = { _, _, _, _ ->
            searchPage(
                items = listOf(sampleMediaEntry(), sampleShowEntry()),
                people = listOf(samplePerson()),
                suggestion = "  arrival  ",
                total = 45
            )
        }

        submit("  arrival  ")

        val loaded = viewModel.uiState.awaitState { it.result is SearchResultState.Success }
        val result = loaded.result as SearchResultState.Success
        assertEquals("  arrival  ", loaded.query)
        assertEquals("arrival", result.query)
        assertEquals(listOf("Arrival", "The Show"), result.items.map { it.title })
        assertEquals(DiscoveryEntryKind.Show, result.items[1].kind)
        assertEquals("Jane Doe", result.people.single().name)
        assertEquals(
            context.getString(R.string.search_creditCount, 4L),
            result.people.single().subtitle
        )
        assertEquals("arrival", result.suggestion)
        assertEquals(45L, result.total)
        assertEquals(20, result.nextOffset)
        assertTrue(result.hasMore)
        assertFalse(result.isLoadingMore)
        assertNull(result.loadMoreError)
        val request = discovery.searchRequests.single()
        assertEquals("arrival", request.first)
        assertNull(request.second)
        assertEquals(0 to 20, request.third)
    }

    @Test
    fun `empty search response exposes success without results or suggestion`() = runTest {
        discovery.searchHandler = { _, _, _, _ ->
            searchPage()
        }
        submit("nothing")

        val result = viewModel.uiState.awaitState {
            it.result is SearchResultState.Success
        }.result as SearchResultState.Success
        assertEquals("nothing", result.query)
        assertTrue(result.items.isEmpty())
        assertTrue(result.people.isEmpty())
        assertNull(result.suggestion)
        assertFalse(result.hasMore)
    }

    @Test
    fun `load more appends deduplicated pages until end of results`() = runTest {
        discovery.searchHandler = { _, _, offset, _ ->
            when (offset) {
                0 -> searchPage(
                    items = listOf(
                        sampleMediaEntry(id = "m1", title = "One"),
                        sampleMediaEntry(id = "m1", title = "One duplicate"),
                        sampleMediaEntry(id = "m2", title = "Two")
                    ),
                    people = listOf(samplePerson(id = "p1")),
                    suggestion = "arr",
                    total = 50
                )
                20 -> searchPage(
                    items = listOf(
                        sampleMediaEntry(id = "m2", title = "Two again"),
                        sampleMediaEntry(id = "m3", title = "Three"),
                        sampleMediaEntry(id = "m3", title = "Three again")
                    ),
                    people = listOf(
                        samplePerson(id = "p1"),
                        samplePerson(id = "p2", name = "John")
                    ),
                    total = 50,
                    offset = 20
                )
                40 -> searchPage(
                    items = emptyList(),
                    people = listOf(samplePerson(id = "p3", name = "Third")),
                    total = 50,
                    offset = 40
                )
                else -> error("Unexpected offset $offset")
            }
        }
        submit("query")
        viewModel.uiState.awaitState { it.result is SearchResultState.Success }

        viewModel.loadMore()
        val second = viewModel.uiState.awaitState {
            val result = it.result as? SearchResultState.Success
            result != null && result.items.size == 3 && !result.isLoadingMore
        }.result as SearchResultState.Success
        assertEquals(listOf("m1", "m2", "m3"), second.items.map { it.id })
        assertEquals(listOf("p1", "p2"), second.people.map { it.id })
        assertEquals(40, second.nextOffset)
        assertTrue(second.hasMore)
        assertEquals("arr", second.suggestion)

        viewModel.loadMore()
        val end = viewModel.uiState.awaitState {
            val result = it.result as? SearchResultState.Success
            result != null && !result.isLoadingMore && !result.hasMore
        }.result as SearchResultState.Success
        assertEquals(listOf("m1", "m2", "m3"), end.items.map { it.id })
        assertEquals(listOf("p1", "p2", "p3"), end.people.map { it.id })
        assertEquals(60, end.nextOffset)
        assertFalse(end.hasMore)

        viewModel.loadMore()
        assertEquals(listOf(0, 20, 40), discovery.searchRequests.map { it.third.first })
        assertEquals(3, discovery.searchRequests.size)
    }

    @Test
    fun `load more failure preserves results and can be retried inline`() = runTest {
        var loadMoreCalls = 0
        discovery.searchHandler = { _, _, offset, _ ->
            if (offset == 0) {
                searchPage(
                    items = listOf(
                        sampleMediaEntry(id = "m1", title = "One"),
                        sampleMediaEntry(id = "m2", title = "Two")
                    ),
                    total = 40
                )
            } else {
                loadMoreCalls += 1
                if (loadMoreCalls == 1) throw MarinerError.Network(IOException("offline"))
                searchPage(
                    items = listOf(sampleMediaEntry(id = "m3", title = "Three")),
                    total = 40,
                    offset = 20
                )
            }
        }
        submit("query")
        viewModel.uiState.awaitState { it.result is SearchResultState.Success }

        viewModel.loadMore()
        val failed = viewModel.uiState.awaitState {
            val result = it.result as? SearchResultState.Success
            result != null && result.loadMoreError != null
        }.result as SearchResultState.Success
        assertEquals(2, failed.items.size)
        assertFalse(failed.isLoadingMore)
        assertEquals(context.getString(R.string.search_loadMoreFailed), failed.loadMoreError)

        viewModel.loadMore()
        val recovered = viewModel.uiState.awaitState {
            val result = it.result as? SearchResultState.Success
            result != null && result.items.size == 3 && result.loadMoreError == null
        }.result as SearchResultState.Success
        assertEquals(listOf(20, 20), discovery.searchRequests.map { it.third.first }.drop(1))
        assertFalse(recovered.hasMore)
    }

    @Test
    fun `single short page ends results without another request`() = runTest {
        discovery.searchHandler = { _, _, _, _ ->
            searchPage(listOf(sampleMediaEntry()))
        }
        submit("arrival")
        val result = viewModel.uiState.awaitState {
            it.result is SearchResultState.Success
        }.result as SearchResultState.Success
        assertFalse(result.hasMore)
        assertEquals(20, result.nextOffset)

        viewModel.loadMore()
        assertEquals(1, discovery.searchRequests.size)
    }

    @Test
    fun `query edit clears stale results until submitted again`() = runTest {
        discovery.searchHandler = { query, _, _, _ ->
            searchPage(listOf(sampleMediaEntry(title = query)))
        }
        submit("arrival")
        viewModel.uiState.awaitState { it.result is SearchResultState.Success }

        viewModel.onQueryChange("arriv")

        assertEquals(SearchResultState.Idle, viewModel.uiState.value.result)
        assertEquals("arriv", viewModel.uiState.value.query)
        assertEquals(1, discovery.searchRequests.size)

        viewModel.submit()
        val updated = viewModel.uiState.awaitState {
            val result = it.result as? SearchResultState.Success
            result != null && result.query == "arriv"
        }.result as SearchResultState.Success
        assertEquals("arriv", updated.query)
        assertEquals(listOf("arrival", "arriv"), discovery.searchRequests.map { it.first })
    }

    @Test
    fun `duplicate submit while the same query is loading issues one request`() = runTest {
        val gate = SearchRequestGate()
        discovery.searchHandler = { _, _, _, _ ->
            gate.pause()
            searchPage(listOf(sampleMediaEntry()))
        }
        submit("  arrival  ")
        gate.awaitStart()

        viewModel.submit()
        submit(" arrival ")
        assertEquals(SearchResultState.Loading("arrival"), viewModel.uiState.value.result)
        gate.resume()

        val loaded = viewModel.uiState.awaitState { it.result is SearchResultState.Success }
        val result = loaded.result as SearchResultState.Success
        assertEquals("arrival", result.query)
        assertEquals(1, discovery.searchRequests.size)
    }

    @Test
    fun `suggestion selection updates the query and searches`() = runTest {
        discovery.searchHandler = { query, _, _, _ ->
            searchPage(
                items = listOf(sampleMediaEntry(title = "Result for $query")),
                suggestion = if (query == "arrival") "arrivals" else null,
                total = 1
            )
        }
        submit("arrival")
        val first = viewModel.uiState.awaitState {
            it.result is SearchResultState.Success
        }.result as SearchResultState.Success
        assertEquals("arrivals", first.suggestion)

        viewModel.onSuggestionClick(" arrivals ")

        val searched = viewModel.uiState.awaitState {
            val result = it.result as? SearchResultState.Success
            result != null && result.query == "arrivals"
        }
        assertEquals("arrivals", searched.query)
        val result = searched.result as SearchResultState.Success
        assertEquals("Result for arrivals", result.items.single().title)
        assertEquals(listOf("arrival", "arrivals"), discovery.searchRequests.map { it.first })
    }

    @Test
    fun `failure maps localized error without server prose and retry repeats query`() = runTest {
        var calls = 0
        discovery.searchHandler = { _, _, _, _ ->
            calls += 1
            if (calls == 1) throw MarinerError.Server(500, "raw server prose")
            searchPage(listOf(sampleMediaEntry()))
        }
        submit("  arrival  ")

        val failed = viewModel.uiState.awaitState { it.result is SearchResultState.Error }
        val error = failed.result as SearchResultState.Error
        assertEquals("arrival", error.query)
        assertEquals(context.getString(R.string.errors_requestFailed), error.message)
        assertFalse(error.message.contains("raw server prose"))

        viewModel.retry()
        val loaded = viewModel.uiState.awaitState { it.result is SearchResultState.Success }
        val success = loaded.result as SearchResultState.Success
        assertEquals("arrival", success.query)
        assertEquals(1, success.items.size)
        assertEquals(listOf("arrival", "arrival"), discovery.searchRequests.map { it.first })
    }

    @Test
    fun `unauthorized delegates to session handling and clears search state`() = runTest {
        discovery.searchHandler = { _, _, _, _ -> throw MarinerError.Unauthorized() }
        submit("arrival")

        val cleared = viewModel.uiState.awaitState { it.query.isEmpty() }
        assertEquals(1, session.unauthorizedCalls)
        assertNull(session.session.value)
        assertEquals(SearchResultState.Idle, cleared.result)
    }

    @Test
    fun `unauthorized during load more clears retained results`() = runTest {
        discovery.searchHandler = { _, _, offset, _ ->
            if (offset == 0) {
                searchPage(
                    items = listOf(sampleMediaEntry()),
                    total = 40
                )
            } else {
                throw MarinerError.Unauthorized()
            }
        }
        submit("arrival")
        viewModel.uiState.awaitState { it.result is SearchResultState.Success }

        viewModel.loadMore()

        val cleared = viewModel.uiState.awaitState { it.query.isEmpty() }
        assertEquals(1, session.unauthorizedCalls)
        assertEquals(SearchResultState.Idle, cleared.result)
    }

    @Test
    fun `stale search response is ignored after another query is submitted`() = runTest {
        val gate = SearchRequestGate()
        discovery.searchHandler = { query, _, _, _ ->
            if (query == "old") {
                gate.pause()
                searchPage(listOf(sampleMediaEntry(title = "Old")))
            } else {
                searchPage(listOf(sampleMediaEntry(title = "New")))
            }
        }

        submit("old")
        gate.awaitStart()
        submit("new")
        viewModel.uiState.awaitState {
            val result = it.result as? SearchResultState.Success
            result != null && result.items.singleOrNull()?.title == "New"
        }
        gate.resume()

        val result = viewModel.uiState.value.result as SearchResultState.Success
        assertEquals("New", result.items.single().title)
        assertEquals("new", result.query)
    }

    @Test
    fun `stale load more response is ignored after a new query is submitted`() = runTest {
        val gate = SearchRequestGate()
        discovery.searchHandler = { query, _, offset, _ ->
            if (query == "old" && offset == 0) {
                searchPage(
                    items = listOf(sampleMediaEntry(id = "old-1", title = "Old")),
                    total = 40
                )
            } else if (query == "old") {
                gate.pause()
                searchPage(
                    items = listOf(sampleMediaEntry(id = "old-2", title = "Old More")),
                    total = 40,
                    offset = 20
                )
            } else {
                searchPage(listOf(sampleMediaEntry(id = "new-1", title = "New")))
            }
        }
        submit("old")
        viewModel.uiState.awaitState { it.result is SearchResultState.Success }

        viewModel.loadMore()
        gate.awaitStart()
        submit("new")
        viewModel.uiState.awaitState {
            val result = it.result as? SearchResultState.Success
            result != null && result.query == "new"
        }
        gate.resume()

        val result = viewModel.uiState.value.result as SearchResultState.Success
        assertEquals("new", result.query)
        assertEquals(listOf("new-1"), result.items.map { it.id })
    }

    @Test
    fun `account switch clears query and results`() = runTest {
        discovery.searchHandler = { _, _, _, _ ->
            searchPage(listOf(sampleMediaEntry()))
        }
        submit("arrival")
        viewModel.uiState.awaitState { it.result is SearchResultState.Success }

        session.sessionState.value = testSession(userId = "user-2", username = "other")

        val cleared = viewModel.uiState.awaitState {
            it.query.isEmpty() && it.result == SearchResultState.Idle
        }
        assertEquals("", cleared.query)
    }
}
