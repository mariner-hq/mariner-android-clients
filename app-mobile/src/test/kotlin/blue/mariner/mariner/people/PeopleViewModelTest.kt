package blue.mariner.mariner.people

import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PaginatedLibraryEntries
import blue.mariner.mariner.core.api.PaginatedPeopleResponse
import blue.mariner.mariner.discovery.BrowseState
import blue.mariner.mariner.discovery.DirectoryResponseGate
import blue.mariner.mariner.discovery.DirectoryViewModelFixture
import blue.mariner.mariner.discovery.DiscoveryLayout
import blue.mariner.mariner.discovery.DiscoverySortDraft
import blue.mariner.mariner.discovery.FakeDiscoveryBreadthGateway
import blue.mariner.mariner.discovery.FakeDiscoveryGateway
import blue.mariner.mariner.discovery.FilterListing
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.checkStaleFilterLookups
import blue.mariner.mariner.discovery.checkStalePage
import blue.mariner.mariner.discovery.checkStalePersonName
import blue.mariner.mariner.discovery.checkStalePersonSearch
import blue.mariner.mariner.discovery.runFilterTest
import blue.mariner.mariner.discovery.sampleMediaEntry
import blue.mariner.mariner.discovery.samplePerson
import blue.mariner.mariner.discovery.sampleShowEntry
import blue.mariner.mariner.discovery.testSession
import blue.mariner.mariner.session.SessionGateway
import blue.mariner.mariner.smartplaylists.SmartPlaylistRuleField
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
internal class PeopleViewModelTest : DirectoryViewModelFixture() {
    private val people by model { PeopleViewModel(gateway, session, mapper, errors, context) }

    @Test
    fun `Back retains role and pages and refresh replaces the complete visible window`() = runTest {
        var prefix = "old"
        gateway.peopleHandler = { offset, _, _, _, role ->
            assertEquals("actor", role)
            val person = samplePerson(id = "$prefix-$offset")
            PaginatedPeopleResponse(people = listOf(person, person), total = 4, limit = 2)
        }
        people.onRoleInputChange("actor")
        people.applyRoles()
        advanceUntilIdle()
        people.loadMore()
        advanceUntilIdle()
        people.load()
        advanceUntilIdle()
        assertEquals(2, gateway.peopleCalls.size)
        assertEquals("actor", people.uiState.value.controls.roleInput)
        prefix = "new"
        people.refresh()
        advanceUntilIdle()
        val loaded = people.uiState.value.state as PeopleState.Loaded
        assertEquals(listOf("new-0", "new-2"), loaded.people.map { it.id })
        assertEquals(listOf(0L, 2L, 0L, 2L), gateway.peopleCalls.map { it.offset })
    }

    @Test
    fun `same-user login drops a late first page and resets sort and role input`() = runTest {
        val gate = DirectoryResponseGate()
        gateway.peopleHandler = { _, _, _, _, _ ->
            gate.pause()
            PaginatedPeopleResponse(people = listOf(samplePerson(id = "old")))
        }
        people.setSort(PeopleSortOption.Name)
        gate.awaitStart()
        people.onRoleInputChange("director")
        session.relogin()
        gate.resume()
        assertEquals(PeopleUiState(), people.uiState.value)
        assertEquals(1, gateway.peopleCalls.size)
    }

    @Test
    fun `same-user login ignores late append expiry and can reload the first page`() = runTest {
        val gate = DirectoryResponseGate()
        gateway.peopleHandler = { offset, _, _, _, _ ->
            if (offset != 0L) {
                gate.pause()
                throw MarinerError.Unauthorized()
            }
            PaginatedPeopleResponse(
                people = listOf(samplePerson(id = "first")),
                total = 25,
                limit = 20
            )
        }
        people.load()
        people.loadMore()
        gate.awaitStart()
        people.loadMore()
        session.relogin()
        gate.resume()
        assertEquals(0, session.unauthorizedCalls)
        assertEquals(PeopleUiState(), people.uiState.value)
        people.load()
        assertEquals(listOf(0L, 20L, 0L), gateway.peopleCalls.map { it.offset })
        assertTrue(people.uiState.value.state is PeopleState.Loaded)
    }

