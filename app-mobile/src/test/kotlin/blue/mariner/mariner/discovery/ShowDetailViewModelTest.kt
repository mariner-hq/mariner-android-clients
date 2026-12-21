package blue.mariner.mariner.discovery

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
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
class ShowDetailViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `loads show detail with metadata sorted seasons and credits`() = runTest {
        val discovery = FakeDiscoveryGateway()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        discovery.showHandler = {
            started.complete(Unit)
            release.await()
            sampleShowDetail(it)
        }
        val viewModel = createViewModel(discovery)
        assertEquals(ShowDetailState.Loading, viewModel.uiState.value.state)

        viewModel.load("show-1")
        started.await()
        assertEquals(ShowDetailState.Loading, viewModel.uiState.value.state)
        release.complete(Unit)

        val loaded = viewModel.uiState.awaitState { it.state is ShowDetailState.Loaded }
        val detail = (loaded.state as ShowDetailState.Loaded).detail
        assertEquals("The Show", detail.title)
        assertEquals("A long running series.", detail.overview)
        assertEquals(listOf("season-1", "season-2"), detail.seasons.map { it.id })
        assertEquals(context.getString(R.string.detail_seasonNumber, 1L), detail.seasons[0].title)
        assertEquals("Second Season", detail.seasons[1].title)
        assertEquals("Season 2, 2022", detail.seasons[1].subtitle)
        val metadata = detail.metadata.associate { it.label to it.value }
        assertEquals("TV-14", metadata[context.getString(R.string.detail_contentRating)])
        assertEquals("Mariner Channel", metadata[context.getString(R.string.detail_network)])
        assertEquals("8.2", metadata[context.getString(R.string.detail_score)])
        assertEquals(
            context.getString(R.string.detail_runtimeMinutes, 45L),
            metadata[context.getString(R.string.detail_averageRuntime)]
        )
        assertEquals(listOf("Drama"), detail.genres)
        assertEquals("Lead Actor", detail.cast.single().name)
        assertEquals("Show Runner", detail.crew.single().name)
        assertEquals(listOf("Studio"), detail.companies)
        assertFalse(detail.trailers.single().isOfficial)
        assertEquals(listOf("show-1"), discovery.showRequests)
    }

    @Test
    fun `failure exposes localized error and retry loads show`() = runTest {
        val discovery = FakeDiscoveryGateway()
        var calls = 0
        discovery.showHandler = {
            calls += 1
            if (calls == 1) throw MarinerError.Server(503, "raw prose")
            sampleShowDetail(it)
        }
        val viewModel = createViewModel(discovery)

        viewModel.load("show-1")
        val failed = viewModel.uiState.awaitState { it.state is ShowDetailState.Error }
        val message = (failed.state as ShowDetailState.Error).message
        assertEquals(context.getString(R.string.errors_requestFailed), message)
        assertFalse(message.contains("raw prose"))

        viewModel.retry()
        val loaded = viewModel.uiState.awaitState { it.state is ShowDetailState.Loaded }
        assertEquals("The Show", (loaded.state as ShowDetailState.Loaded).detail.title)
        assertEquals(2, calls)
    }

    @Test
    fun `unauthorized delegates to session handling and clears show detail`() = runTest {
        val discovery = FakeDiscoveryGateway()
        var calls = 0
        discovery.showHandler = {
            calls += 1
            if (calls == 1) sampleShowDetail(it) else throw MarinerError.Unauthorized()
        }
        val session = FakeSessionGateway()
        val viewModel = createViewModel(discovery, session)
        viewModel.load("show-1")
        viewModel.uiState.awaitState { it.state is ShowDetailState.Loaded }

        viewModel.retry()

        val cleared = viewModel.uiState.awaitState { it.state is ShowDetailState.Loading }
        assertEquals(1, session.unauthorizedCalls)
        assertEquals(null, session.session.value)
        assertTrue(cleared.state is ShowDetailState.Loading)
    }

    @Test
    fun `stale show response is ignored after a different show starts`() = runTest {
        val discovery = FakeDiscoveryGateway()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        discovery.showHandler = { id ->
            if (id == "show-old") {
                started.complete(Unit)
                release.await()
                sampleShowDetail(id).let { detail ->
                    detail.copy(show = detail.show.copy(title = "Old"))
                }
            } else {
                sampleShowDetail(id).let { detail ->
                    detail.copy(show = detail.show.copy(title = "New"))
                }
            }
        }
        val viewModel = createViewModel(discovery)

        viewModel.load("show-old")
        started.await()
        viewModel.load("show-new")
        viewModel.uiState.awaitState {
            val state = it.state as? ShowDetailState.Loaded
            state != null && state.detail.title == "New"
        }
        release.complete(Unit)

        val detail = (viewModel.uiState.value.state as ShowDetailState.Loaded).detail
        assertEquals("New", detail.title)
    }

    @Test
    fun `account switch clears loaded show detail`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.showHandler = { sampleShowDetail(it) }
        val session = FakeSessionGateway()
        val viewModel = createViewModel(discovery, session)
        viewModel.load("show-1")
        viewModel.uiState.awaitState { it.state is ShowDetailState.Loaded }

        session.sessionState.value = testSession(userId = "user-2", username = "other")

        val cleared = viewModel.uiState.awaitState { it.state is ShowDetailState.Loading }
        assertTrue(cleared.state is ShowDetailState.Loading)
    }

    private fun createViewModel(
        discovery: FakeDiscoveryGateway,
        session: FakeSessionGateway = FakeSessionGateway()
    ): ShowDetailViewModel = ShowDetailViewModel(
        discoveryGateway = discovery,
        sessionGateway = session,
        contentMapper = DiscoveryContentMapper(context),
        errorMessages = MarinerErrorMessages(context)
    )
}
