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
class ItemDetailViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `loads loading then maps item metadata credits companies and trailers`() = runTest {
        val discovery = FakeDiscoveryGateway()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        discovery.itemHandler = {
            started.complete(Unit)
            release.await()
            sampleItemDetail(it)
        }
        val viewModel = createViewModel(discovery)
        assertEquals(ItemDetailState.Loading, viewModel.uiState.value.state)

        viewModel.load("item-1")
        started.await()
        assertEquals(ItemDetailState.Loading, viewModel.uiState.value.state)
        release.complete(Unit)

        val loaded = viewModel.uiState.awaitState { it.state is ItemDetailState.Loaded }
        val detail = (loaded.state as ItemDetailState.Loaded).detail
        assertEquals("Arrival", detail.title)
        assertEquals("A linguist meets visitors.", detail.overview)
        val metadata = detail.metadata.associate { it.label to it.value }
        assertEquals("2016", metadata[context.getString(R.string.detail_year)])
        assertEquals(
            context.getString(R.string.detail_runtimeMinutes, 116L),
            metadata[context.getString(R.string.detail_runtime)]
        )
        assertEquals(
            "PG-13",
            metadata[context.getString(R.string.detail_contentRating)]
        )
        assertEquals(
            "2016-11-11",
            metadata[context.getString(R.string.detail_releaseDate)]
        )
        assertEquals("7.6", metadata[context.getString(R.string.detail_voteAverage)])
        assertEquals("8", metadata[context.getString(R.string.detail_marinerScore)])
        assertEquals("Released", metadata[context.getString(R.string.detail_status)])
        assertEquals("English", metadata[context.getString(R.string.detail_language)])
        assertEquals("United States", metadata[context.getString(R.string.detail_country)])
        assertEquals(listOf("Science fiction", "Drama"), detail.genres)
        assertTrue(detail.hasArtwork)
        assertEquals("Amy Adams", detail.cast.single().name)
        assertEquals("Louise Banks", detail.cast.single().role)
        assertEquals("Denis Villeneuve", detail.crew.single().name)
        assertEquals("Director", detail.crew.single().role)
        assertEquals(listOf("Paramount"), detail.companies)
        assertEquals("Official Trailer", detail.trailers.single().name)
        assertTrue(detail.trailers.single().isOfficial)
        assertEquals("https://example.com/trailer", detail.trailers.single().actionableUrl)
        assertEquals(listOf("item-1"), discovery.itemRequests)
    }

    @Test
    fun `failure exposes localized error without raw prose and retry reloads`() = runTest {
        val discovery = FakeDiscoveryGateway()
        var calls = 0
        discovery.itemHandler = {
            calls += 1
            if (calls == 1) throw MarinerError.Server(500, "raw server prose")
            sampleItemDetail(it)
        }
        val viewModel = createViewModel(discovery)

        viewModel.load("item-1")
        val failed = viewModel.uiState.awaitState { it.state is ItemDetailState.Error }
        val message = (failed.state as ItemDetailState.Error).message
        assertEquals(context.getString(R.string.errors_requestFailed), message)
        assertFalse(message.contains("raw server prose"))

        viewModel.retry()
        val loaded = viewModel.uiState.awaitState { it.state is ItemDetailState.Loaded }
        assertEquals("Arrival", (loaded.state as ItemDetailState.Loaded).detail.title)
        assertEquals(2, calls)
    }

    @Test
    fun `unauthorized delegates to session handling and clears loaded detail`() = runTest {
        val discovery = FakeDiscoveryGateway()
        var calls = 0
        discovery.itemHandler = {
            calls += 1
            if (calls == 1) sampleItemDetail(it) else throw MarinerError.Unauthorized()
        }
        val session = FakeSessionGateway()
        val viewModel = createViewModel(discovery, session)
        viewModel.load("item-1")
        viewModel.uiState.awaitState { it.state is ItemDetailState.Loaded }

        viewModel.retry()

        val cleared = viewModel.uiState.awaitState { it.state is ItemDetailState.Loading }
        assertEquals(1, session.unauthorizedCalls)
        assertEquals(null, session.session.value)
        assertTrue(cleared.state is ItemDetailState.Loading)
    }

    @Test
    fun `stale item response is ignored after another item starts loading`() = runTest {
        val discovery = FakeDiscoveryGateway()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        discovery.itemHandler = { id ->
            if (id == "item-old") {
                started.complete(Unit)
                release.await()
                sampleItemDetail(id).copy(title = "Old")
            } else {
                sampleItemDetail(id).copy(title = "New")
            }
        }
        val viewModel = createViewModel(discovery)

        viewModel.load("item-old")
        started.await()
        viewModel.load("item-new")
        viewModel.uiState.awaitState {
            val state = it.state as? ItemDetailState.Loaded
            state != null && state.detail.title == "New"
        }
        release.complete(Unit)

        val detail = (viewModel.uiState.value.state as ItemDetailState.Loaded).detail
        assertEquals("New", detail.title)
        assertEquals("item-new", detail.id)
    }

    @Test
    fun `account switch clears loaded detail`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.itemHandler = { sampleItemDetail(it) }
        val session = FakeSessionGateway()
        val viewModel = createViewModel(discovery, session)
        viewModel.load("item-1")
        viewModel.uiState.awaitState { it.state is ItemDetailState.Loaded }

        session.sessionState.value = testSession(userId = "user-2", username = "other")

        val cleared = viewModel.uiState.awaitState { it.state is ItemDetailState.Loading }
        assertTrue(cleared.state is ItemDetailState.Loading)
    }

    @Test
    fun `repeated load for the same item reuses the loaded detail without another request`() =
        runTest {
            val discovery = FakeDiscoveryGateway()
            discovery.itemHandler = { sampleItemDetail(it) }
            val viewModel = createViewModel(discovery)
            viewModel.load("item-1")
            viewModel.uiState.awaitState { it.state is ItemDetailState.Loaded }
            viewModel.load("item-1")
            assertEquals(listOf("item-1"), discovery.itemRequests)
            viewModel.load("item-1")
            assertEquals(1, discovery.itemRequests.size)
        }

    private fun createViewModel(
        discovery: FakeDiscoveryGateway,
        session: FakeSessionGateway = FakeSessionGateway()
    ): ItemDetailViewModel = ItemDetailViewModel(
        discoveryGateway = discovery,
        sessionGateway = session,
        contentMapper = DiscoveryContentMapper(context),
        errorMessages = MarinerErrorMessages(context),
        partyGateway = blue.mariner.mariner.party.FakePartyGateway(),
        partyDiscovery = blue.mariner.mariner.party.FakePartyDiscovery()
    )
}
