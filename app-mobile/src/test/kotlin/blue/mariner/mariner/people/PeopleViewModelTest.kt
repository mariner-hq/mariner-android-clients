package blue.mariner.mariner.people

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PaginatedLibraryEntries
import blue.mariner.mariner.core.api.PaginatedPeopleResponse
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.DiscoveryBreadthMapper
import blue.mariner.mariner.discovery.DiscoveryContentMapper
import blue.mariner.mariner.discovery.DiscoveryLayout
import blue.mariner.mariner.discovery.DiscoverySortDraft
import blue.mariner.mariner.discovery.FakeDiscoveryBreadthGateway
import blue.mariner.mariner.discovery.FakeDiscoveryGateway
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.GenreLabels
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.sampleMediaEntry
import blue.mariner.mariner.discovery.samplePerson
import blue.mariner.mariner.discovery.sampleShowEntry
import blue.mariner.mariner.discovery.testSession
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.smartplaylists.SmartPlaylistRuleField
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
class PeopleViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `loads default ordered paged people and deduplicates pages`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        gateway.peopleHandler = { _, _, _, _, _ ->
            PaginatedPeopleResponse(
                people = listOf(samplePerson(id = "p1", name = "Jane Doe", creditCount = 2)),
                total = 2,
                offset = 0,
                limit = 0
            )
        }
        val viewModel = createPeopleViewModel(gateway)
        viewModel.load()
        val loaded = viewModel.uiState.awaitState {
            (it.state as? PeopleState.Loaded)?.people?.size == 1
        }
        val call = gateway.peopleCalls.single()
        assertNull(call.sort)
        assertNull(call.direction)
        assertNull(call.role)
        assertEquals(0L, call.offset)
        assertEquals(20L, call.limit)
        val person = (loaded.state as PeopleState.Loaded).people.single()
        assertEquals("Jane Doe", person.name)
        assertEquals("JD", person.initials)
        assertEquals(context.getString(R.string.people_creditCount, 2L), person.creditCountLabel)

        gateway.peopleHandler = { _, _, _, _, _ ->
            PaginatedPeopleResponse(
                people = listOf(
                    samplePerson(id = "p1", name = "Jane Doe", creditCount = 2),
                    samplePerson(id = "p2", name = "John Smith", creditCount = 1)
                ),
                total = 2,
                offset = 1,
                limit = 0
            )
        }
        viewModel.loadMore()
        val more = viewModel.uiState.awaitState {
            (it.state as? PeopleState.Loaded)?.hasMore == false
        }
        val page = more.state as PeopleState.Loaded
        assertEquals(listOf("p1", "p2"), page.people.map { it.id })
        assertEquals(2, gateway.peopleCalls.size)
        assertEquals(1L, gateway.peopleCalls.last().offset)
    }

    @Test
    fun `sort direction and role controls send only selected server params and reset paging`() =
        runTest {
            val gateway = FakeDiscoveryBreadthGateway()
            gateway.peopleHandler = { _, _, _, _, _ ->
                PaginatedPeopleResponse(
                    people = listOf(samplePerson(id = "p1")),
                    total = 2,
                    offset = 0,
                    limit = 0
                )
            }
            val viewModel = createPeopleViewModel(gateway)
            viewModel.load()
            viewModel.uiState.awaitState { it.state is PeopleState.Loaded }
            assertEquals(PeopleSortOption.Credits, viewModel.uiState.value.controls.sort)
            assertEquals(
                PeopleSortDirection.Desc,
                viewModel.uiState.value.controls.effectiveDirection
            )

            viewModel.setSort(PeopleSortOption.Name)
            viewModel.uiState.awaitState { gateway.peopleCalls.size == 2 }
            var call = gateway.peopleCalls.last()
            assertEquals(0L, call.offset)
            assertEquals("name", call.sort)
            assertNull(call.direction)
            assertNull(call.role)
            assertEquals(
                PeopleSortDirection.Asc,
                viewModel.uiState.value.controls.effectiveDirection
            )

            viewModel.setDirection(PeopleSortDirection.Desc)
            viewModel.uiState.awaitState { gateway.peopleCalls.size == 3 }
            call = gateway.peopleCalls.last()
            assertEquals("name", call.sort)
            assertEquals("desc", call.direction)

            viewModel.setDirection(PeopleSortDirection.Asc)
            viewModel.uiState.awaitState { gateway.peopleCalls.size == 4 }
            call = gateway.peopleCalls.last()
            assertEquals("name", call.sort)
            assertNull(call.direction)

            viewModel.setSort(PeopleSortOption.Recent)
            viewModel.uiState.awaitState { gateway.peopleCalls.size == 5 }
            call = gateway.peopleCalls.last()
            assertEquals("recent", call.sort)
            assertNull(call.direction)
            assertFalse(viewModel.uiState.value.controls.directionSelectable)
            viewModel.setDirection(PeopleSortDirection.Asc)
            assertEquals(5, gateway.peopleCalls.size)

            viewModel.setSort(PeopleSortOption.Credits)
            viewModel.uiState.awaitState { gateway.peopleCalls.size == 6 }
            call = gateway.peopleCalls.last()
            assertNull(call.sort)
            assertNull(call.direction)
            viewModel.setDirection(PeopleSortDirection.Asc)
            viewModel.uiState.awaitState { gateway.peopleCalls.size == 7 }
            call = gateway.peopleCalls.last()
            assertNull(call.sort)
            assertEquals("asc", call.direction)

            viewModel.onRoleInputChange(" actor, director ,, actor ")
            viewModel.applyRoles()
            viewModel.uiState.awaitState { gateway.peopleCalls.size == 8 }
            call = gateway.peopleCalls.last()
            assertEquals("actor,director", call.role)
            assertEquals(0L, call.offset)
            assertEquals("actor, director", viewModel.uiState.value.controls.roleInput)
            assertEquals(listOf("actor", "director"), viewModel.uiState.value.controls.appliedRoles)
            assertTrue(viewModel.uiState.value.controls.isFiltered)

            viewModel.clearRoles()
            viewModel.uiState.awaitState { gateway.peopleCalls.size == 9 }
            assertNull(gateway.peopleCalls.last().role)
            assertFalse(viewModel.uiState.value.controls.isFiltered)
        }

    @Test
    fun `people errors retry refresh and unauthorized stay fenced with localized 422`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        var calls = 0
        gateway.peopleHandler = { _, _, _, _, _ ->
            calls += 1
            when (calls) {
                1 -> throw MarinerError.Server(500, "raw")
                2 -> throw MarinerError.Server(422, "raw invalid sort")
                3 -> PaginatedPeopleResponse(
                    people = listOf(samplePerson(id = "p1")),
                    total = 1,
                    offset = 0,
                    limit = 0
                )
                else -> throw MarinerError.Unauthorized()
            }
        }
        val session = FakeSessionGateway()
        val viewModel = createPeopleViewModel(gateway, session)
        viewModel.load()
        val failed = viewModel.uiState.awaitState { it.state is PeopleState.Error }
        assertEquals(
            context.getString(R.string.errors_requestFailed),
            (failed.state as PeopleState.Error).message
        )
        viewModel.retry()
        val invalid = viewModel.uiState.awaitState {
            it.state is PeopleState.Error &&
                (it.state as PeopleState.Error).message == context.getString(
                    R.string.errors_invalidQuery
                )
        }
        assertFalse((invalid.state as PeopleState.Error).message.contains("raw"))
        viewModel.retry()
        viewModel.uiState.awaitState { it.state is PeopleState.Loaded }

        // Refresh failure keeps rows.
        gateway.peopleHandler = { _, _, _, _, _ -> throw MarinerError.Server(503, "raw") }
        viewModel.refresh()
        val refreshed = viewModel.uiState.awaitState {
            (it.state as? PeopleState.Loaded)?.refreshError != null
        }
        assertEquals(1, (refreshed.state as PeopleState.Loaded).people.size)

        // Account switch clears.
        session.sessionState.value = testSession(userId = "user-2", username = "other")
        viewModel.uiState.awaitState { it.state is PeopleState.Loading }
        assertEquals(PeopleState.Loading, viewModel.uiState.value.state)
    }

    @Test
    fun `stale earlier people response is ignored after controls change`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        val firstStarted = CompletableDeferred<Unit>()
        val firstGate = CompletableDeferred<Unit>()
        gateway.peopleHandler = { _, _, sort, _, _ ->
            if (sort == "name") {
                firstStarted.complete(Unit)
                firstGate.await()
                PaginatedPeopleResponse(
                    people = listOf(samplePerson(id = "stale", name = "Stale")),
                    total = 1,
                    offset = 0,
                    limit = 0
                )
            } else {
                PaginatedPeopleResponse(
                    people = listOf(samplePerson(id = "fresh", name = "Fresh")),
                    total = 1,
                    offset = 0,
                    limit = 0
                )
            }
        }
        val viewModel = createPeopleViewModel(gateway)
        viewModel.load()
        viewModel.uiState.awaitState {
            (it.state as? PeopleState.Loaded)?.people?.singleOrNull()?.id == "fresh"
        }
        viewModel.setSort(PeopleSortOption.Name)
        firstStarted.await()
        viewModel.setSort(PeopleSortOption.Recent)
        val fresh = viewModel.uiState.awaitState {
            (it.state as? PeopleState.Loaded)?.people?.singleOrNull()?.id == "fresh"
        }
        firstGate.complete(Unit)
        assertEquals("fresh", (fresh.state as PeopleState.Loaded).people.single().id)
    }

    @Test
    fun `person detail keeps credits usable with route name fallback`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        gateway.personHandler = { throw MarinerError.Server(404, "missing") }
        gateway.browseHandler = { request ->
            assertEquals("person", request.scope.kind)
            assertEquals("person-1", request.scope.id)
            PaginatedLibraryEntries(
                items = listOf(
                    sampleMediaEntry(id = "m1", title = "Arrival"),
                    sampleShowEntry(id = "s1", title = "Show")
                ),
                total = 2,
                offset = 0,
                limit = 0
            )
        }
        val viewModel = createPersonDetailViewModel(gateway)
        viewModel.load("person-1", "Jane Doe")
        val state = viewModel.uiState.awaitState {
            it.presentation == PersonDetailPresentation.Content &&
                it.credits is PersonCreditsState.Loaded &&
                (it.credits).entries.size == 2
        }
        assertEquals("Jane Doe", state.displayName)
        assertTrue(state.person is PersonRecordState.Error)
        assertTrue(state.hasUsableContent)
        assertTrue(state.standaloneErrorMessage == null)
        assertTrue(state.credits is PersonCreditsState.Loaded)
        assertEquals(listOf("title_asc"), gateway.browseCalls.single().sorts)
        assertNull(gateway.browseCalls.single().filter)
    }

    @Test
    fun `person detail standalone error only when no usable person or credits`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        val creditsGate = CompletableDeferred<Unit>()
        val creditsStarted = CompletableDeferred<Unit>()
        gateway.personHandler = { throw MarinerError.Server(404, "missing") }
        gateway.browseHandler = { _ ->
            creditsStarted.complete(Unit)
            creditsGate.await()
            PaginatedLibraryEntries(items = emptyList(), total = 0, offset = 0, limit = 0)
        }
        val viewModel = createPersonDetailViewModel(gateway)
        viewModel.load("person-1", "Route Name")
        creditsStarted.await()
        viewModel.uiState.awaitState { it.person is PersonRecordState.Error }
        assertEquals(PersonDetailPresentation.Loading, viewModel.uiState.value.presentation)
        creditsGate.complete(Unit)
        val failed = viewModel.uiState.awaitState {
            it.presentation == PersonDetailPresentation.Failed
        }
        assertEquals("Route Name", failed.displayName)
        assertFalse(failed.hasUsableContent)
        assertTrue(failed.standaloneErrorMessage != null)
    }

    @Test
    fun `person detail loads person credits retries and pages with 401 handling`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        gateway.personHandler = { id -> samplePerson(id = id, name = "Jane Doe", creditCount = 3) }
        var creditCalls = 0
        gateway.browseHandler = { request ->
            creditCalls += 1
            assertEquals("person", request.scope.kind)
            assertEquals("person-1", request.scope.id)
            when (request.offset) {
                0L -> PaginatedLibraryEntries(
                    items = listOf(sampleMediaEntry(id = "m1", title = "Arrival")),
                    total = 2,
                    offset = 0,
                    limit = 0
                )
                else -> PaginatedLibraryEntries(
                    items = listOf(sampleShowEntry(id = "s1", title = "Show")),
                    total = 2,
                    offset = 1,
                    limit = 0
                )
            }
        }
        val session = FakeSessionGateway()
        val viewModel = createPersonDetailViewModel(gateway, session)
        viewModel.load("person-1", "Fallback")
        val loaded = viewModel.uiState.awaitState {
            it.person is PersonRecordState.Loaded &&
                it.credits is PersonCreditsState.Loaded &&
                (it.credits).entries.size == 1
        }
        assertEquals("Jane Doe", loaded.displayName)
        assertEquals(
            context.getString(R.string.people_creditCount, 3L),
            (loaded.person as PersonRecordState.Loaded).person.creditCountLabel
        )
        assertTrue((loaded.credits as PersonCreditsState.Loaded).hasMore)

        viewModel.loadMoreCredits()
        val more = viewModel.uiState.awaitState {
            (it.credits as? PersonCreditsState.Loaded)?.hasMore == false
        }
        assertEquals(
            listOf("m1", "s1"),
            (more.credits as PersonCreditsState.Loaded).entries.map { it.id }
        )
        assertEquals(2, (more.credits as PersonCreditsState.Loaded).total)

        // Credits retry with an error preserves loaded person and reports credits error.
        gateway.browseHandler = { _ -> throw MarinerError.Server(500, "raw") }
        viewModel.retryCredits()
        val creditsFailed = viewModel.uiState.awaitState {
            it.credits is PersonCreditsState.Error
        }
        assertEquals(PersonDetailPresentation.Content, creditsFailed.presentation)
        assertTrue(creditsFailed.person is PersonRecordState.Loaded)

        // Person retry with 401 expires session once.
        gateway.personHandler = { throw MarinerError.Unauthorized() }
        viewModel.retryPerson()
        viewModel.uiState.awaitState { it.personId.isBlank() }
        assertEquals(1, session.unauthorizedCalls)
        assertTrue(creditCalls >= 2)
    }

    @Test
    fun `person detail fences stale responses on account switch`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        gateway.personHandler = { id ->
            started.complete(Unit)
            gate.await()
            samplePerson(id = id, name = "Stale")
        }
        gateway.browseHandler = { _ ->
            PaginatedLibraryEntries(items = listOf(sampleMediaEntry(id = "m1")))
        }
        val session = FakeSessionGateway()
        val viewModel = createPersonDetailViewModel(gateway, session)
        viewModel.load("person-1", "Route")
        started.await()
        session.sessionState.value = testSession(userId = "user-2", username = "other")
        viewModel.uiState.awaitState { it.personId.isBlank() }
        gate.complete(Unit)
        viewModel.uiState.awaitState { it.personId.isBlank() }
        assertEquals(PersonDetailPresentation.Loading, viewModel.uiState.value.presentation)
    }

    @Test
    fun `person detail credits filters sorts cursors and localized 422`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        gateway.personHandler = { id -> samplePerson(id = id, name = "Jane Doe", creditCount = 3) }
        gateway.browseHandler = { request ->
            when {
                request.filter != null -> PaginatedLibraryEntries(
                    items = emptyList(),
                    total = 0,
                    offset = 0,
                    limit = 20
                )
                request.cursor == "c1" -> PaginatedLibraryEntries(
                    items = listOf(sampleShowEntry(id = "s2", title = "Second")),
                    total = 3,
                    offset = 20,
                    limit = 20,
                    nextCursor = "c2"
                )
                else -> PaginatedLibraryEntries(
                    items = listOf(sampleMediaEntry(id = "m1", title = "Arrival")),
                    total = 3,
                    offset = 0,
                    limit = 20,
                    nextCursor = "c1"
                )
            }
        }
        val viewModel = createPersonDetailViewModel(gateway)
        viewModel.load("person-1", "Jane Doe")
        viewModel.uiState.awaitState {
            (it.credits as? PersonCreditsState.Loaded)?.nextCursor == "c1"
        }
        assertEquals(DiscoveryLayout.List, viewModel.uiState.value.query.layout)

        viewModel.loadMoreCredits()
        viewModel.uiState.awaitState {
            (it.credits as? PersonCreditsState.Loaded)?.entries?.size == 2
        }
        val moreRequest = gateway.browseCalls.last()
        assertEquals("c1", moreRequest.cursor)
        assertNull(moreRequest.offset)
        assertEquals(listOf("title_asc"), moreRequest.sorts)

        viewModel.setLayout(DiscoveryLayout.Grid)
        assertEquals(DiscoveryLayout.Grid, viewModel.uiState.value.query.layout)

        viewModel.openFilters()
        val rootId = viewModel.uiState.value.query.filter.sheetDraft!!.root.id
        viewModel.addFilterClause(rootId)
        advanceUntilIdle()
        val clauseId = viewModel.uiState.value.query.filter.sheetDraft!!
            .root.let { root ->
                (root.kind as blue.mariner.mariner.smartplaylists.SmartPlaylistRuleNode.Kind.Group)
                    .group.children.single().id
            }
        viewModel.updateFilterField(clauseId, SmartPlaylistRuleField.Title)
        viewModel.onFilterTextChange(clauseId, "Arrival")
        viewModel.applyFilter()
        val filtered = viewModel.uiState.awaitState {
            (it.credits as? PersonCreditsState.Loaded)?.entries?.isEmpty() == true
        }
        assertEquals(
            Json.parseToJsonElement(
                """{"kind":"group","conjunction":"and","children":[{"kind":"clause","field":"title","operator":"contains","value":{"type":"text","value":"Arrival"}}]}"""
            ),
            gateway.browseCalls.last().filter
        )
        assertEquals(0L, gateway.browseCalls.last().offset)
        assertNull(gateway.browseCalls.last().cursor)
        assertTrue(filtered.hasCreditFilters)
        assertEquals(DiscoveryLayout.Grid, filtered.query.layout)

        viewModel.clearFilters()
        viewModel.uiState.awaitState {
            (it.credits as? PersonCreditsState.Loaded)?.entries?.isNotEmpty() == true
        }
        assertFalse(viewModel.uiState.value.hasCreditFilters)

        viewModel.applySort(
            DiscoverySortDraft.fromTokens(listOf("rating_desc", "year_asc"), "title_asc")
        )
        val sorted = viewModel.uiState.awaitState {
            gateway.browseCalls.last().sorts == listOf("rating_desc", "year_asc")
        }
        assertEquals(
            listOf("rating_desc", "year_asc"),
            (sorted.credits as PersonCreditsState.Loaded).let { gateway.browseCalls.last().sorts }
        )

        gateway.browseHandler = { _ -> throw MarinerError.Server(422, "raw") }
        viewModel.applySort(DiscoverySortDraft.fromTokens(listOf("year_desc"), "title_asc"))
        val invalid = viewModel.uiState.awaitState { it.credits is PersonCreditsState.Error }
        assertEquals(
            context.getString(R.string.errors_invalidQuery),
            (invalid.credits as PersonCreditsState.Error).message
        )
        assertFalse((invalid.credits as PersonCreditsState.Error).message.contains("raw"))
    }

    @Test
    fun `refresh failure while load more is in flight clears loading flags`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        val loadMoreStarted = CompletableDeferred<Unit>()
        val loadMoreGate = CompletableDeferred<Unit>()
        var calls = 0
        gateway.peopleHandler = { _, _, _, _, _ ->
            calls += 1
            when {
                calls == 1 -> PaginatedPeopleResponse(
                    people = listOf(samplePerson(id = "p1")),
                    total = 3,
                    offset = 0,
                    limit = 0
                )
                calls == 2 -> {
                    loadMoreStarted.complete(Unit)
                    loadMoreGate.await()
                    PaginatedPeopleResponse()
                }
                else -> throw MarinerError.Server(500, "raw")
            }
        }
        val viewModel = createPeopleViewModel(gateway)
        viewModel.load()
        viewModel.uiState.awaitState {
            (it.state as? PeopleState.Loaded)?.hasMore == true
        }
        viewModel.loadMore()
        loadMoreStarted.await()
        assertTrue((viewModel.uiState.value.state as PeopleState.Loaded).isLoadingMore)

        viewModel.refresh()
        val failed = viewModel.uiState.awaitState {
            (it.state as? PeopleState.Loaded)?.refreshError != null
        }
        val loaded = failed.state as PeopleState.Loaded
        assertFalse(loaded.isRefreshing)
        assertFalse(loaded.isLoadingMore)
        assertNull(loaded.loadMoreError)
        assertEquals(listOf("p1"), loaded.people.map { it.id })
        loadMoreGate.complete(Unit)
    }

    @Test
    fun `person detail initial credits 422 stays failed and retry recovers`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        gateway.personHandler = { throw MarinerError.Server(404, "missing") }
        gateway.browseHandler = { request ->
            if (request.filter != null || request.sorts != listOf("title_asc")) {
                error("Expected default credits query")
            }
            throw MarinerError.Server(422, "raw invalid query")
        }
        val viewModel = createPersonDetailViewModel(gateway)
        viewModel.load("person-1", "Jane Doe")
        val failed = viewModel.uiState.awaitState {
            it.presentation == PersonDetailPresentation.Failed &&
                it.credits is PersonCreditsState.Error
        }
        assertEquals(
            context.getString(R.string.errors_invalidQuery),
            (failed.credits as PersonCreditsState.Error).message
        )
        assertFalse(failed.query.needsQueryRecovery)

        gateway.browseHandler = { request ->
            assertNull(request.filter)
            assertEquals(listOf("title_asc"), request.sorts)
            PaginatedLibraryEntries(
                items = listOf(sampleMediaEntry(id = "m1", title = "Arrival")),
                total = 1,
                offset = 0,
                limit = 20
            )
        }
        viewModel.retryCredits()
        val recovered = viewModel.uiState.awaitState {
            (it.credits as? PersonCreditsState.Loaded)?.entries?.size == 1
        }
        assertEquals(PersonDetailPresentation.Content, recovered.presentation)
    }

    @Test
    fun `person detail 422 recovery keeps query and reset restores defaults`() = runFilterTest {
        val gateway = FakeDiscoveryBreadthGateway()
        gateway.personHandler = { throw MarinerError.Server(404, "missing") }
        gateway.browseHandler = { request ->
            if (request.filter != null || request.sorts != listOf("title_asc")) {
                throw MarinerError.Server(422, "raw invalid query")
            }
            PaginatedLibraryEntries(items = emptyList(), total = 0, offset = 0, limit = 20)
        }
        val viewModel = createPersonDetailViewModel(gateway)
        viewModel.load("person-1", "Jane Doe")
        advanceUntilIdle()
        assertEquals(PersonDetailPresentation.Failed, viewModel.uiState.value.presentation)
        viewModel.openFilters()
        advanceUntilIdle()
        val rootId = viewModel.uiState.value.query.filter.sheetDraft!!.root.id
        viewModel.addFilterClause(rootId)
        advanceUntilIdle()
        val clauseId = viewModel.uiState.value.query.filter.sheetDraft!!
            .root.let { root ->
                (root.kind as blue.mariner.mariner.smartplaylists.SmartPlaylistRuleNode.Kind.Group)
                    .group.children.single().id
            }
        viewModel.updateFilterField(clauseId, SmartPlaylistRuleField.Title)
        viewModel.onFilterTextChange(clauseId, "Arrival")
        viewModel.applyFilter()
        advanceUntilIdle()
        val failed = viewModel.uiState.value
        assertTrue(failed.credits is PersonCreditsState.Error)
        assertEquals(
            context.getString(R.string.errors_invalidQuery),
            (failed.credits as PersonCreditsState.Error).message
        )
        assertTrue(failed.query.hasActiveFilters)
        assertTrue(failed.query.needsQueryRecovery)

        viewModel.applySort(
            DiscoverySortDraft.fromTokens(listOf("rating_desc"), "title_asc")
        )
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.credits is PersonCreditsState.Error)
        assertTrue(viewModel.uiState.value.query.hasNonDefaultSort)

        viewModel.resetQuery()
        advanceUntilIdle()
        val recovered = viewModel.uiState.value
        assertFalse(recovered.hasCreditFilters)
        assertEquals(listOf("title_asc"), recovered.query.sort.tokens)
        assertTrue(recovered.credits is PersonCreditsState.Loaded)
        val lastRequest = gateway.browseCalls.last()
        assertNull(lastRequest.filter)
        assertEquals(listOf("title_asc"), lastRequest.sorts)
        assertNull(lastRequest.cursor)
        assertEquals(0L, lastRequest.offset)
    }

    @Test
    fun `stale genre and library 401 after account switch do not expire the new account`() =
        runFilterTest {
            val genreSession = FakeSessionGateway()
            val genreGate = CompletableDeferred<Unit>()
            val genreStarted = CompletableDeferred<Unit>()
            val genreGateway = FakeDiscoveryBreadthGateway()
            genreGateway.personHandler = { id -> samplePerson(id = id, name = "Jane Doe") }
            genreGateway.genresHandler = {
                genreStarted.complete(Unit)
                withContext(NonCancellable) { genreGate.await() }
                throw MarinerError.Unauthorized()
            }
            val genreViewModel = createPersonDetailViewModel(genreGateway, genreSession)
            genreViewModel.load("person-1", "Jane Doe")
            advanceUntilIdle()
            genreViewModel.openFilters()
            advanceUntilIdle()
            assertTrue(genreStarted.isCompleted)
            genreGate.complete(Unit)
            genreSession.sessionState.value = testSession(userId = "user-2", username = "other")
            advanceUntilIdle()
            assertEquals(0, genreSession.unauthorizedCalls)
            assertNotNull(genreSession.sessionState.value)

            val librarySession = FakeSessionGateway()
            val libraryGate = CompletableDeferred<Unit>()
            val libraryStarted = CompletableDeferred<Unit>()
            val libraryGateway = FakeDiscoveryBreadthGateway()
            libraryGateway.personHandler = { id -> samplePerson(id = id, name = "Jane Doe") }
            libraryGateway.genresHandler = {
                listOf(
                    blue.mariner.mariner.discovery.sampleGenre(
                        id = "g1",
                        key = "drama",
                        name = "Drama"
                    )
                )
            }
            libraryGateway.librariesHandler = {
                libraryStarted.complete(Unit)
                withContext(NonCancellable) { libraryGate.await() }
                throw MarinerError.Unauthorized()
            }
            val libraryViewModel = createPersonDetailViewModel(libraryGateway, librarySession)
            libraryViewModel.load("person-1", "Jane Doe")
            advanceUntilIdle()
            libraryViewModel.openFilters()
            advanceUntilIdle()
            assertTrue(libraryStarted.isCompleted)
            libraryGate.complete(Unit)
            librarySession.sessionState.value = testSession(userId = "user-2", username = "other")
            advanceUntilIdle()
            assertEquals(0, librarySession.unauthorizedCalls)
            assertNotNull(librarySession.sessionState.value)
        }

    @Test
    fun `stale person search 401 after account switch does not expire the new account`() =
        runFilterTest {
            val discovery = FakeDiscoveryGateway()
            val gate = CompletableDeferred<Unit>()
            val started = CompletableDeferred<Unit>()
            discovery.searchHandler = { _, _, _, _ ->
                started.complete(Unit)
                withContext(NonCancellable) { gate.await() }
                throw MarinerError.Unauthorized()
            }
            val gateway = FakeDiscoveryBreadthGateway()
            gateway.personHandler = { id -> samplePerson(id = id, name = "Jane Doe") }
            val session = FakeSessionGateway()
            val viewModel = PersonDetailViewModel(
                breadthGateway = gateway,
                discoveryGateway = discovery,
                sessionGateway = session,
                mapper = mapper(),
                errorMessages = MarinerErrorMessages(context),
                context = context
            )
            viewModel.load("person-1", "Jane Doe")
            advanceUntilIdle()
            viewModel.openFilters()
            advanceUntilIdle()
            val rootId = viewModel.uiState.value.query.filter.sheetDraft!!.root.id
            viewModel.addFilterClause(rootId)
            advanceUntilIdle()
            val clauseId = viewModel.uiState.value.query.filter.sheetDraft!!
                .root.let { root ->
                    (
                        root.kind as
                            blue.mariner.mariner.smartplaylists.SmartPlaylistRuleNode.Kind.Group
                        )
                        .group.children.single().id
                }
            viewModel.updateFilterField(clauseId, SmartPlaylistRuleField.Person)
            viewModel.onPersonQueryChange("ja")
            advanceUntilIdle()
            assertTrue(started.isCompleted)
            gate.complete(Unit)
            session.sessionState.value = testSession(userId = "user-2", username = "other")
            advanceUntilIdle()
            assertEquals(0, session.unauthorizedCalls)
            assertNotNull(session.sessionState.value)
        }

    @Test
    fun `stale person name 401 after account switch does not expire the new account`() =
        runFilterTest {
            val gateway = FakeDiscoveryBreadthGateway()
            val gate = CompletableDeferred<Unit>()
            val started = CompletableDeferred<Unit>()
            gateway.browseHandler = { request ->
                PaginatedLibraryEntries(
                    items = emptyList(),
                    total = 0,
                    offset = request.offset ?: 0L,
                    limit = request.limit ?: 20L
                )
            }
            val session = FakeSessionGateway()
            val viewModel = createPersonDetailViewModel(gateway, session)
            viewModel.load("person-1", "Jane Doe")
            advanceUntilIdle()
            // Wait for the initial person record to settle before opening the sheet.
            assertTrue(viewModel.uiState.value.person is PersonRecordState.Loaded)
            gateway.personHandler = {
                started.complete(Unit)
                withContext(NonCancellable) { gate.await() }
                throw MarinerError.Unauthorized()
            }
            viewModel.openFilters()
            advanceUntilIdle()
            val rootId = viewModel.uiState.value.query.filter.sheetDraft!!.root.id
            viewModel.addFilterClause(rootId)
            advanceUntilIdle()
            val clauseId = viewModel.uiState.value.query.filter.sheetDraft!!
                .root.let { root ->
                    (
                        root.kind as
                            blue.mariner.mariner.smartplaylists.SmartPlaylistRuleNode.Kind.Group
                        )
                        .group.children.single().id
                }
            viewModel.updateFilterField(clauseId, SmartPlaylistRuleField.Person)
            viewModel.toggleFilterListValue(clauseId, "person-1")
            viewModel.applyFilter()
            advanceUntilIdle()
            assertTrue(started.isCompleted)
            gate.complete(Unit)
            session.sessionState.value = testSession(userId = "user-2", username = "other")
            advanceUntilIdle()
            assertEquals(0, session.unauthorizedCalls)
            assertNotNull(session.sessionState.value)
        }

    private fun runFilterTest(block: suspend TestScope.() -> Unit) {
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            try {
                block()
            } finally {
                Dispatchers.resetMain()
            }
        }
    }

    private fun createPeopleViewModel(
        gateway: FakeDiscoveryBreadthGateway,
        session: FakeSessionGateway = FakeSessionGateway()
    ): PeopleViewModel = PeopleViewModel(
        breadthGateway = gateway,
        sessionGateway = session,
        mapper = mapper(),
        errorMessages = MarinerErrorMessages(context),
        context = context
    )

    private fun createPersonDetailViewModel(
        gateway: FakeDiscoveryBreadthGateway,
        session: FakeSessionGateway = FakeSessionGateway()
    ): PersonDetailViewModel = PersonDetailViewModel(
        breadthGateway = gateway,
        discoveryGateway = FakeDiscoveryGateway(),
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
