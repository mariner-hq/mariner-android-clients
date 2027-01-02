package blue.mariner.mariner.discovery

import androidx.compose.runtime.collectAsState
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.ItemDetail
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PlaybackStateResponse
import blue.mariner.mariner.core.api.PlaybackSyncRequest
import blue.mariner.mariner.core.api.PlaybackSyncResponse
import blue.mariner.mariner.core.api.WatchedDetailResponse
import blue.mariner.mariner.core.playback.events.ViewerInvalidationTarget
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.offline.connectedGatewayTest
import blue.mariner.mariner.party.FakePartyDiscovery
import blue.mariner.mariner.party.FakePartyGateway
import blue.mariner.mariner.realtime.ViewerInvalidationBus
import kotlin.uuid.Uuid
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import mockwebserver3.MockResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@OptIn(ExperimentalCoroutinesApi::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
internal class ItemWatchedTest : DetailScreenFixture() {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val saved = PlaybackStateResponse("item-1", 50.0, 100.0, false, 1)
    private val seed = PlaybackSyncResponse(1, "user-1", 4, saved, "current", true)
    private val applied = seed.copy(
        revision = 5,
        state = saved.copy(completed = true),
        outcome = "applied"
    )
    private val item = sampleItemDetail().copy(watched = WatchedDetailResponse(true, seed))
    private val gateway = FakeDiscoveryGateway().apply { itemHandler = { item } }
    private val session = DiscoveryBreadthSessionFixture()
    private val bus = ViewerInvalidationBus()
    private val home = bus.revision(ViewerInvalidationTarget.Home)
    private val changes = mutableListOf<String>()
    private val writes = mutableListOf<PlaybackSyncRequest>()
    private val model by lazy {
        ItemDetailViewModel(
            gateway,
            session,
            mapper,
            MarinerErrorMessages(context),
            FakePartyGateway(),
            FakePartyDiscovery(),
            invalidations = bus
        ).also { it.load(item.id) }
    }

    private val status get() = checkNotNull(model.uiState.value.watched)

    private fun tap(displayed: ItemWatched = status) {
        model.updateWatched(displayed) { changes += it }
    }

    @Test
    fun `only visible collectors share one quiet read and failures back off`() = runTest {
        var reads = 0
        gateway.snapshot = {
            when (++reads) {
                1 -> throw MarinerError.Server(503)
                2 -> applied.copy(outcome = "current")
                else -> seed.copy(revision = 6, state = null)
            }
        }
        val state = model.uiState
        val original = status
        advanceTimeBy(60_000)
        assertEquals(0, reads)
        val first = launch { state.collect {} }
        val second = launch { state.collect {} }
        advanceTimeBy(15_001)
        assertEquals(1, reads)
        assertTrue(original === status)
        first.cancel()
        advanceTimeBy(29_998)
        assertEquals(1, reads)
        advanceTimeBy(2)
        assertTrue(status.completed)
        advanceTimeBy(15_000)
        assertEquals(DetailPlayAction.Play, state.value.playAction)
        second.cancel()
        advanceTimeBy(120_000)
        assertEquals(3, reads)
        assertEquals(0L, home.value)
        assertEquals(listOf(item.id), gateway.itemRequests)
    }

    @Test
    fun `explicit change waits for cancelled read and ignores its late answer`() = runTest {
        val gate = CompletableDeferred<Unit>()
        var reads = 0
        gateway.snapshot = {
            reads++
            withContext(NonCancellable) { gate.await() }
            seed.copy(revision = 8, state = null)
        }
        gateway.change = { _, command ->
            writes += command
            applied
        }
        val visible = launch { model.uiState.collect {} }
        advanceTimeBy(60_001)
        assertEquals(1, reads)
        assertFalse(status.busy)
        tap()
        assertTrue(writes.isEmpty())
        gate.complete(Unit)
        assertEquals(1, writes.size)
        assertTrue(status.completed)
        visible.cancel()
    }

    @Test
    fun `unauthorized periodic read retires the displayed snapshot`() = runTest {
        gateway.snapshot = { throw MarinerError.Unauthorized() }
        val visible = launch { model.uiState.collect {} }
        advanceTimeBy(60_001)
        assertEquals(1, session.unauthorizedCalls)
        assertNull(model.uiState.value.watched)
        visible.cancel()
    }

    @Test
    fun `hiding cancels the GET and a later inaccessible item clears the detail`() = runTest {
        val gate = CompletableDeferred<Unit>()
        var reads = 0
        gateway.snapshot = {
            if (++reads == 1) {
                withContext(NonCancellable) { gate.await() }
                applied.copy(outcome = "current")
            } else {
                throw MarinerError.Server(404)
            }
        }
        val visible = launch { model.uiState.collect {} }
        advanceTimeBy(15_001)
        visible.cancel()
        advanceTimeBy(1)
        gate.complete(Unit)
        assertFalse(status.completed)
        val returned = launch { model.uiState.collect {} }
        advanceTimeBy(120_000)
        assertEquals(2, reads)
        assertTrue(model.uiState.value.state is ItemDetailState.Error)
        assertNull(model.uiState.value.watched)
        assertEquals(0, session.unauthorizedCalls)
        returned.cancel()
    }

    @Test
    fun `only eligible present items provide actions and invalid snapshots require a read`() {
        fun state(detail: ItemDetail) = detail.watchedState(item.id, seed.viewerId)
        assertNull(state(item.copy(watched = null)))
        assertNull(state(item.copy(missingSince = 1)))
        assertNull(state(item.copy(id = "other")))
        assertNull(state(item.copy(watched = WatchedDetailResponse(false, seed))))
        assertEquals(seed, state(item.copy(seasonId = "season"))?.snapshot)
        listOf(
            null,
            seed.copy(version = 2),
            seed.copy(viewerId = "other"),
            seed.copy(revision = 0),
            seed.copy(transportReadOnly = false),
            seed.copy(outcome = "applied"),
            seed.copy(state = saved.copy(mediaItemId = "other")),
            seed.copy(state = saved.copy(positionSeconds = Double.NaN))
        ).forEach {
            val retry = checkNotNull(state(item.copy(watched = WatchedDetailResponse(true, it))))
            assertTrue(retry.needsRead)
            assertNull(retry.command())
        }
    }

    @Test
    fun `confirmed watched and reset fence double taps and invalidate once each`() = runTest {
        val gate = CompletableDeferred<Unit>()
        gateway.change = { id, request ->
            assertEquals(item.id, id)
            writes += request
            gate.await()
            if (request.intent == "watched") applied else applied.copy(revision = 6, state = null)
        }
        val original = status
        assertEquals(DetailPlayAction.Resume, model.uiState.value.playAction)
        tap()
        tap()
        assertEquals(1, writes.size)
        assertTrue(status.busy)
        assertFalse(status.completed)
        assertEquals(0L, home.value)
        gate.complete(Unit)
        tap(original)
        assertEquals(DetailPlayAction.PlayAgain, model.uiState.value.playAction)
        assertEquals(1L, home.value)
        tap()
        assertEquals(DetailPlayAction.Play, model.uiState.value.playAction)
        assertEquals(listOf("watched", "reset"), writes.map { it.intent })
        assertEquals(listOf(4L, 5L), writes.map { it.baseRevision })
        assertTrue(writes.all { it.expectedViewer == seed.viewerId && it.launchId == null })
        assertNotEquals(writes.first().mutationId, writes.last().mutationId)
        assertEquals(listOf(item.id, item.id), changes)
        assertEquals(2L, home.value)
    }

    @Test
    fun `conflict consumes server completion and never replays the prior intent`() = runTest {
        gateway.change = { _, request ->
            writes += request
            applied.copy(revision = 8, outcome = "conflict")
        }
        tap()
        assertTrue(status.conflict)
        assertTrue(status.completed)
        assertEquals(1, writes.size)
        assertEquals(8L, status.command()?.baseRevision)
        assertEquals("reset", status.command()?.intent)
    }

    @Test
    fun `ambiguous result requires a successful read before identical explicit retry`() = runTest {
        gateway.change = { _, request ->
            writes += request
            applied.copy(viewerId = "other")
        }
        gateway.snapshot = { throw MarinerError.Server(503) }
        tap()
        assertTrue(status.needsRead)
        assertFalse(status.completed)
        gateway.snapshot = { seed.copy(revision = 2) }
        tap()
        assertTrue(status.needsRead)
        gateway.snapshot = { seed }
        tap()
        assertFalse(status.needsRead)
        assertEquals(1, writes.size)
        assertEquals(0L, home.value)
        gateway.change = { _, request ->
            writes += request
            applied.copy(outcome = "duplicate")
        }
        tap()
        assertEquals(writes.first(), writes.last())
        assertEquals(2, writes.size)
        assertTrue(status.completed)
        assertEquals(1L, home.value)
    }

    @Test
    fun `lost reply reconciles without resending or changing local resume`() = runTest {
        gateway.localAction = DetailPlayAction.Resume
        gateway.change = { _, request ->
            writes += request
            throw MarinerError.Server(502)
        }
        gateway.snapshot = { applied.copy(outcome = "current") }
        tap()
        assertTrue(status.completed)
        assertFalse(status.conflict)
        assertEquals(1, writes.size)
        assertEquals(DetailPlayAction.Resume, model.uiState.value.playAction)
        assertEquals(DetailPlayAction.Play, model.uiState.value.copy(restart = true).playAction)
        assertEquals(1L, home.value)
    }

    @Test
    fun `ready copy action reads never rebase or clear queued playback`() {
        connectedGatewayTest { server, _, key ->
            val discovery = SessionDiscoveryGateway(sessionGateway, repository)
            seedReadyCopy(key, item.id, "download", byteArrayOf(1, 2))
            assertEquals(DetailPlayAction.Play, discovery.localPlayAction(item.id))
            val outbox = repository.playbackOutbox
            val writer = checkNotNull(outbox.open(key.serverKey, key.accountId, item.id))
            outbox.discover(writer, 0, false)
            outbox.save(writer, 45.0, 100.0)
            val queued = checkNotNull(outbox.freeze(writer))
            server.enqueue(
                MockResponse.Builder()
                    .body(
                        """{"version":1,"viewer_id":"user-1","revision":1,"state":null,
                            "outcome":"applied","transport_read_only":true}"""
                    )
                    .build()
            )
            val reset = PlaybackSyncRequest.reset(Uuid.random().toString(), 0, key.accountId)
            discovery.changeWatched(item.id, reset)
            assertEquals(DetailPlayAction.Resume, discovery.localPlayAction(item.id))
            assertEquals(queued, outbox.freeze(writer))
            assertEquals(1, server.requestCount)
            assertEquals("PUT", server.takeRequest().method)
        }
    }

    @Test
    fun `final save arriving during Back read triggers a trailing GET`() = runTest {
        val gate = CompletableDeferred<Unit>()
        var reads = 0
        gateway.snapshot = {
            reads += 1
            if (reads == 1) {
                gate.await()
                seed
            } else {
                applied.copy(outcome = "current")
            }
        }
        val current = model
        val visible = launch(start = CoroutineStart.UNDISPATCHED) { current.show(item.id) {} }
        assertTrue(status.busy)
        assertEquals(1, reads)
        bus.signal(setOf(ViewerInvalidationTarget.Home))
        runCurrent()
        assertEquals(1, reads)
        gate.complete(Unit)
        // Drain the Back refresh without advancing to the next scheduled poll.
        runCurrent()
        assertTrue(status.completed)
        assertEquals(2, reads)
        assertEquals(listOf(item.id), gateway.itemRequests)
        visible.cancel()
    }

    @Test
    fun `rejected change offers only a check and expiry still uses the login fence`() = runTest {
        gateway.change = { _, request ->
            writes += request
            throw MarinerError.Server(403)
        }
        tap()
        assertTrue(status.needsRead)
        assertNull(status.pending)
        gateway.snapshot = { throw MarinerError.Unauthorized() }
        tap()
        assertEquals(1, writes.size)
        assertEquals(1, session.unauthorizedCalls)
        assertNull(model.uiState.value.watched)
        assertEquals(0L, home.value)
    }

    @Test
    fun `same viewer signing back in retires the pending change`() = runTest {
        val gate = CompletableDeferred<Unit>()
        gateway.change = { _, _ ->
            gate.await()
            applied
        }
        tap()
        session.relogin()
        gate.complete(Unit)
        assertNull(model.uiState.value.watched)
        assertEquals(0L, home.value)
        assertTrue(changes.isEmpty())
    }

    @Test
    fun `screen labels follow confirmed state and disable the pending change`() {
        val gate = CompletableDeferred<Unit>()
        gateway.change = { _, _ ->
            gate.await()
            applied
        }
        val state = model.uiState
        render {
            ItemDetailScreen(
                state.collectAsState().value,
                onBack = {},
                onRetry = {},
                onPlay = { _, _ -> },
                onWatched = ::tap
            )
        }
        composeRule.onNodeWithContentDescription("Resume Arrival").assertExists()
        clickLabel(R.string.detail_markWatched)
        composeRule.onNodeWithText(context.getString(R.string.detail_markWatched))
            .assertIsNotEnabled()
        composeRule.runOnIdle { gate.complete(Unit) }
        composeRule.onNodeWithContentDescription("Play Arrival again").assertExists()
        composeRule.onNodeWithText(context.getString(R.string.detail_markUnwatched)).assertExists()
    }
}
