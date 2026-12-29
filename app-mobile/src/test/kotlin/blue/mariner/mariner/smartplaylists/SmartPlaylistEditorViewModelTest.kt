package blue.mariner.mariner.smartplaylists

import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.discovery.sampleGenre
import blue.mariner.mariner.discovery.samplePerson
import blue.mariner.mariner.discovery.sampleSmartPlaylist
import blue.mariner.mariner.discovery.testSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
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
internal class SmartPlaylistEditorViewModelTest : SmartPlaylistEditorFixture() {
    @Test
    fun `late preview 401 after same-user login cannot expire the replacement draft`() = runTest {
        val gate = CompletableDeferred<Unit>()
        discovery.browseHandler = {
            withContext(NonCancellable) { gate.await() }
            throw MarinerError.Unauthorized()
        }
        viewModel.load(null, "Draft")
        advanceUntilIdle()
        assertEquals(1, discovery.browseRequests.size)
        session.relogin()
        runCurrent()
        discovery.browseHandler = { previewPage(23) }
        viewModel.load(null, "Draft")
        advanceUntilIdle()
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(0, session.unauthorizedCalls)
        assertEquals(2, discovery.browseRequests.size)
        assertEquals(SmartPlaylistPreviewUi.Count(23), viewModel.uiState.value.preview)
    }

    @Test
    fun `superseded preview cannot expire the session during the next debounce`() = runTest {
        val gate = CompletableDeferred<Unit>()
        discovery.browseHandler = {
            withContext(NonCancellable) { gate.await() }
            throw MarinerError.Unauthorized()
        }
        viewModel.load(null, "Draft")
        advanceUntilIdle()
        assertEquals(1, discovery.browseRequests.size)
        viewModel.addSort()
        discovery.browseHandler = { previewPage(17) }
        gate.complete(Unit)
        runCurrent()
        assertEquals(0, session.unauthorizedCalls)
        assertEquals(1, discovery.browseRequests.size)
        advanceUntilIdle()
        assertEquals(SmartPlaylistPreviewUi.Count(17), viewModel.uiState.value.preview)
        assertEquals(viewModel.uiState.value.draft?.sorts, discovery.browseRequests.last().sorts)
    }

    @Test
    fun `new draft loads lookups and debounced live preview count`() = runTest {
        gateway.genresHandler = { listOf(sampleGenre(key = "drama", name = "Drama")) }
        gateway.librariesHandler =
            { listOf(blue.mariner.mariner.core.api.MediaLibrary("lib1", "Cinema", "movie", 4)) }
        discovery.browseHandler = { previewPage(12) }
        viewModel.load(null, "Fallback")
        val state = viewModel.uiState.value
        assertEquals(null, state.playlistId)
        assertEquals("Fallback", state.name)
        assertNotNull(state.draft)
        assertFalse(state.loading)
        assertEquals(SmartPlaylistPreviewUi.Idle, state.preview)
        advanceUntilIdle()
        val ready = viewModel.uiState.value
        assertTrue(ready.lookups.genres.isNotEmpty())
        assertEquals(context.getString(R.string.genres_drama), ready.lookups.genres.single().label)
        assertEquals(SmartPlaylistChoiceUi("lib1", "Cinema"), ready.lookups.libraries.single())
        assertFalse(ready.lookups.genresLoading)
        assertFalse(ready.lookups.librariesLoading)
        val preview = ready.preview as SmartPlaylistPreviewUi.Count
        assertEquals(12, preview.total)
        val request = discovery.browseRequests.single()
        assertEquals("all", request.scope.kind)
        assertEquals(0L, request.offset)
        assertEquals(1L, request.limit)
        assertNull(request.filter)
        assertTrue(request.sorts.isNullOrEmpty())
        assertTrue(gateway.genresCalls.isNotEmpty())
        assertTrue(gateway.librariesCalls.isNotEmpty())
    }

