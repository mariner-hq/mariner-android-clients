package blue.mariner.mariner.discovery

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PaginatedMediaItems
import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.party.FakePartyDiscovery
import blue.mariner.mariner.party.FakePartyGateway
import blue.mariner.mariner.session.SessionGateway
import java.util.concurrent.Executor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DetailRequestTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val mapper = DiscoveryContentMapper(context)
    private val messages = MarinerErrorMessages(context)
    private val gateway = FakeDiscoveryGateway()
    private val breadth = FakeDiscoveryBreadthGateway()
    private val parties = FakePartyDiscovery()
    private val fake = FakeSessionGateway()
    private val fence = MutableStateFlow(SessionSignOutFence.from(testSession(), 1))
    private val session = object : SessionGateway by fake {
        override val signOutFence = fence
        override fun currentSignOutFence() = fence.value
    }

    private val item by lazy {
        ItemDetailViewModel(
            gateway,
            session,
            mapper,
            messages,
            FakePartyGateway(),
            parties,
            breadth
        )
    }
    private val season by lazy {
        SeasonDetailViewModel(gateway, session, mapper, messages, context)
    }

    @Test
    fun `starting a party does not discard an outstanding favorite confirmation`() = runTest {
        val saved = CompletableDeferred<Unit>()
        gateway.itemHandler = { sampleItemDetail(it).copy(favorited = false) }
        breadth.addFavoriteHandler = { saved.await() }
        item.load("item-1")
        item.toggleFavorite()
        assertTrue(item.uiState.value.favorite.isBusy)
        item.startParty()
        saved.complete(Unit)
        val state = item.uiState.value
        assertFalse(state.favorite.isBusy)
        assertTrue((state.state as ItemDetailState.Loaded).detail.favorited)
        assertEquals(parties.applied.single().id, state.party.openPartyId)
    }

    @Test
    fun `first page retry replaces pending pagination and permits another page`() = runTest {
        val pending = CompletableDeferred<Unit>()
        gateway.seasonHandler = { sampleSeasonDetail(it) }
        gateway.seasonItemsHandler = { _, offset, _ ->
            if (offset == 1 && !pending.isCompleted) {
                withContext(NonCancellable) { pending.await() }
                throw MarinerError.Unauthorized()
            }
            val number = if (offset == 0) 1 else 2
            PaginatedMediaItems(items = listOf(sampleEpisode("ep-$number", number)), total = 2)
        }
        season.load("season-1")
        season.loadMore()
        assertTrue((season.uiState.value.state as SeasonDetailState.Loaded).isLoadingMore)
        season.retryEpisodes()
        pending.complete(Unit)
        assertEquals(0, fake.unauthorizedCalls)
        assertFalse((season.uiState.value.state as SeasonDetailState.Loaded).isLoadingMore)
        season.loadMore()
        val loaded = season.uiState.value.state as SeasonDetailState.Loaded
        assertEquals(listOf("ep-1", "ep-2"), loaded.episodes.map { it.id })
        assertEquals(listOf(0, 1, 0, 1), gateway.seasonItemRequests.map { it.second })
    }

    @Test
    fun `same account replacement blocks dependent episode and party calls`() = runTest {
        val pending = CompletableDeferred<Unit>()
        gateway.seasonHandler = {
            withContext(NonCancellable) { pending.await() }
            sampleSeasonDetail(it)
        }
        gateway.itemHandler = {
            withContext(NonCancellable) { pending.await() }
            sampleItemDetail(it)
        }
        season.load("season-1")
        item.load("item-1")
        fence.value = fence.value.copy(generation = 2)
        pending.complete(Unit)
        assertTrue(gateway.seasonItemRequests.isEmpty())
        assertTrue(parties.refreshCalls.isEmpty())
        assertEquals(SeasonDetailUiState(), season.uiState.value)
        assertEquals(ItemDetailUiState(), item.uiState.value)
        season.load("season-1")
        item.load("item-1")
        assertEquals(1, gateway.seasonItemRequests.size)
        assertEquals(1, parties.refreshCalls.size)
    }

    @Test
    fun `navigation from loaded observer skips superseded party refresh`() = runTest {
        gateway.itemHandler = { sampleItemDetail(it) }
        val direct = Executor(Runnable::run).asCoroutineDispatcher()
        val observer = async(direct, start = CoroutineStart.UNDISPATCHED) {
            item.uiState.first { it.state is ItemDetailState.Loaded }
            item.load("item-2")
        }
        item.load("item-1")
        observer.await()
        assertEquals(listOf("item-1", "item-2"), gateway.itemRequests)
        assertEquals("item-2", (item.uiState.value.state as ItemDetailState.Loaded).detail.id)
        assertEquals(1, parties.refreshCalls.size)
    }

    @Test
    fun `new load sees current generation before session collector resumes`() = runTest {
        var current = fence.value
        val delayed = object : SessionGateway by session {
            override fun currentSignOutFence() = current
        }
        val show = ShowDetailViewModel(gateway, delayed, mapper, messages)
        gateway.showHandler = { sampleShowDetail(it) }
        show.load("show-1")
        current = current.copy(generation = 2)
        show.load("show-1")
        fence.value = current
        assertEquals(listOf("show-1", "show-1"), gateway.showRequests)
        assertTrue(show.uiState.value.state is ShowDetailState.Loaded)
    }

    @Test
    fun `late show unauthorized cannot expire a new generation of the same account`() = runTest {
        val show = ShowDetailViewModel(gateway, session, mapper, messages)
        gateway.showHandler = {
            fence.value = fence.value.copy(generation = 2)
            throw MarinerError.Unauthorized()
        }
        show.load("show-1")
        assertEquals(0, fake.unauthorizedCalls)
        gateway.showHandler = { sampleShowDetail(it) }
        show.load("show-1")
        assertTrue(show.uiState.value.state is ShowDetailState.Loaded)
    }
}
