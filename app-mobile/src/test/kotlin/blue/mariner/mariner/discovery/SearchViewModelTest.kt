package blue.mariner.mariner.discovery

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.SearchResponse
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.error.MarinerErrorMessages
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SearchViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `blank query submit is ignored and clears previous results`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.searchHandler = { _, _, _, _ ->
            SearchResponse(items = listOf(sampleMediaEntry()), total = 1)
        }
        val viewModel = createViewModel(discovery)
        viewModel.onQueryChange("arrival")
        viewModel.submit()
        viewModel.uiState.awaitState { it.result is SearchResultState.Success }

        viewModel.onQueryChange("   ")
        viewModel.submit()

        val state = viewModel.uiState.value
        assertEquals(SearchResultState.Idle, state.result)
        assertEquals("   ", state.query)
        assertEquals(1, discovery.searchRequests.size)
    }

    @Test
    fun `search maps items people and suggestion from the contract`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.searchHandler = { _, _, _, _ ->
            SearchResponse(
                items = listOf(sampleMediaEntry(), sampleShowEntry()),
                people = listOf(samplePerson()),
                suggestion = "  arrival  ",
                total = 5
            )
        }
        val viewModel = createViewModel(discovery)

        viewModel.onQueryChange("  arrival  ")
        viewModel.submit()

        val loaded = viewModel.uiState.awaitState { it.result is SearchResultState.Success }
        val result = loaded.result as SearchResultState.Success
        assertEquals("  arrival  ", loaded.query)
        assertEquals(listOf("Arrival", "The Show"), result.items.map { it.title })
        assertEquals(DiscoveryEntryKind.Show, result.items[1].kind)
        assertEquals("Jane Doe", result.people.single().name)
        assertEquals(
            context.getString(R.string.search_creditCount, 4L),
            result.people.single().subtitle
        )
        assertEquals("arrival", result.suggestion)
        assertEquals(5L, result.total)
        val request = discovery.searchRequests.single()
        assertEquals("arrival", request.first)
        assertEquals(null, request.second)
        assertEquals(null to null, request.third)
    }

    @Test
    fun `empty search response exposes success with no results or suggestion`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.searchHandler = { _, _, _, _ -> SearchResponse() }
        val viewModel = createViewModel(discovery)
        viewModel.onQueryChange("nothing")
        viewModel.submit()

        val result = viewModel.uiState.awaitState {
            it.result is SearchResultState.Success
        }.result as SearchResultState.Success
        assertTrue(result.items.isEmpty())
        assertTrue(result.people.isEmpty())
        assertEquals(null, result.suggestion)
    }

    @Test
    fun `failure maps localized error without server prose and retry repeats query`() = runTest {
        val discovery = FakeDiscoveryGateway()
        var calls = 0
        discovery.searchHandler = { _, _, _, _ ->
            calls += 1
            if (calls == 1) throw MarinerError.Server(500, "raw server prose")
            SearchResponse(items = listOf(sampleMediaEntry()), total = 1)
        }
        val viewModel = createViewModel(discovery)
        viewModel.onQueryChange("  arrival  ")
        viewModel.submit()

        val failed = viewModel.uiState.awaitState { it.result is SearchResultState.Error }
        val message = (failed.result as SearchResultState.Error).message
        assertEquals(context.getString(R.string.errors_requestFailed), message)
        assertFalse(message.contains("raw server prose"))

        viewModel.retry()
        val loaded = viewModel.uiState.awaitState { it.result is SearchResultState.Success }
        assertEquals(1, (loaded.result as SearchResultState.Success).items.size)
        assertEquals(listOf("arrival", "arrival"), discovery.searchRequests.map { it.first })
    }

    @Test
    fun `unauthorized delegates to session handling and clears search state`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.searchHandler = { _, _, _, _ -> throw MarinerError.Unauthorized() }
        val session = FakeSessionGateway()
        val viewModel = createViewModel(discovery, session)
        viewModel.onQueryChange("arrival")
        viewModel.submit()

        val cleared = viewModel.uiState.awaitState { it.query.isEmpty() }
        assertEquals(1, session.unauthorizedCalls)
        assertEquals(null, session.session.value)
        assertEquals(SearchResultState.Idle, cleared.result)
    }

    @Test
    fun `stale search response is ignored after another query is submitted`() = runTest {
        val discovery = FakeDiscoveryGateway()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        discovery.searchHandler = { query, _, _, _ ->
            if (query == "old") {
                started.complete(Unit)
                release.await()
                SearchResponse(items = listOf(sampleMediaEntry(title = "Old")), total = 1)
            } else {
                SearchResponse(items = listOf(sampleMediaEntry(title = "New")), total = 1)
            }
        }
        val viewModel = createViewModel(discovery)

        viewModel.onQueryChange("old")
        viewModel.submit()
        started.await()
        viewModel.onQueryChange("new")
        viewModel.submit()
        viewModel.uiState.awaitState {
            val result = it.result as? SearchResultState.Success
            result != null && result.items.singleOrNull()?.title == "New"
        }
        release.complete(Unit)

        val result = viewModel.uiState.value.result as SearchResultState.Success
        assertEquals("New", result.items.single().title)
    }

    @Test
    fun `account switch clears query and results`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.searchHandler = { _, _, _, _ ->
            SearchResponse(items = listOf(sampleMediaEntry()), total = 1)
        }
        val session = FakeSessionGateway()
        val viewModel = createViewModel(discovery, session)
        viewModel.onQueryChange("arrival")
        viewModel.submit()
        viewModel.uiState.awaitState { it.result is SearchResultState.Success }

        session.sessionState.value = testSession(userId = "user-2", username = "other")

        val cleared = viewModel.uiState.awaitState {
            it.query.isEmpty() && it.result == SearchResultState.Idle
        }
        assertEquals("", cleared.query)
    }

    private fun createViewModel(
        discovery: FakeDiscoveryGateway,
        session: FakeSessionGateway = FakeSessionGateway()
    ): SearchViewModel = SearchViewModel(
        discoveryGateway = discovery,
        sessionGateway = session,
        contentMapper = DiscoveryContentMapper(context),
        errorMessages = MarinerErrorMessages(context)
    )
}