    @Test
    fun `existing playlist loads rules sorts person names and preview`() = runTest {
        val rules = personRule
        gateway.smartPlaylistHandler = { id ->
            sampleSmartPlaylist(
                id = id,
                name = "Starring",
                rules = rules,
                sorts = "rating_desc,unknown_asc"
            )
        }
        gateway.personHandler = { id -> samplePerson(id = id, name = "Jane Doe") }
        discovery.browseHandler = { previewPage(3) }
        viewModel.load("p1", "Fallback")
        val loading = viewModel.uiState.value
        assertTrue(loading.loading)
        advanceUntilIdle()
        val state = viewModel.uiState.value
        assertFalse(state.loading)
        assertNull(state.loadError)
        assertEquals("Starring", state.name)
        assertEquals(listOf("rating_desc", "unknown_asc"), state.draft?.sorts)
        assertEquals(rules, state.draft?.requestRules())
        assertEquals(mapOf("person-1" to "Jane Doe"), state.lookups.personNames)
        assertEquals(3, (state.preview as SmartPlaylistPreviewUi.Count).total)
        val request = discovery.browseRequests.single()
        assertEquals(state.draft?.previewRules, request.filter)
        assertTrue(request.filter.toString().contains("person-1"))
        assertEquals(listOf("rating_desc", "unknown_asc"), request.sorts)
        assertEquals(listOf("p1"), gateway.smartPlaylistCalls)
    }

    @Test
    fun `rule and sort edits update draft and coalesce preview requests`() = runTest {
        discovery.browseHandler = { previewPage(4) }
        viewModel.load(null, "Draft")
        advanceUntilIdle()
        assertEquals(1, discovery.browseRequests.size)

        val draft = viewModel.uiState.value.draft!!
        val rootId = draft.root.id
        val firstClauseId = findFirstClauseId(draft.root)!!
        viewModel.addClause(rootId)
        viewModel.updateClauseField(firstClauseId, SmartPlaylistRuleField.Title)
        viewModel.onTextValueChange(firstClauseId, "Dune")
        viewModel.addGroup(rootId)
        val withAdded = viewModel.uiState.value.draft!!
        val groups = (withAdded.root.kind as SmartPlaylistRuleNode.Kind.Group).group.children
            .filter { it.kind is SmartPlaylistRuleNode.Kind.Group }
        assertTrue(groups.isNotEmpty())
        viewModel.setConjunction(rootId, SmartPlaylistConjunction.Or)
        viewModel.addSort()
        val sortRow = viewModel.uiState.value.draft!!.sortRows.last()
        viewModel.updateSortField(sortRow.id, SmartPlaylistSortField.Rating)
        viewModel.toggleSortDirection(sortRow.id)
        viewModel.removeSort(viewModel.uiState.value.draft!!.sortRows.last().id)

        val edited = viewModel.uiState.value.draft!!
        val compiled = edited.compiledRules.toString()
        assertTrue(compiled.contains("Dune"))
        assertTrue(compiled.contains("\"or\""))
        assertTrue(edited.sortRows.isEmpty())
        assertTrue(edited.sorts.isEmpty())

        // Multiple quick edits canceled superseded previews; only one new request ran.
        advanceUntilIdle()
        assertEquals(2, discovery.browseRequests.size)
        val request = discovery.browseRequests.last()
        assertEquals(edited.previewRules, request.filter)
        assertEquals(edited.sorts, request.sorts)
        assertEquals(4, (viewModel.uiState.value.preview as SmartPlaylistPreviewUi.Count).total)

        // Nested group removal, operator and value controls.
        val nestedGroup = edited.rootGroup!!.let { root ->
            (root.kind as SmartPlaylistRuleNode.Kind.Group).group.children
                .last { it.kind is SmartPlaylistRuleNode.Kind.Group }
        }
        viewModel.removeNode(nestedGroup.id)
        assertFalse(viewModel.uiState.value.draft!!.root.toString().contains(nestedGroup.id))
        viewModel.updateClauseField(firstClauseId, SmartPlaylistRuleField.Genre)
        viewModel.updateClauseOperator(firstClauseId, SmartPlaylistFilterOperator.NotIn)
        viewModel.toggleListValue(firstClauseId, "g1")
        val updatedClause = findClause(viewModel.uiState.value.draft!!, firstClauseId)!!
        assertEquals(SmartPlaylistFilterOperator.NotIn, updatedClause.filterOperator)
        assertEquals(
            SmartPlaylistRuleValue.TextList(listOf("g1")),
            updatedClause.value
        )
        viewModel.updateClauseField(firstClauseId, SmartPlaylistRuleField.Rating)
        viewModel.onNumberValueChange(firstClauseId, "8.5")
        assertEquals(
            SmartPlaylistRuleValue.Float(8.5),
            findClause(viewModel.uiState.value.draft!!, firstClauseId)!!.value
        )
        viewModel.updateClauseField(firstClauseId, SmartPlaylistRuleField.Watched)
        viewModel.onBoolValueChange(firstClauseId, true)
        assertEquals(
            SmartPlaylistRuleValue.Bool(true),
            findClause(viewModel.uiState.value.draft!!, firstClauseId)!!.value
        )
        viewModel.updateClauseField(firstClauseId, SmartPlaylistRuleField.ProviderScore)
        viewModel.updateProvider(firstClauseId, "tvdb")
        assertEquals(
            SmartPlaylistProviderScore("tvdb", "popularity", null),
            (
                findClause(viewModel.uiState.value.draft!!, firstClauseId)!!.value as
                    SmartPlaylistRuleValue.ProviderScore
                ).score
        )
        viewModel.updateMetric(firstClauseId, "popularity")
        viewModel.onProviderThresholdChange(firstClauseId, "75")
        assertEquals(
            SmartPlaylistProviderScore("tvdb", "popularity", 75.0),
            (
                findClause(viewModel.uiState.value.draft!!, firstClauseId)!!.value as
                    SmartPlaylistRuleValue.ProviderScore
                ).score
        )
        advanceUntilIdle()
        assertEquals(3, discovery.browseRequests.size)
    }

