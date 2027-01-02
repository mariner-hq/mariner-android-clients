package blue.mariner.mariner.tv

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PlaybackStateResponse
import blue.mariner.mariner.core.api.PlaybackSyncResponse
import blue.mariner.mariner.core.api.WatchedDetailResponse
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.tv.discovery.TvDiscoveryMapper
import blue.mariner.mariner.tv.discovery.TvItemDetailState
import blue.mariner.mariner.tv.discovery.TvItemDetailViewModel
import blue.mariner.mariner.tv.discovery.tvWatched
import blue.mariner.mariner.tv.error.TvErrorMessages
import blue.mariner.mariner.tv.home.TvHomeMapper
import blue.mariner.mariner.tv.home.TvHomeViewModel
import blue.mariner.mariner.tv.playback.TvPlaybackChanges
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@OptIn(ExperimentalCoroutinesApi::class)
class TvWatchedDetailTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val session = FakeTvSessionGateway()
    private val owner = requireNotNull(session.currentSignOutFence())
    private val gateway = FakeTvGateway()
    private val changes = TvPlaybackChanges()
    private val state = PlaybackStateResponse("item-1", 12.0, 40.0, false, 1)
    private val seed = PlaybackSyncResponse(1, owner.userId, 5, state, "current", true)
    private val finished = seed.copy(
        revision = 6,
        state = state.copy(completed = true, positionSeconds = 0.0, durationSeconds = 0.0)
    )
    private val detail = sampleTvItemDetail().copy(watched = WatchedDetailResponse(true, seed))
    private val model by lazy {
        gateway.itemHandler = { detail }
        TvItemDetailViewModel(
            gateway,
            session,
            TvDiscoveryMapper(context),
            TvErrorMessages(context),
            changes
        ).also { it.load(detail.id) }
    }

    private fun current() =
        requireNotNull((model.uiState.value as TvItemDetailState.Loaded).detail.watched)

    @Test
    fun `visible detail quietly follows watched and reset with bounded GETs`() = runTest {
        val original = current()
        advanceTimeBy(60_000)
        assertTrue(gateway.launches.isEmpty())
        val visible = launch { model.uiState.collect {} }
        val second = launch { model.uiState.collect {} }
        gateway.snapshotHandler = { throw MarinerError.Server(503) }
        advanceTimeBy(15_001)
        assertTrue(current() === original)
        second.cancel()
        gateway.snapshotHandler = { finished }
        advanceTimeBy(29_998)
        assertEquals(listOf(false), gateway.launches)
        advanceTimeBy(2)
        assertTrue(current().completed)
        gateway.snapshotHandler = { seed.copy(revision = 7, state = null) }
        advanceTimeBy(15_000)
        assertFalse(current().completed)
        assertEquals(0L, current().resumeMs)
        visible.cancel()
        advanceTimeBy(120_000)
        assertEquals(listOf(false, false, false), gateway.launches)
        assertTrue(gateway.mutations.isEmpty())
        assertNull(changes.changes.value)
    }

    @Test
    fun `read cannot overlap a change or overwrite its receipt`() = runTest {
        val gate = CompletableDeferred<Unit>()
        gateway.snapshotHandler = {
            withContext(NonCancellable) { gate.await() }
            seed.copy(revision = 9)
        }
        gateway.syncHandler = { finished.copy(outcome = "applied") }
        val visible = launch { model.uiState.collect {} }
        advanceTimeBy(60_001)
        assertEquals(listOf(false), gateway.launches)
        model.changeWatched(current())
        assertTrue(gateway.mutations.isEmpty())
        gate.complete(Unit)
        assertEquals(1, gateway.mutations.size)
        assertTrue(current().completed)
        visible.cancel()
    }

    @Test
    fun `visible refresh expires only its session on unauthorized`() = runTest {
        gateway.snapshotHandler = { throw MarinerError.Unauthorized() }
        val visible = launch { model.uiState.collect {} }
        advanceTimeBy(60_001)
        assertEquals(listOf(false), gateway.launches)
        assertEquals(1, session.unauthorizedCalls)
        assertEquals(TvItemDetailState.Loading, model.uiState.value)
        visible.cancel()
    }

    @Test
    fun `hiding cancels the GET and access loss retires all displayed detail`() = runTest {
        val gate = CompletableDeferred<Unit>()
        gateway.snapshotHandler = {
            withContext(NonCancellable) { gate.await() }
            finished
        }
        val visible = launch { model.uiState.collect {} }
        advanceTimeBy(15_001)
        visible.cancel()
        advanceTimeBy(1)
        gate.complete(Unit)
        assertFalse(current().completed)
        gateway.snapshotHandler = { throw MarinerError.Server(404) }
        val returned = launch { model.uiState.collect {} }
        advanceTimeBy(120_000)
        assertEquals(listOf(false, false), gateway.launches)
        assertTrue(model.uiState.value is TvItemDetailState.Error)
        assertEquals(0, session.unauthorizedCalls)
        returned.cancel()
    }

    @Test
    fun `only eligible present videos with trusted snapshots expose actions`() {
        assertNull(sampleTvItemDetail().tvWatched(owner))
        assertNull(detail.copy(missingSince = 1).tvWatched(owner))
        assertNull(detail.copy(albumId = "album").tvWatched(owner))
        assertNull(detail.copy(watched = WatchedDetailResponse(false, seed)).tvWatched(owner))
        listOf(
            null,
            seed.copy(version = 2),
            seed.copy(viewerId = "someone-else"),
            seed.copy(outcome = "applied"),
            seed.copy(transportReadOnly = false),
            seed.copy(revision = 0),
            seed.copy(state = state.copy(mediaItemId = "other")),
            seed.copy(state = state.copy(positionSeconds = 41.0))
        ).forEach {
            assertNull(detail.copy(watched = WatchedDetailResponse(true, it)).tvWatched(owner))
        }
        val episode = detail.copy(episodeNumber = 1, seasonId = "season")
        assertEquals(12_000L, episode.tvWatched(owner)?.resumeMs)
    }

    @Test
    fun `watched then reset uses the displayed revision once and refreshes Home`() = runTest {
        val pending = CompletableDeferred<PlaybackSyncResponse>()
        gateway.syncHandler = { pending.await() }
        val initial = current()
        model.changeWatched(initial)
        assertTrue(current().busy)
        model.changeWatched(initial)
        model.changeWatched(current())
        assertNull(changes.changes.value)
        val request = gateway.mutations.single()
        assertEquals("watched", request.intent)
        assertEquals(owner.userId, request.expectedViewer)
        assertEquals(5L, request.baseRevision)
        assertNull(request.launchId)
        assertNull(request.positionSeconds)
        pending.complete(finished.copy(outcome = "applied"))
        assertTrue(current().completed)
        assertEquals(0L, current().resumeMs)
        val published = requireNotNull(changes.changes.value)
        assertEquals(owner, published.account)
        model.changeWatched(initial)
        assertEquals(1, gateway.mutations.size)
        gateway.syncHandler = { seed.copy(revision = 7, state = null, outcome = "duplicate") }
        model.changeWatched(current())
        assertFalse(current().completed)
        assertFalse(current().failed)
        assertEquals(0L, current().resumeMs)
        assertNotEquals(published, changes.changes.value)
        val reset = gateway.mutations.last()
        assertEquals("reset", reset.intent)
        assertEquals(6L, reset.baseRevision)
        assertNotEquals(request.mutationId, reset.mutationId)
        assertTrue(gateway.launches.isEmpty())
    }

    @Test
    fun `Home returning after a confirmed change reloads once without a launch`() = runTest {
        val home = TvHomeViewModel(
            gateway,
            session,
            TvHomeMapper(context, TvDiscoveryMapper(context)),
            TvErrorMessages(context),
            context,
            changes
        )
        assertEquals(1, gateway.homeCalls.size)
        gateway.syncHandler = { finished.copy(outcome = "applied") }
        model.changeWatched(current())
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) {
            home.observePlaybackChanges()
        }
        assertEquals(2, gateway.homeCalls.size)
        assertTrue(gateway.launches.isEmpty())
    }

    @Test
    fun `conflict consumes current completion without claiming success or retrying`() = runTest {
        gateway.syncHandler = { finished.copy(outcome = "conflict") }
        model.changeWatched(current())
        assertTrue(current().completed)
        assertTrue(current().failed)
        assertEquals(1, gateway.mutations.size)
        assertNull(current().uncertain)
        gateway.snapshot = seed.copy(revision = 8)
        changes.publish(owner)
        assertEquals(listOf(false), gateway.launches)
        assertEquals(12_000L, current().resumeMs)
        assertFalse(current().failed)
    }

    @Test
    fun `ambiguous receipt requires a read then explicit retry of the same command`() = runTest {
        gateway.syncHandler = { throw MarinerError.Server(503) }
        model.changeWatched(current())
        assertTrue(current().needsRead)
        assertNull(changes.changes.value)
        gateway.snapshot = seed
        model.changeWatched(current())
        assertFalse(current().needsRead)
        assertTrue(current().failed)
        assertEquals(listOf(false, false), gateway.launches)
        val original = gateway.mutations.single()
        gateway.snapshot = finished
        model.changeWatched(current())
        assertEquals(listOf(original, original), gateway.mutations)
        assertTrue(current().completed)
        assertFalse(current().failed)
        assertEquals(owner, changes.changes.value?.account)
    }

    @Test
    fun `bad receipts and stale reads never replace state or trigger writes`() = runTest {
        gateway.syncHandler = { finished.copy(revision = 8, outcome = "applied") }
        gateway.snapshot = seed.copy(revision = 4)
        model.changeWatched(current())
        assertTrue(current().needsRead)
        gateway.snapshot = finished.copy(viewerId = "another")
        model.changeWatched(current())
        assertTrue(current().needsRead)
        assertEquals(seed, current().snapshot)
        assertNull(changes.changes.value)
        assertEquals(1, gateway.mutations.size)
    }

    @Test
    fun `late commit after account switch cannot publish or read for another viewer`() = runTest {
        val pending = CompletableDeferred<Unit>()
        gateway.syncHandler = {
            withContext(NonCancellable) { pending.await() }
            throw MarinerError.Server(500)
        }
        model.changeWatched(current())
        session.sessionState.value = testTvSession(userId = "another")
        pending.complete(Unit)
        assertEquals(TvItemDetailState.Loading, model.uiState.value)
        assertNull(changes.changes.value)
        assertTrue(gateway.launches.isEmpty())
    }
}
