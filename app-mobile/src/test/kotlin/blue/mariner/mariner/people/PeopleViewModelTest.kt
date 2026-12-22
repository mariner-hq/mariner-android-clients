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
import blue.mariner.mariner.discovery.FakeDiscoveryBreadthGateway
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.GenreLabels
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.sampleMediaEntry
import blue.mariner.mariner.discovery.samplePerson
import blue.mariner.mariner.discovery.sampleShowEntry
import blue.mariner.mariner.discovery.testSession
import blue.mariner.mariner.error.MarinerErrorMessages
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun `people errors retry refresh and unauthorized stay fenced`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        var calls = 0
        gateway.peopleHandler = { _, _, _, _, _ ->
            calls += 1
            when (calls) {
                1 -> throw MarinerError.Server(500, "raw")
                2 -> PaginatedPeopleResponse(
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
    fun `person detail keeps credits usable with route name fallback`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        gateway.personHandler = { throw MarinerError.Server(404, "missing") }
        gateway.personCreditsHandler = { _, _, _ ->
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
    }

    @Test
    fun `person detail standalone error only when no usable person or credits`() = runTest {
        val gateway = FakeDiscoveryBreadthGateway()
        val creditsGate = CompletableDeferred<Unit>()
        val creditsStarted = CompletableDeferred<Unit>()
        gateway.personHandler = { throw MarinerError.Server(404, "missing") }
        gateway.personCreditsHandler = { _, _, _ ->
            creditsStarted.complete(Unit)
            creditsGate.await()
            PaginatedLibraryEntries(items = emptyList(), total = 0, offset = 0, limit = 0)
        }
        val viewModel = createPersonDetailViewModel(gateway)
        viewModel.load("person-1", "Route Name")
        creditsStarted.await()
        viewModel.uiState.awaitState { it.person is PersonRecordState.Error }
        // Credits are still loading, so the screen waits instead of showing a premature error.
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
        gateway.personCreditsHandler = { _, offset, _ ->
            creditCalls += 1
            when (offset) {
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
        gateway.personCreditsHandler = { _, _, _ -> throw MarinerError.Server(500, "raw") }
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
        gateway.personCreditsHandler = { _, _, _ ->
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