    @Test
    fun `preview failure exposes a localized retry`() = runTest {
        var previewCalls = 0
        discovery.browseHandler = {
            previewCalls += 1
            if (previewCalls == 1) throw MarinerError.Server(500, "raw")
            previewPage(6)
        }
        viewModel.load(null, "Draft")
        advanceUntilIdle()
        val failed = viewModel.uiState.value.preview as SmartPlaylistPreviewUi.Failed
        assertEquals(context.getString(R.string.smartPlaylists_previewFailed), failed.message)
        assertFalse(failed.message.contains("raw"))

        viewModel.retryPreview()
        advanceUntilIdle()
        assertEquals(6, (viewModel.uiState.value.preview as SmartPlaylistPreviewUi.Count).total)
    }

    @Test
    fun `unauthorized preview expires the editor session`() = runTest {
        discovery.browseHandler = { throw MarinerError.Unauthorized() }
        viewModel.load(null, "Draft")
        advanceUntilIdle()
        assertEquals(1, session.unauthorizedCalls)
        assertNull(session.session.value)
        assertNull(viewModel.uiState.value.draft)
    }

    @Test
    fun `loading failures and account switches reset or fence editor state`() = runTest {
        gateway.smartPlaylistHandler = { throw MarinerError.Server(500, "raw") }
        viewModel.load("p1", "Fallback")
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.loading)
        assertEquals(
            context.getString(R.string.errors_requestFailed),
            viewModel.uiState.value.loadError
        )
        assertNull(viewModel.uiState.value.draft)

        gateway.smartPlaylistHandler = { id -> sampleSmartPlaylist(id = id, name = "Loaded") }
        viewModel.load("p1", "Fallback")
        advanceUntilIdle()
        assertNotNull(viewModel.uiState.value.draft)
        viewModel.load(null, "Draft")
        advanceUntilIdle()
        assertNotNull(viewModel.uiState.value.draft)
        session.sessionState.value = testSession(userId = "user-2", username = "other")
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.draft)
        assertTrue(viewModel.uiState.value.loading)
        assertTrue(viewModel.uiState.value.lookups.genres.isEmpty())
    }
}
