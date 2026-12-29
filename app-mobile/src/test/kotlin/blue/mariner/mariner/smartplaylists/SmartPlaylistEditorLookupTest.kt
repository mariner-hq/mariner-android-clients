package blue.mariner.mariner.smartplaylists

import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.SearchResponse
import blue.mariner.mariner.discovery.samplePerson
import blue.mariner.mariner.discovery.sampleSmartPlaylist
import blue.mariner.mariner.discovery.testSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class SmartPlaylistEditorLookupTest : SmartPlaylistEditorFixture() {
    @Test
    fun `late person search cannot populate a replacement draft`() = runTest {
        val gate = CompletableDeferred<Unit>()
        discovery.searchHandler = { query, _, _, _ ->
            withContext(NonCancellable) { gate.await() }
            SearchResponse(people = listOf(samplePerson()), suggestion = query)
        }
        viewModel.load(null, "First")
        viewModel.onPersonQueryChange("Jane")
        advanceUntilIdle()
        assertEquals(1, discovery.searchRequests.size)
        viewModel.load(null, "Replacement")
        gate.complete(Unit)
        advanceUntilIdle()
        val state = viewModel.uiState.value
        assertEquals("Replacement", state.name)
        assertTrue(state.lookups.personResults.isEmpty())
        assertTrue(state.lookups.personNames.isEmpty())
    }

    @Test
    fun `person search is debounced threshold gated mapped and reports errors`() = runTest {
        discovery.searchHandler = { query, _, _, _ ->
            SearchResponse(
                people = listOf(samplePerson(id = "p9", name = "Jane Doe")),
                total = 1,
                offset = 0,
                limit = 8,
                suggestion = query
            )
        }
        viewModel.load(null, "Draft")
        advanceUntilIdle()

        viewModel.onPersonQueryChange("j")
        advanceUntilIdle()
        assertTrue(discovery.searchRequests.isEmpty())
        assertTrue(viewModel.uiState.value.lookups.personResults.isEmpty())
        assertFalse(viewModel.uiState.value.lookups.searchLoading)

        viewModel.onPersonQueryChange("ja")
        assertTrue(viewModel.uiState.value.lookups.searchLoading)
        advanceUntilIdle()
        val state = viewModel.uiState.value
        assertEquals(
            listOf(SmartPlaylistChoiceUi("p9", "Jane Doe")),
            state.lookups.personResults
        )
        assertEquals("Jane Doe", state.lookups.personNames["p9"])
        assertFalse(state.lookups.searchLoading)
        val request = discovery.searchRequests.single()
        assertEquals("ja", request.first)
        assertNull(request.second)
        assertEquals(0 to 8, request.third)

        discovery.searchHandler = { _, _, _, _ -> throw MarinerError.Server(500, "raw") }
        viewModel.onPersonQueryChange("jan")
        advanceUntilIdle()
        assertEquals(
            context.getString(R.string.smartPlaylists_rulePersonSearchFailed),
            viewModel.uiState.value.lookups.searchError
        )
        assertFalse(viewModel.uiState.value.lookups.searchLoading)

        viewModel.onPersonQueryChange("")
        assertTrue(viewModel.uiState.value.lookups.personResults.isEmpty())
        assertNull(viewModel.uiState.value.lookups.searchError)
    }

    @Test
    fun `person search clears stale results and ignores stale failures across queries`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        discovery.searchHandler = { query, _, _, _ ->
            when (query) {
                "jo" -> SearchResponse(
                    people = listOf(samplePerson(id = "p1", name = "John")),
                    total = 1,
                    offset = 0,
                    limit = 8,
                    suggestion = query
                )
                "stale" -> {
                    started.complete(Unit)
                    withContext(NonCancellable) { gate.await() }
                    throw MarinerError.Server(500, "raw")
                }
                "ja" -> SearchResponse(
                    people = listOf(samplePerson(id = "p2", name = "Jane")),
                    total = 1,
                    offset = 0,
                    limit = 8,
                    suggestion = query
                )
                "err" -> throw MarinerError.Server(500, "raw")
                else -> SearchResponse(suggestion = query)
            }
        }
        viewModel.load(null, "Draft")
        advanceUntilIdle()

        viewModel.onPersonQueryChange("jo")
        advanceUntilIdle()
        assertEquals(
            listOf(SmartPlaylistChoiceUi("p1", "John")),
            viewModel.uiState.value.lookups.personResults
        )
        assertEquals("jo", viewModel.uiState.value.lookups.personResultsQuery)

        viewModel.onPersonQueryChange("stale")
        advanceUntilIdle()
        assertTrue(started.isCompleted)
        assertTrue(viewModel.uiState.value.lookups.personResults.isEmpty())
        assertTrue(viewModel.uiState.value.lookups.searchLoading)

        viewModel.onPersonQueryChange("ja")
        assertTrue(viewModel.uiState.value.lookups.personResults.isEmpty())
        advanceUntilIdle()
        assertEquals(
            listOf(SmartPlaylistChoiceUi("p2", "Jane")),
            viewModel.uiState.value.lookups.personResults
        )
        assertEquals("ja", viewModel.uiState.value.lookups.personResultsQuery)

        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(
            listOf(SmartPlaylistChoiceUi("p2", "Jane")),
            viewModel.uiState.value.lookups.personResults
        )
        assertEquals("ja", viewModel.uiState.value.lookups.personResultsQuery)
        assertNull(viewModel.uiState.value.lookups.searchError)

        viewModel.onPersonQueryChange("err")
        assertTrue(viewModel.uiState.value.lookups.personResults.isEmpty())
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.lookups.personResults.isEmpty())
        assertEquals("", viewModel.uiState.value.lookups.personResultsQuery)
        assertEquals(
            context.getString(R.string.smartPlaylists_rulePersonSearchFailed),
            viewModel.uiState.value.lookups.searchError
        )
    }

    @Test
    fun `stale lookup 401 after account switch does not expire the new account`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        gateway.genresHandler = {
            started.complete(Unit)
            withContext(NonCancellable) { gate.await() }
            throw MarinerError.Unauthorized()
        }
        viewModel.load(null, "Draft")
        advanceUntilIdle()
        started.await()
        session.sessionState.value = testSession(userId = "user-2", username = "other")
        advanceUntilIdle()
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(0, session.unauthorizedCalls)
        assertNotNull(session.sessionState.value)
        assertNull(viewModel.uiState.value.draft)
    }

    @Test
    fun `stale person name 401 after account switch does not expire the new account`() = runTest {
        val rules = personRule
        gateway.smartPlaylistHandler = { id ->
            sampleSmartPlaylist(id = id, name = "Starring", rules = rules)
        }
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        val finished = CompletableDeferred<Unit>()
        gateway.personHandler = {
            started.complete(Unit)
            try {
                withContext(NonCancellable) { gate.await() }
                throw MarinerError.Unauthorized()
            } finally {
                finished.complete(Unit)
            }
        }
        viewModel.load("p1", "Starring")
        advanceUntilIdle()
        started.await()
        session.sessionState.value = testSession(userId = "user-2", username = "other")
        advanceUntilIdle()
        gate.complete(Unit)
        finished.await()
        advanceUntilIdle()
        assertEquals(0, session.unauthorizedCalls)
        assertNotNull(session.sessionState.value)
        assertNull(viewModel.uiState.value.draft)
    }
}