    @Test
    fun `draft edits preserve the active append and 422 retry offset`() = runTest {
        val gate = DirectoryResponseGate()
        gateway.peopleHandler = { offset, _, _, _, _ ->
            when (gateway.peopleCalls.size) {
                1 -> PaginatedPeopleResponse(people = listOf(samplePerson(id = "p1")), total = 2)
                2 -> {
                    gate.pause()
                    throw MarinerError.Server(422, "raw")
                }
                else -> PaginatedPeopleResponse(
                    people = listOf(samplePerson(id = "p2")),
                    total = 2,
                    offset = requireNotNull(offset)
                )
            }
        }
        people.onRoleInputChange("actor")
        people.applyRoles()
        people.loadMore()
        gate.awaitStart()
        people.onRoleInputChange("director")
        gate.resume()
        val failed = people.uiState.value.state as PeopleState.Loaded
        assertEquals(context.getString(R.string.errors_invalidQuery), failed.loadMoreError)
        assertEquals(1, failed.nextOffset)
        assertFalse(failed.isLoadingMore)
        people.loadMore()
        val loaded = people.uiState.value.state as PeopleState.Loaded
        assertEquals(listOf("p1", "p2"), loaded.people.map { it.id })
        assertNull(loaded.loadMoreError)
        assertEquals("director", people.uiState.value.controls.roleInput)
        assertEquals(listOf(0L, 1L, 1L), gateway.peopleCalls.map { it.offset })
        assertTrue(gateway.peopleCalls.all { it.role == "actor" })
    }

    @Test
    fun `current people expiry clears controls and suppresses signed out requests`() = runTest {
        gateway.peopleHandler = { _, _, _, _, _ -> throw MarinerError.Unauthorized() }
        people.setSort(PeopleSortOption.Name)
        people.retry()
        assertEquals(1, session.unauthorizedCalls)
        assertEquals(1, gateway.peopleCalls.size)
        assertEquals(PeopleUiState(), people.uiState.value)
    }

