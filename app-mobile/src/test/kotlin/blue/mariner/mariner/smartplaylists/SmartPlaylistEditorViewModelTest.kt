package blue.mariner.mariner.smartplaylists

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PaginatedLibraryEntries
import blue.mariner.mariner.core.api.SearchResponse
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.DiscoveryContentMapper
import blue.mariner.mariner.discovery.FakeDiscoveryBreadthGateway
import blue.mariner.mariner.discovery.FakeDiscoveryGateway
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.GenreLabels
import blue.mariner.mariner.discovery.sampleGenre
import blue.mariner.mariner.discovery.samplePerson
import blue.mariner.mariner.discovery.sampleSmartPlaylist
import blue.mariner.mariner.discovery.testSession
import blue.mariner.mariner.error.MarinerErrorMessages
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SmartPlaylistEditorViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `new draft loads lookups and debounced live preview count`() = runEditorTest {
        val breadth = FakeDiscoveryBreadthGateway()
        breadth.genresHandler = { listOf(sampleGenre(key = "drama", name = "Drama")) }
        breadth.librariesHandler =
            { listOf(blue.mariner.mariner.core.api.MediaLibrary("lib1", "Cinema", "movie", 4)) }
        val discovery = FakeDiscoveryGateway()
        discovery.browseHandler =
            { PaginatedLibraryEntries(items = emptyList(), total = 12, offset = 0, limit = 1) }
        val viewModel = createViewModel(breadth, discovery)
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
        assertTrue(breadth.genresCalls.isNotEmpty())
        assertTrue(breadth.librariesCalls.isNotEmpty())
    }

    @Test
    fun `existing playlist loads rules sorts person names and preview`() = runEditorTest {
        val rules = Json.parseToJsonElement(
            """{"kind":"clause","field":"person","operator":"in","value":{"type":"text_list","value":["person-1"]}}"""
        )
        val breadth = FakeDiscoveryBreadthGateway()
        breadth.smartPlaylistHandler = { id ->
            sampleSmartPlaylist(
                id = id,
                name = "Starring",
                rules = rules,
                sorts = "rating_desc,unknown_asc"
            )
        }
        breadth.personHandler = { id -> samplePerson(id = id, name = "Jane Doe") }
        val discovery = FakeDiscoveryGateway()
        discovery.browseHandler = { PaginatedLibraryEntries(total = 3, offset = 0, limit = 1) }
        val viewModel = createViewModel(breadth, discovery)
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
        assertEquals(listOf("p1"), breadth.smartPlaylistCalls)
    }

    @Test
    fun `rule and sort edits update draft and coalesce preview requests`() = runEditorTest {
        val breadth = FakeDiscoveryBreadthGateway()
        val discovery = FakeDiscoveryGateway()
        discovery.browseHandler = { PaginatedLibraryEntries(total = 4, offset = 0, limit = 1) }
        val viewModel = createViewModel(breadth, discovery)
        viewModel.load(null, "Draft")
        advanceUntilIdle()
        assertEquals(1, discovery.browseRequests.size)

        val draft = viewModel.uiState.value.draft!!
        val rootId = draft.root.id
        val firstClauseId = firstClauseId(draft.root)!!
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
    fun `preview failure retry and unauthorized states are fenced`() = runEditorTest {
        val breadth = FakeDiscoveryBreadthGateway()
        val discovery = FakeDiscoveryGateway()
        var previewCalls = 0
        discovery.browseHandler = {
            previewCalls += 1
            if (previewCalls == 1) throw MarinerError.Server(500, "raw")
            PaginatedLibraryEntries(total = 6, offset = 0, limit = 1)
        }
        val viewModel = createViewModel(breadth, discovery)
        viewModel.load(null, "Draft")
        advanceUntilIdle()
        val failed = viewModel.uiState.value.preview as SmartPlaylistPreviewUi.Failed
        assertEquals(context.getString(R.string.smartPlaylists_previewFailed), failed.message)
        assertFalse(failed.message.contains("raw"))

        viewModel.retryPreview()
        advanceUntilIdle()
        assertEquals(6, (viewModel.uiState.value.preview as SmartPlaylistPreviewUi.Count).total)

        val session = FakeSessionGateway()
        val unauthorizedDiscovery = FakeDiscoveryGateway()
        unauthorizedDiscovery.browseHandler = { throw MarinerError.Unauthorized() }
        val unauthorizedModel = createViewModel(
            FakeDiscoveryBreadthGateway(),
            unauthorizedDiscovery,
            session = session
        )
        unauthorizedModel.load(null, "Draft")
        advanceUntilIdle()
        assertEquals(1, session.unauthorizedCalls)
        assertNull(session.session.value)
        assertNull(unauthorizedModel.uiState.value.draft)
    }

    @Test
    fun `person search is debounced threshold gated mapped and reports errors`() = runEditorTest {
        val breadth = FakeDiscoveryBreadthGateway()
        val discovery = FakeDiscoveryGateway()
        discovery.browseHandler = { PaginatedLibraryEntries(total = 0, offset = 0, limit = 1) }
        discovery.searchHandler = { query, _, _, _ ->
            SearchResponse(
                people = listOf(samplePerson(id = "p9", name = "Jane Doe")),
                total = 1,
                offset = 0,
                limit = 8,
                suggestion = query
            )
        }
        val viewModel = createViewModel(breadth, discovery)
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
    fun `save validates name creates and updates with preserved rules sorts and busy gating`() =
        runEditorTest {
            val breadth = FakeDiscoveryBreadthGateway()
            val signal = SmartPlaylistChangeSignal()
            val discovery = FakeDiscoveryGateway()
            discovery.browseHandler = { PaginatedLibraryEntries(total = 0, offset = 0, limit = 1) }
            val viewModel = createViewModel(breadth, discovery, signal = signal)
            viewModel.load(null, null)
            advanceUntilIdle()
            viewModel.save()
            advanceUntilIdle()
            assertTrue(breadth.saveSmartPlaylistCalls.isEmpty())

            viewModel.onNameChange("  New playlist  ")
            viewModel.save()
            assertTrue(viewModel.uiState.value.saving)
            viewModel.save()
            advanceUntilIdle()
            assertEquals(1, breadth.saveSmartPlaylistCalls.size)
            val savedCall = breadth.saveSmartPlaylistCalls.single()
            assertNull(savedCall.id)
            assertEquals("New playlist", savedCall.request.name)
            assertTrue(savedCall.request.sorts.isEmpty())
            assertNull(savedCall.request.rules)
            assertTrue(viewModel.uiState.value.saved)
            assertFalse(viewModel.uiState.value.saving)
            assertEquals(1L, signal.revision.value)

            // Updating an existing playlist preserves opaque rules and unknown sort tokens.
            val opaque = Json.parseToJsonElement("""{"kind":"future","payload":[1,2]}""")
            val opaqueGateway = FakeDiscoveryBreadthGateway()
            opaqueGateway.smartPlaylistHandler = { id ->
                sampleSmartPlaylist(
                    id = id,
                    name = "Opaque",
                    rules = opaque,
                    sorts = "mystery_sort"
                )
            }
            opaqueGateway.genresHandler = { emptyList() }
            opaqueGateway.librariesHandler = { emptyList() }
            val updateModel =
                createViewModel(opaqueGateway, FakeDiscoveryGateway(), signal = signal)
            updateModel.load("p1", "Opaque")
            advanceUntilIdle()
            updateModel.onNameChange("Renamed")
            updateModel.save()
            advanceUntilIdle()
            val updateCall = opaqueGateway.saveSmartPlaylistCalls.single()
            assertEquals("p1", updateCall.id)
            assertEquals("Renamed", updateCall.request.name)
            assertEquals(opaque, updateCall.request.rules)
            assertEquals(listOf("mystery_sort"), updateCall.request.sorts)
            assertEquals(2L, signal.revision.value)
        }

    @Test
    fun `save maps 422 invalid rules to localized message and routes unauthorized once`() =
        runEditorTest {
            val breadth = FakeDiscoveryBreadthGateway()
            breadth.createSmartPlaylistHandler = {
                throw MarinerError.Server(422, "invalid rules")
            }
            val discovery = FakeDiscoveryGateway()
            discovery.browseHandler = { PaginatedLibraryEntries(total = 0, offset = 0, limit = 1) }
            val viewModel = createViewModel(breadth, discovery)
            viewModel.load(null, "Draft")
            advanceUntilIdle()
            viewModel.save()
            advanceUntilIdle()
            val failed = viewModel.uiState.value
            assertEquals(context.getString(R.string.smartPlaylists_saveInvalid), failed.saveError)
            assertFalse(failed.saving)
            assertFalse(failed.saved)

            breadth.createSmartPlaylistHandler = { throw MarinerError.Server(500, "raw") }
            viewModel.save()
            advanceUntilIdle()
            assertEquals(
                context.getString(R.string.smartPlaylists_saveFailed),
                viewModel.uiState.value.saveError
            )

            breadth.createSmartPlaylistHandler =
                { throw MarinerError.Network(java.io.IOException("offline")) }
            viewModel.save()
            advanceUntilIdle()
            assertEquals(
                context.getString(R.string.errors_offline),
                viewModel.uiState.value.saveError
            )

            val session = FakeSessionGateway()
            breadth.createSmartPlaylistHandler = { throw MarinerError.Unauthorized() }
            val unauthorized = createViewModel(breadth, discovery, session = session)
            unauthorized.load(null, "Draft")
            advanceUntilIdle()
            unauthorized.save()
            advanceUntilIdle()
            assertEquals(1, session.unauthorizedCalls)
        }

    @Test
    fun `loading failures and account switches reset or fence editor state`() = runEditorTest {
        val breadth = FakeDiscoveryBreadthGateway()
        breadth.smartPlaylistHandler = { throw MarinerError.Server(500, "raw") }
        val discovery = FakeDiscoveryGateway()
        discovery.browseHandler = { PaginatedLibraryEntries(total = 0, offset = 0, limit = 1) }
        val viewModel = createViewModel(breadth, discovery)
        viewModel.load("p1", "Fallback")
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.loading)
        assertEquals(
            context.getString(R.string.errors_requestFailed),
            viewModel.uiState.value.loadError
        )
        assertNull(viewModel.uiState.value.draft)

        breadth.smartPlaylistHandler = { id -> sampleSmartPlaylist(id = id, name = "Loaded") }
        breadth.genresHandler = { emptyList() }
        breadth.librariesHandler = { emptyList() }
        viewModel.load("p1", "Fallback")
        advanceUntilIdle()
        assertNotNull(viewModel.uiState.value.draft)
        val session = FakeSessionGateway()
        val fresh = createViewModel(breadth, discovery, session = session)
        fresh.load(null, "Draft")
        advanceUntilIdle()
        assertNotNull(fresh.uiState.value.draft)
        session.sessionState.value = testSession(userId = "user-2", username = "other")
        advanceUntilIdle()
        assertNull(fresh.uiState.value.draft)
        assertTrue(fresh.uiState.value.loading)
        assertTrue(fresh.uiState.value.lookups.genres.isEmpty())
    }

    @Test
    fun `person search clears stale results and ignores stale failures across queries`() =
        runEditorTest {
            val breadth = FakeDiscoveryBreadthGateway()
            val discovery = FakeDiscoveryGateway()
            discovery.browseHandler = { PaginatedLibraryEntries(total = 0, offset = 0, limit = 1) }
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
            val viewModel = createViewModel(breadth, discovery)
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
    fun `saving blocks draft edits and loading another playlist cancels an in-flight save`() =
        runEditorTest {
            val breadth = FakeDiscoveryBreadthGateway()
            val discovery = FakeDiscoveryGateway()
            discovery.browseHandler = { PaginatedLibraryEntries(total = 0, offset = 0, limit = 1) }
            val gate = CompletableDeferred<Unit>()
            val started = CompletableDeferred<Unit>()
            var finished = false
            breadth.createSmartPlaylistHandler = { request ->
                started.complete(Unit)
                gate.await()
                finished = true
                sampleSmartPlaylist(id = "new", name = request.name, request = request)
            }
            val viewModel = createViewModel(breadth, discovery)
            viewModel.load(null, "Draft")
            advanceUntilIdle()
            viewModel.onNameChange("Original")
            val draftBefore = viewModel.uiState.value.draft!!
            viewModel.save()
            started.await()
            assertTrue(viewModel.uiState.value.saving)

            viewModel.onNameChange("Edited")
            viewModel.addClause(draftBefore.root.id)
            viewModel.addSort()
            assertEquals("Original", viewModel.uiState.value.name)
            assertEquals(draftBefore, viewModel.uiState.value.draft)

            gate.complete(Unit)
            advanceUntilIdle()
            assertTrue(finished)
            assertTrue(viewModel.uiState.value.saved)
            assertFalse(viewModel.uiState.value.saving)
            assertEquals("Original", breadth.saveSmartPlaylistCalls.single().request.name)

            val secondGate = CompletableDeferred<Unit>()
            val secondStarted = CompletableDeferred<Unit>()
            var secondFinished = false
            breadth.createSmartPlaylistHandler = { request ->
                secondStarted.complete(Unit)
                secondGate.await()
                secondFinished = true
                sampleSmartPlaylist(id = "cancelled", name = request.name, request = request)
            }
            val second = createViewModel(breadth, discovery)
            second.load(null, "First")
            advanceUntilIdle()
            second.onNameChange("Second")
            second.save()
            secondStarted.await()
            second.load(null, "Replacement")
            advanceUntilIdle()
            assertFalse(second.uiState.value.saving)
            assertEquals("Replacement", second.uiState.value.name)
            secondGate.complete(Unit)
            advanceUntilIdle()
            assertFalse(secondFinished)
            assertFalse(second.uiState.value.saved)
        }

    @Test
    fun `stale lookup 401 after account switch does not expire the new account`() = runEditorTest {
        val breadth = FakeDiscoveryBreadthGateway()
        val discovery = FakeDiscoveryGateway()
        discovery.browseHandler = { PaginatedLibraryEntries(total = 0, offset = 0, limit = 1) }
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        breadth.genresHandler = {
            started.complete(Unit)
            withContext(NonCancellable) { gate.await() }
            throw MarinerError.Unauthorized()
        }
        val session = FakeSessionGateway()
        val viewModel = createViewModel(breadth, discovery, session = session)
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
    fun `stale person name 401 after account switch does not expire the new account`() =
        runEditorTest {
            val rules = Json.parseToJsonElement(
                """{"kind":"clause","field":"person","operator":"in","value":{"type":"text_list","value":["person-1"]}}"""
            )
            val breadth = FakeDiscoveryBreadthGateway()
            breadth.smartPlaylistHandler = { id ->
                sampleSmartPlaylist(id = id, name = "Starring", rules = rules)
            }
            breadth.genresHandler = { emptyList() }
            breadth.librariesHandler = { emptyList() }
            val gate = CompletableDeferred<Unit>()
            val started = CompletableDeferred<Unit>()
            val finished = CompletableDeferred<Unit>()
            breadth.personHandler = {
                started.complete(Unit)
                try {
                    withContext(NonCancellable) { gate.await() }
                    throw MarinerError.Unauthorized()
                } finally {
                    finished.complete(Unit)
                }
            }
            val discovery = FakeDiscoveryGateway()
            discovery.browseHandler =
                { PaginatedLibraryEntries(total = 0, offset = 0, limit = 1) }
            val session = FakeSessionGateway()
            val viewModel = createViewModel(breadth, discovery, session = session)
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

    private fun runEditorTest(block: suspend TestScope.() -> Unit) {
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            try {
                block()
            } finally {
                Dispatchers.resetMain()
            }
        }
    }

    private fun createViewModel(
        breadth: FakeDiscoveryBreadthGateway,
        discovery: FakeDiscoveryGateway,
        session: FakeSessionGateway = FakeSessionGateway(),
        signal: SmartPlaylistChangeSignal = SmartPlaylistChangeSignal()
    ): SmartPlaylistEditorViewModel = SmartPlaylistEditorViewModel(
        breadthGateway = breadth,
        discoveryGateway = discovery,
        sessionGateway = session,
        mapper = SmartPlaylistUiMapper(
            context,
            DiscoveryContentMapper(context),
            GenreLabels(context)
        ),
        errorMessages = MarinerErrorMessages(context),
        changeSignal = signal,
        context = context
    )

    private fun firstClauseId(node: SmartPlaylistRuleNode): String? = when (val kind = node.kind) {
        is SmartPlaylistRuleNode.Kind.Clause -> node.id
        is SmartPlaylistRuleNode.Kind.Group ->
            kind.group.children.firstNotNullOfOrNull(::firstClauseId)
        is SmartPlaylistRuleNode.Kind.Opaque -> null
    }

    private fun findClause(draft: SmartPlaylistDraft, id: String): SmartPlaylistRuleClause? =
        findNode(draft.root, id)?.kind?.let { it as? SmartPlaylistRuleNode.Kind.Clause }?.clause

    private fun findNode(node: SmartPlaylistRuleNode, id: String): SmartPlaylistRuleNode? {
        if (node.id == id) return node
        val group = (node.kind as? SmartPlaylistRuleNode.Kind.Group)?.group ?: return null
        return group.children.firstNotNullOfOrNull { findNode(it, id) }
    }
}
