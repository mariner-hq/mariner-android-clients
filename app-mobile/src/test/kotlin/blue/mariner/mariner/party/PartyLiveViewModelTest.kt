package blue.mariner.mariner.party

import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackPreferences
import blue.mariner.mariner.core.playback.party.PartyEndReason
import blue.mariner.mariner.core.playback.party.PartyState
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.playback.FakePlaybackPreferencesSource
import blue.mariner.mariner.playback.PlaybackEngineEvent
import blue.mariner.mariner.playback.awaitCondition
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class PartyLiveViewModelTest : PartyLiveViewModelFixture() {
    @Test
    fun `viewer without a seat cannot play`() = runTest {
        gateway.partyHandler = {
            samplePartyDetail(
                state = PartyState.Live,
                seats = listOf(samplePartySeat(userId = "user-2", name = "Bob"))
            )
        }
        viewModel.load("party-1")
        val notMember = viewModel.uiState.awaitState { it.phase is PartyLivePhase.Failed }
        assertEquals(
            context.getString(R.string.party_notAMember),
            (notMember.phase as PartyLivePhase.Failed).message
        )
    }

    @Test
    fun `missing transport ends playback`() = runTest {
        gateway.partyHandler = {
            samplePartyDetail(state = PartyState.Live, transport = null)
        }
        viewModel.load("party-1")
        val ended = viewModel.uiState.awaitState { it.phase is PartyLivePhase.Ended }
        assertNull((ended.phase as PartyLivePhase.Ended).reason)
    }

    @Test
    fun `gone party ends as item completed`() = runTest {
        gateway.partyHandler = { throw MarinerError.Server(404) }
        viewModel.load("party-1")
        val goneState = viewModel.uiState.awaitState { it.phase is PartyLivePhase.Ended }
        assertEquals(
            PartyEndReason.ItemCompleted,
            (goneState.phase as PartyLivePhase.Ended).reason
        )
    }

    @Test
    fun `party playback applies default volume on attach and live preference changes`() = runTest {
        preferences = FakePlaybackPreferencesSource(PlaybackPreferences(defaultVolume = 40))
        viewModel.load("party-1")
        awaitCondition { engine.prepares.size == 1 }
        assertEquals(0.4f, engine.volumes.last(), 0.0001f)

        preferences.emit(PlaybackPreferences(defaultVolume = 25))
        awaitCondition { engine.volumes.last() == 0.25f }
        assertEquals(0.25f, engine.volumes.last(), 0.0001f)
    }

    @Test
    fun `waits for playlist readiness retries 404 and 503 then prepares mapped start position`() =
        runTest {
            val statuses = ArrayDeque(listOf(404, 503, 200))
            gateway.hlsStatusHandler = { statuses.removeFirst() }

            loadPrepared()

            assertEquals(
                listOf(
                    "/api/v1/hls/party-session-1/master.m3u8",
                    "/api/v1/hls/party-session-1/master.m3u8",
                    "/api/v1/hls/party-session-1/master.m3u8"
                ),
                gateway.hlsStatusRequests
            )
            assertEquals(listOf("party-session-1"), gateway.hlsMediaRequests)
            val prepare = engine.prepares.single()
            assertEquals(20_000L, prepare.startPositionMs)
            assertTrue(prepare.playWhenReady)
            assertTrue(
                prepare.request.source.url.contains("/api/v1/hls/party-session-1/master.m3u8")
            )
            assertEquals(PartyLivePhase.Loading, viewModel.uiState.value.phase)

            engine.emit(PlaybackEngineEvent.Ready)
            val ready = viewModel.uiState.awaitState { it.phase == PartyLivePhase.Ready }
            assertTrue(ready.isSynced)
            assertEquals(30.0, ready.positionSeconds, 0.01)
            assertEquals(1, engine.prepares.size)
        }

    @Test
    fun `bounded playlist timeout fails without preparing`() = runTest {
        gateway.hlsStatusHandler = { 503 }
        timing = PartyTiming(playlistPollIntervalMs = 100, playlistTimeoutMs = 300)
        viewModel.load("party-1")
        val failed = viewModel.uiState.awaitState { it.phase is PartyLivePhase.Failed }
        assertEquals(
            context.getString(R.string.playback_errorPlaylistTimeout),
            (failed.phase as PartyLivePhase.Failed).message
        )
        assertEquals(3, gateway.hlsStatusRequests.size)
        assertTrue(engine.prepares.isEmpty())
    }

    @Test
    fun `playlist 401 expires the session`() = runTest {
        gateway.hlsStatusHandler = { 401 }
        viewModel.load("party-1")
        viewModel.uiState.awaitState { session.sessionState.value == null }
        assertEquals(1, session.unauthorizedCalls)
    }

    @Test
    fun `authoritative position projects at 1x while attach is pending`() = runTest {
        gateway.partyHandler = {
            samplePartyDetail(
                state = PartyState.Live,
                transport = samplePartyTransport(positionSeconds = 50.0)
            )
        }
        val gate = CompletableDeferred<Unit>()
        gateway.hlsStatusHandler = {
            gate.await()
            200
        }
        viewModel.load("party-1")
        val initial = viewModel.uiState.awaitState { it.detail != null }
        assertEquals(50.0, initial.positionSeconds, 0.0)
        assertTrue(engine.prepares.isEmpty())

        clock.nowMillis = 5_000L
        ticker.tick()
        val projected = viewModel.uiState.awaitState { it.positionSeconds == 55.0 }
        assertEquals(55.0, projected.positionSeconds, 0.0)
        gate.complete(Unit)
    }

    @Test
    fun `changed session attaches new shared session and stale attach is cancelled`() = runTest {
        val firstStatus = CompletableDeferred<Unit>()
        var statusCalls = 0
        gateway.hlsStatusHandler = {
            statusCalls += 1
            if (statusCalls == 1) firstStatus.await()
            200
        }
        viewModel.load("party-1")
        viewModel.uiState.awaitState { statusCalls == 1 }
        assertTrue(engine.prepares.isEmpty())

        emitTransport(
            sessionId = "party-session-2",
            startSeconds = 20.0,
            position = 35.0,
            playing = true
        )
        viewModel.uiState.awaitState { engine.prepares.size == 1 }
        firstStatus.complete(Unit)
        assertEquals(1, engine.prepares.size)
        assertEquals(15_000L, engine.prepares.single().startPositionMs)
        assertTrue(engine.prepares.single().request.source.url.contains("party-session-2"))
        assertEquals(listOf("party-session-2"), gateway.hlsMediaRequests)
    }

    @Test
    fun `cancelled playlist failure cannot release a replacement session`() = runTest {
        val firstStatus = CompletableDeferred<Unit>()
        gateway.hlsStatusHandler = { url ->
            if (url.contains("party-session-1")) {
                withContext(NonCancellable) {
                    firstStatus.await()
                    throw MarinerError.Server(500)
                }
            }
            200
        }
        viewModel.load("party-1")
        awaitCondition { gateway.hlsStatusRequests.size == 1 }
        emitTransport(position = 45.0, playing = true, sessionId = "new")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PartyLivePhase.Ready }
        firstStatus.complete(Unit)
        runCurrent()

        assertEquals(PartyLivePhase.Ready, viewModel.uiState.value.phase)
        assertTrue(engine.playing)
        assertEquals(listOf("new"), gateway.hlsMediaRequests)
    }
}