    @Test
    fun `loads default ordered paged people and deduplicates pages`() = runTest {
        gateway.peopleHandler = { _, _, _, _, _ ->
            PaginatedPeopleResponse(
                people = listOf(samplePerson(id = "p1", name = "Jane Doe", creditCount = 2)),
                total = 2,
                offset = 0,
                limit = 0
            )
        }
        people.load()
        val loaded = people.uiState.awaitState {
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
        people.loadMore()
        val more = people.uiState.awaitState {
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
            gateway.peopleHandler = { _, _, _, _, _ ->
                PaginatedPeopleResponse(
                    people = listOf(samplePerson(id = "p1")),
                    total = 2,
                    offset = 0,
                    limit = 0
                )
            }
            people.load()
            people.uiState.awaitState { it.state is PeopleState.Loaded }
            assertEquals(PeopleSortOption.Credits, people.uiState.value.controls.sort)
            assertEquals(
                PeopleSortDirection.Desc,
                people.uiState.value.controls.effectiveDirection
            )

            people.setSort(PeopleSortOption.Name)
            people.uiState.awaitState { gateway.peopleCalls.size == 2 }
            var call = gateway.peopleCalls.last()
            assertEquals(0L, call.offset)
            assertEquals("name", call.sort)
            assertNull(call.direction)
            assertNull(call.role)
            assertEquals(
                PeopleSortDirection.Asc,
                people.uiState.value.controls.effectiveDirection
            )

            people.setDirection(PeopleSortDirection.Desc)
            people.uiState.awaitState { gateway.peopleCalls.size == 3 }
            call = gateway.peopleCalls.last()
            assertEquals("name", call.sort)
            assertEquals("desc", call.direction)

            people.setDirection(PeopleSortDirection.Asc)
            people.uiState.awaitState { gateway.peopleCalls.size == 4 }
            call = gateway.peopleCalls.last()
            assertEquals("name", call.sort)
            assertNull(call.direction)

            people.setSort(PeopleSortOption.Recent)
            people.uiState.awaitState { gateway.peopleCalls.size == 5 }
            call = gateway.peopleCalls.last()
            assertEquals("recent", call.sort)
            assertNull(call.direction)
            assertFalse(people.uiState.value.controls.directionSelectable)
            people.setDirection(PeopleSortDirection.Asc)
            assertEquals(5, gateway.peopleCalls.size)

            people.setSort(PeopleSortOption.Credits)
            people.uiState.awaitState { gateway.peopleCalls.size == 6 }
            call = gateway.peopleCalls.last()
            assertNull(call.sort)
            assertNull(call.direction)
            people.setDirection(PeopleSortDirection.Asc)
            people.uiState.awaitState { gateway.peopleCalls.size == 7 }
            call = gateway.peopleCalls.last()
            assertNull(call.sort)
            assertEquals("asc", call.direction)

            people.onRoleInputChange(" actor, director ,, actor ")
            people.applyRoles()
            people.uiState.awaitState { gateway.peopleCalls.size == 8 }
            call = gateway.peopleCalls.last()
            assertEquals("actor,director", call.role)
            assertEquals(0L, call.offset)
            assertEquals("actor, director", people.uiState.value.controls.roleInput)
            assertEquals(listOf("actor", "director"), people.uiState.value.controls.appliedRoles)
            assertTrue(people.uiState.value.controls.isFiltered)

            people.clearRoles()
            people.uiState.awaitState { gateway.peopleCalls.size == 9 }
            assertNull(gateway.peopleCalls.last().role)
            assertFalse(people.uiState.value.controls.isFiltered)
        }

    @Test
    fun `people errors retry refresh and account switch preserve localized 422`() = runTest {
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
        people.load()
        val failed = people.uiState.awaitState { it.state is PeopleState.Error }
        assertEquals(
            context.getString(R.string.errors_requestFailed),
            (failed.state as PeopleState.Error).message
        )
        people.retry()
        val invalid = people.uiState.awaitState {
            it.state is PeopleState.Error &&
                it.state.message == context.getString(
                    R.string.errors_invalidQuery
                )
        }
        assertFalse((invalid.state as PeopleState.Error).message.contains("raw"))
        people.retry()
        people.uiState.awaitState { it.state is PeopleState.Loaded }

        // Refresh failure keeps rows.
        gateway.peopleHandler = { _, _, _, _, _ -> throw MarinerError.Server(503, "raw") }
        people.refresh()
        val refreshed = people.uiState.awaitState {
            (it.state as? PeopleState.Loaded)?.refreshError != null
        }
        assertEquals(1, (refreshed.state as PeopleState.Loaded).people.size)

        // Account switch clears.
        session.sessionState.value = testSession(userId = "user-2", username = "other")
        people.uiState.awaitState { it.state is PeopleState.Loading }
        assertEquals(PeopleState.Loading, people.uiState.value.state)
    }

    @Test
    fun `stale earlier people response is ignored after controls change`() = runTest {
        val firstGate = DirectoryResponseGate()
        gateway.peopleHandler = { _, _, sort, _, _ ->
            if (sort == "name") {
                firstGate.pause()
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
        people.load()
        people.uiState.awaitState {
            (it.state as? PeopleState.Loaded)?.people?.singleOrNull()?.id == "fresh"
        }
        people.setSort(PeopleSortOption.Name)
        firstGate.awaitStart()
        people.setSort(PeopleSortOption.Recent)
        val fresh = people.uiState.awaitState {
            (it.state as? PeopleState.Loaded)?.people?.singleOrNull()?.id == "fresh"
        }
        firstGate.resume()
        assertEquals(fresh, people.uiState.value)
        assertEquals("fresh", (fresh.state as PeopleState.Loaded).people.single().id)
    }

    @Test
    fun `person detail keeps credits usable with route name fallback`() = runTest {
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
                it.credits is BrowseState.Loaded &&
                (it.credits).entries.size == 2
        }
        assertEquals("Jane Doe", state.displayName)
        assertTrue(state.person is PersonRecordState.Error)
        assertTrue(state.hasUsableContent)
        assertTrue(state.standaloneErrorMessage == null)
        assertTrue(state.credits is BrowseState.Loaded)
        assertEquals(listOf("title_asc"), gateway.browseCalls.single().sorts)
        assertNull(gateway.browseCalls.single().filter)
    }

    @Test
    fun `person detail standalone error only when no usable person or credits`() = runTest {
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
        val viewModel = createPersonDetailViewModel(gateway, session)
        viewModel.load("person-1", "Fallback")
        val loaded = viewModel.uiState.awaitState {
            it.person is PersonRecordState.Loaded &&
                it.credits is BrowseState.Loaded &&
                (it.credits).entries.size == 1
        }
        assertEquals("Jane Doe", loaded.displayName)
        assertEquals(
            context.getString(R.string.people_creditCount, 3L),
            (loaded.person as PersonRecordState.Loaded).person.creditCountLabel
        )
        assertTrue((loaded.credits as BrowseState.Loaded).hasMore)

        viewModel.loadMoreCredits()
        val more = viewModel.uiState.awaitState {
            (it.credits as? BrowseState.Loaded)?.hasMore == false
        }
        assertEquals(
            listOf("m1", "s1"),
            (more.credits as BrowseState.Loaded).entries.map { it.id }
        )
        assertEquals(2, more.credits.total)

        // Credits retry with an error preserves loaded person and reports credits error.
        gateway.browseHandler = { _ -> throw MarinerError.Server(500, "raw") }
        viewModel.retryCredits()
        val creditsFailed = viewModel.uiState.awaitState {
            it.credits is BrowseState.Error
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
            (it.credits as? BrowseState.Loaded)?.nextCursor == "c1"
        }
        assertEquals(DiscoveryLayout.List, viewModel.uiState.value.query.layout)

        viewModel.loadMoreCredits()
        viewModel.uiState.awaitState {
            (it.credits as? BrowseState.Loaded)?.entries?.size == 2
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
            (it.credits as? BrowseState.Loaded)?.entries?.isEmpty() == true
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
            (it.credits as? BrowseState.Loaded)?.entries?.isNotEmpty() == true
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
            (sorted.credits as BrowseState.Loaded).let { gateway.browseCalls.last().sorts }
        )

        gateway.browseHandler = { _ -> throw MarinerError.Server(422, "raw") }
        viewModel.applySort(DiscoverySortDraft.fromTokens(listOf("year_desc"), "title_asc"))
        val invalid = viewModel.uiState.awaitState { it.credits is BrowseState.Error }
        assertEquals(
            context.getString(R.string.errors_invalidQuery),
            (invalid.credits as BrowseState.Error).message
        )
        assertFalse(invalid.credits.message.contains("raw"))
    }

    @Test
    fun `refresh failure while load more is in flight clears loading flags`() = runTest {
        val loadMoreGate = DirectoryResponseGate()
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
                    loadMoreGate.pause()
                    PaginatedPeopleResponse()
                }
                else -> throw MarinerError.Server(500, "raw")
            }
        }
        people.load()
        people.uiState.awaitState {
            (it.state as? PeopleState.Loaded)?.hasMore == true
        }
        people.loadMore()
        loadMoreGate.awaitStart()
        assertTrue((people.uiState.value.state as PeopleState.Loaded).isLoadingMore)

        people.refresh()
        val failed = people.uiState.awaitState {
            (it.state as? PeopleState.Loaded)?.refreshError != null
        }
        val loaded = failed.state as PeopleState.Loaded
        assertFalse(loaded.isRefreshing)
        assertFalse(loaded.isLoadingMore)
        assertNull(loaded.loadMoreError)
        assertEquals(listOf("p1"), loaded.people.map { it.id })
        loadMoreGate.resume()
        assertEquals(failed, people.uiState.value)
    }

    @Test
    fun `person detail initial credits 422 stays failed and retry recovers`() = runTest {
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
                it.credits is BrowseState.Error
        }
        assertEquals(
            context.getString(R.string.errors_invalidQuery),
            (failed.credits as BrowseState.Error).message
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
            (it.credits as? BrowseState.Loaded)?.entries?.size == 1
        }
        assertEquals(PersonDetailPresentation.Content, recovered.presentation)
    }

    @Test
    fun `person detail 422 recovery keeps query and reset restores defaults`() = runFilterTest {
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
        assertTrue(failed.credits is BrowseState.Error)
        assertEquals(
            context.getString(R.string.errors_invalidQuery),
            (failed.credits as BrowseState.Error).message
        )
        assertTrue(failed.query.hasActiveFilters)
        assertTrue(failed.query.needsQueryRecovery)

        viewModel.applySort(
            DiscoverySortDraft.fromTokens(listOf("rating_desc"), "title_asc")
        )
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.credits is BrowseState.Error)
        assertTrue(viewModel.uiState.value.query.hasNonDefaultSort)

        viewModel.resetQuery()
        advanceUntilIdle()
        val recovered = viewModel.uiState.value
        assertFalse(recovered.hasCreditFilters)
        assertEquals(listOf("title_asc"), recovered.query.sort.tokens)
        assertTrue(recovered.credits is BrowseState.Loaded)
        val lastRequest = gateway.browseCalls.last()
        assertNull(lastRequest.filter)
        assertEquals(listOf("title_asc"), lastRequest.sorts)
        assertNull(lastRequest.cursor)
        assertEquals(0L, lastRequest.offset)
    }

    @Test
    fun `stale genre and library 401 after account switch do not expire the new account`() =
        checkStaleFilterLookups(listing)

    @Test
    fun `stale person search 401 after account switch does not expire the new account`() =
        checkStalePersonSearch(listing)

    @Test
    fun `stale person name 401 after account switch does not expire the new account`() =
        checkStalePersonName(listing)

    @Test
    fun `late first page 401 cannot expire a replacement account`() = checkStalePage(listing)

    @Test
    fun `late credits 401 cannot expire a same-user login`() =
        checkStalePage(listing, sameUser = true)

    @Test
    fun `same-user login drops the old person record and reloads the same route`() = runFilterTest {
        val gate = CompletableDeferred<Unit>()
        gateway.personHandler = {
            withContext(NonCancellable) { gate.await() }
            throw MarinerError.Unauthorized()
        }
        val model = createPersonDetailViewModel(gateway, session)
        model.load("p1", "Jane")
        advanceUntilIdle()
        assertTrue(model.uiState.value.credits is BrowseState.Loaded)
        session.relogin()
        advanceUntilIdle()
        assertEquals("", model.uiState.value.personId)
        gateway.personHandler = { samplePerson(id = it) }
        model.load("p1", "Jane")
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("p1", "p1"), gateway.personCalls)
        assertTrue(model.uiState.value.person is PersonRecordState.Loaded)
        assertEquals(0, session.unauthorizedCalls)
    }

    private val listing = FilterListing { discovery, breadth, session ->
        createPersonDetailViewModel(breadth, session, discovery).apply {
            load("person-1", "Jane Doe")
            advanceUntilIdle()
            assertTrue(uiState.value.person is PersonRecordState.Loaded)
        }
    }

    private fun createPersonDetailViewModel(
        gateway: FakeDiscoveryBreadthGateway,
        session: SessionGateway = this.session,
        discovery: FakeDiscoveryGateway = FakeDiscoveryGateway()
    ): PersonDetailViewModel = PersonDetailViewModel(
        breadthGateway = gateway,
        discoveryGateway = discovery,
        sessionGateway = session,
        mapper = mapper,
        errorMessages = errors,
        context = context
    )
}
