package blue.mariner.mariner.party

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.SseStreamEvent
import blue.mariner.mariner.core.playback.PlaybackPreferences
import blue.mariner.mariner.core.playback.PlaybackSubtitleTrack
import blue.mariner.mariner.core.playback.party.PartyChatKind
import blue.mariner.mariner.core.playback.party.PartyControlAction
import blue.mariner.mariner.core.playback.party.PartyEndReason
import blue.mariner.mariner.core.playback.party.PartyMember
import blue.mariner.mariner.core.playback.party.PartyState
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.testSession
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.playback.FakePlaybackEngine
import blue.mariner.mariner.playback.FakePlaybackPreferencesSource
import blue.mariner.mariner.playback.FakePlaybackTicker
import blue.mariner.mariner.playback.PlaybackEngineEvent
import blue.mariner.mariner.playback.awaitCondition
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runCurrent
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
class PartyLiveViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `requires viewer seat and transport before playing`() = runTest {
        val session = FakeSessionGateway(testSession())
        val noSeatGateway = FakePartyGateway()
        noSeatGateway.partyHandler = {
            samplePartyDetail(
                state = PartyState.Live,
                seats = listOf(samplePartySeat(userId = "user-2", name = "Bob"))
            )
        }
        val noSeat = createViewModel(session, noSeatGateway)
        noSeat.load("party-1")
        val notMember = noSeat.uiState.awaitState { it.phase is PartyLivePhase.Failed }
        assertEquals(
            context.getString(R.string.party_notAMember),
            (notMember.phase as PartyLivePhase.Failed).message
        )

        val noTransportGateway = FakePartyGateway()
        noTransportGateway.partyHandler = {
            samplePartyDetail(state = PartyState.Live, transport = null)
        }
        val noTransport = createViewModel(session, noTransportGateway)
        noTransport.load("party-1")
        val ended = noTransport.uiState.awaitState { it.phase is PartyLivePhase.Ended }
        assertNull((ended.phase as PartyLivePhase.Ended).reason)

        val goneGateway = FakePartyGateway()
        goneGateway.partyHandler = { throw MarinerError.Server(404) }
        val gone = createViewModel(session, goneGateway)
        gone.load("party-1")
        val goneState = gone.uiState.awaitState { it.phase is PartyLivePhase.Ended }
        assertEquals(
            PartyEndReason.ItemCompleted,
            (goneState.phase as PartyLivePhase.Ended).reason
        )
    }

    @Test
    fun `party playback applies default volume on attach and live preference changes`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        gateway.partyEventsHandler = { suspendedStream() }
        val engine = FakePlaybackEngine()
        val source = FakePlaybackPreferencesSource(PlaybackPreferences(defaultVolume = 40))
        val viewModel = createViewModel(
            session = session,
            gateway = gateway,
            engine = engine,
            preferencesSource = source
        )
        viewModel.load("party-1")
        awaitCondition { engine.prepares.size == 1 }
        assertEquals(0.4f, engine.volumes.last(), 0.0001f)

        source.emit(PlaybackPreferences(defaultVolume = 25))
        awaitCondition { engine.volumes.last() == 0.25f }
        assertEquals(0.25f, engine.volumes.last(), 0.0001f)
    }

    @Test
    fun `waits for playlist readiness retries 404 and 503 then prepares mapped start position`() =
        runTest {
            val session = FakeSessionGateway(testSession())
            val gateway = FakePartyGateway()
            val engine = FakePlaybackEngine()
            val ticker = FakePlaybackTicker()
            gateway.partyEventsHandler = { suspendedStream() }
            val statuses = ArrayDeque(listOf(404, 503, 200))
            gateway.hlsStatusHandler = { statuses.removeFirst() }
            val viewModel = createViewModel(session, gateway, engine = engine, ticker = ticker)

            viewModel.load("party-1")
            viewModel.uiState.awaitState { engine.prepares.size == 1 }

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
    fun `bounded playlist timeout and 401 map to typed failures without preparing`() = runTest {
        val gateway = FakePartyGateway()
        gateway.partyEventsHandler = { suspendedStream() }
        gateway.hlsStatusHandler = { 503 }
        val engine = FakePlaybackEngine()
        val timing = PartyTiming(playlistPollIntervalMs = 100, playlistTimeoutMs = 300)
        val viewModel =
            createViewModel(FakeSessionGateway(testSession()), gateway, engine, timing = timing)
        viewModel.load("party-1")
        val failed = viewModel.uiState.awaitState { it.phase is PartyLivePhase.Failed }
        assertEquals(
            context.getString(R.string.playback_errorPlaylistTimeout),
            (failed.phase as PartyLivePhase.Failed).message
        )
        assertEquals(3, gateway.hlsStatusRequests.size)
        assertTrue(engine.prepares.isEmpty())

        val session = FakeSessionGateway(testSession())
        val unauthorizedGateway = FakePartyGateway()
        unauthorizedGateway.partyEventsHandler = { suspendedStream() }
        unauthorizedGateway.hlsStatusHandler = { 401 }
        val unauthorized = createViewModel(session, unauthorizedGateway, FakePlaybackEngine())
        unauthorized.load("party-1")
        unauthorized.uiState.awaitState { session.sessionState.value == null }
        assertEquals(1, session.unauthorizedCalls)
    }

    @Test
    fun `authoritative position projects at 1x while attach is pending`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        gateway.partyEventsHandler = { suspendedStream() }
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
        val engine = FakePlaybackEngine()
        val ticker = FakePlaybackTicker()
        val clock = FakePartyClock()
        val viewModel = createViewModel(
            session = session,
            gateway = gateway,
            engine = engine,
            ticker = ticker,
            clock = clock
        )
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
    fun `same session drift seeks and server echo drives play pause at 1x`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        val stream = MutableSharedFlow<SseStreamEvent>(extraBufferCapacity = 16)
        gateway.partyEventsHandler = { stream }
        val engine = FakePlaybackEngine()
        val viewModel = createViewModel(session, gateway, engine = engine)
        viewModel.load("party-1")
        viewModel.uiState.awaitState { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PartyLivePhase.Ready }

        emitTransport(stream, position = 40.0, playing = true)
        viewModel.uiState.awaitState { engine.seekCalls.isNotEmpty() }
        assertEquals(listOf(30_000L), engine.seekCalls)
        assertEquals(0, engine.pauseCalls)
        assertEquals(0, engine.playCalls)

        emitTransport(
            stream,
            position = 40.5,
            playing = false,
            pausedBy = PartyMember("user-2", "Bob")
        )
        viewModel.uiState.awaitState { !it.isPlaying }
        assertEquals(1, engine.pauseCalls)
        assertEquals("Bob", viewModel.uiState.value.pausedBy?.displayName)

        emitTransport(stream, position = 41.0, playing = true)
        viewModel.uiState.awaitState { it.isPlaying }
        assertEquals(1, engine.playCalls)
        assertEquals(1, engine.seekCalls.size)
        assertEquals(120.0, viewModel.uiState.value.durationSeconds, 0.0)
        assertEquals(listOf("720p"), viewModel.uiState.value.sharedTierNames)
    }

    @Test
    fun `changed session attaches new shared session and stale attach is cancelled`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        val stream = MutableSharedFlow<SseStreamEvent>(extraBufferCapacity = 16)
        gateway.partyEventsHandler = { stream }
        val engine = FakePlaybackEngine()
        val firstStatus = CompletableDeferred<Unit>()
        var statusCalls = 0
        gateway.hlsStatusHandler = {
            statusCalls += 1
            if (statusCalls == 1) firstStatus.await()
            200
        }
        val viewModel = createViewModel(session, gateway, engine = engine)
        viewModel.load("party-1")
        viewModel.uiState.awaitState { statusCalls == 1 }
        assertTrue(engine.prepares.isEmpty())

        stream.tryEmit(
            roomFrame(
                "party.transport",
                transportJson(
                    sessionId = "party-session-2",
                    startSeconds = 20.0,
                    position = 35.0,
                    playing = true
                )
            )
        )
        viewModel.uiState.awaitState { engine.prepares.size == 1 }
        firstStatus.complete(Unit)
        assertEquals(1, engine.prepares.size)
        assertEquals(15_000L, engine.prepares.single().startPositionMs)
        assertTrue(engine.prepares.single().request.source.url.contains("party-session-2"))
        assertEquals(listOf("party-session-2"), gateway.hlsMediaRequests)
    }

    @Test
    fun `seek hold pins target until landed or expired and clears on failure`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        val stream = MutableSharedFlow<SseStreamEvent>(extraBufferCapacity = 16)
        gateway.partyEventsHandler = { stream }
        val engine = FakePlaybackEngine()
        val ticker = FakePlaybackTicker()
        val clock = FakePartyClock()
        val holdSleeper = ManualPartySleeper()
        val viewModel = createViewModel(
            session = session,
            gateway = gateway,
            engine = engine,
            ticker = ticker,
            sleeper = holdSleeper,
            clock = clock
        )
        viewModel.load("party-1")
        viewModel.uiState.awaitState { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PartyLivePhase.Ready }

        viewModel.seekTo(50.0)
        viewModel.uiState.awaitState {
            gateway.controlRequests.any { it.second == PartyControlAction.Seek(50.0) }
        }
        clock.nowMillis = 5_000L
        ticker.tick()
        val held = viewModel.uiState.awaitState { it.positionSeconds == 50.0 }
        assertEquals(50.0, held.positionSeconds, 0.0)

        emitTransport(stream, position = 49.5, playing = true)
        viewModel.uiState.awaitState { engine.seekCalls.isNotEmpty() }
        ticker.tick()
        viewModel.uiState.awaitState { it.positionSeconds != 50.0 }

        viewModel.seekTo(80.0)
        viewModel.uiState.awaitState { it.positionSeconds == 80.0 }
        clock.nowMillis = 16_000L
        ticker.tick()
        viewModel.uiState.awaitState { it.positionSeconds != 80.0 }

        gateway.controlHandler = { _, _ -> throw MarinerError.Server(500) }
        viewModel.seekTo(15.0)
        val failed = viewModel.uiState.awaitState { it.actionError != null }
        assertEquals(context.getString(R.string.errors_requestFailed), failed.actionError)
        assertFalse(failed.positionSeconds == 15.0)
    }

    @Test
    fun `controls are busy gated and server echo is the playback source of truth`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        val stream = MutableSharedFlow<SseStreamEvent>(extraBufferCapacity = 16)
        gateway.partyEventsHandler = { stream }
        val engine = FakePlaybackEngine()
        val gate = CompletableDeferred<Unit>()
        gateway.controlHandler = { _, _ -> gate.await() }
        val viewModel = createViewModel(session, gateway, engine = engine)
        viewModel.load("party-1")
        viewModel.uiState.awaitState { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PartyLivePhase.Ready }

        viewModel.togglePlayback()
        assertTrue(viewModel.uiState.value.controlPending)
        viewModel.togglePlayback()
        viewModel.seekTo(40.0)
        viewModel.skip(10.0)
        assertEquals(1, gateway.controlRequests.size)
        assertTrue(gateway.controlRequests.single().second is PartyControlAction.Pause)
        assertTrue(viewModel.uiState.value.controlPending)
        assertEquals(0, engine.pauseCalls)
        assertEquals(0, engine.playCalls)

        gate.complete(Unit)
        viewModel.uiState.awaitState { !it.controlPending }
        assertNull(viewModel.uiState.value.actionError)
        assertEquals(0, engine.pauseCalls)
        emitTransport(stream, position = 30.0, playing = false)
        viewModel.uiState.awaitState { engine.pauseCalls == 1 }
        assertEquals(0, engine.playCalls)
    }

    @Test
    fun `control 401 routes session expiry once`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        gateway.partyEventsHandler = { suspendedStream() }
        gateway.controlHandler = { _, _ -> throw MarinerError.Unauthorized() }
        val engine = FakePlaybackEngine()
        val viewModel = createViewModel(session, gateway, engine = engine)
        viewModel.load("party-1")
        viewModel.uiState.awaitState { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PartyLivePhase.Ready }

        viewModel.togglePlayback()
        viewModel.uiState.awaitState { session.sessionState.value == null }
        assertEquals(1, session.unauthorizedCalls)
    }

    @Test
    fun `background pauses local player keeps membership and foreground resyncs transport`() =
        runTest {
            val session = FakeSessionGateway(testSession())
            val gateway = FakePartyGateway()
            gateway.partyEventsHandler = { suspendedStream() }
            val engine = FakePlaybackEngine()
            val viewModel = createViewModel(session, gateway, engine = engine)
            viewModel.load("party-1")
            viewModel.uiState.awaitState { engine.prepares.size == 1 }
            engine.emit(PlaybackEngineEvent.Ready)
            viewModel.uiState.awaitState { it.phase == PartyLivePhase.Ready }

            viewModel.onBackground()
            assertEquals(1, engine.pauseCalls)
            assertTrue(gateway.leaveRequests.isEmpty())

            val requestsBefore = gateway.partyRequests.size
            gateway.partyHandler = {
                samplePartyDetail(
                    state = PartyState.Live,
                    transport = samplePartyTransport(positionSeconds = 40.0, playing = true)
                )
            }
            viewModel.onForeground()
            viewModel.uiState.awaitState { gateway.partyRequests.size > requestsBefore }
            viewModel.uiState.awaitState { engine.playCalls >= 1 }
            assertTrue(gateway.leaveRequests.isEmpty())
        }

    @Test
    fun `foreground refetch shows not member and ended states`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        gateway.partyEventsHandler = { suspendedStream() }
        val engine = FakePlaybackEngine()
        val viewModel = createViewModel(session, gateway, engine = engine)
        viewModel.load("party-1")
        viewModel.uiState.awaitState { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PartyLivePhase.Ready }

        run {
            viewModel.onBackground()
            gateway.partyHandler = {
                samplePartyDetail(
                    state = PartyState.Live,
                    seats = listOf(samplePartySeat(userId = "user-2", name = "Bob"))
                )
            }
            viewModel.onForeground()
            val failed = viewModel.uiState.awaitState { it.phase is PartyLivePhase.Failed }
            assertEquals(
                context.getString(R.string.party_notAMember),
                (failed.phase as PartyLivePhase.Failed).message
            )
        }

        val session2 = FakeSessionGateway(testSession())
        val gateway2 = FakePartyGateway()
        gateway2.partyEventsHandler = { suspendedStream() }
        val engine2 = FakePlaybackEngine()
        val viewModel2 = createViewModel(session2, gateway2, engine = engine2)
        viewModel2.load("party-1")
        viewModel2.uiState.awaitState { engine2.prepares.size == 1 }
        engine2.emit(PlaybackEngineEvent.Ready)
        viewModel2.uiState.awaitState { it.phase == PartyLivePhase.Ready }
        viewModel2.onBackground()
        gateway2.partyHandler = { samplePartyDetail(state = PartyState.Live, transport = null) }
        viewModel2.onForeground()
        viewModel2.uiState.awaitState { it.phase is PartyLivePhase.Ended }
    }

    @Test
    fun `ended access lost room removed and engine failures map to overlays without crash`() =
        runTest {
            val endedSession = FakeSessionGateway(testSession())
            val endedGateway = FakePartyGateway()
            val endedStream = MutableSharedFlow<SseStreamEvent>(extraBufferCapacity = 16)
            endedGateway.partyEventsHandler = { endedStream }
            val engine = FakePlaybackEngine()
            val ended = createViewModel(endedSession, endedGateway, engine = engine)
            ended.load("party-1")
            ended.uiState.awaitState { engine.prepares.size == 1 }
            engine.emit(PlaybackEngineEvent.Ready)
            ended.uiState.awaitState { it.phase == PartyLivePhase.Ready }
            endedStream.tryEmit(
                roomFrame("party.ended", """{"event":"party.ended","reason":"stream_failed"}""")
            )
            val endedState = ended.uiState.awaitState { it.phase is PartyLivePhase.Ended }
            assertEquals(
                PartyEndReason.StreamFailed,
                (endedState.phase as PartyLivePhase.Ended).reason
            )

            val lostGateway = FakePartyGateway()
            val lostStream = MutableSharedFlow<SseStreamEvent>(extraBufferCapacity = 16)
            lostGateway.partyEventsHandler = { lostStream }
            val lostEngine = FakePlaybackEngine()
            val lost =
                createViewModel(FakeSessionGateway(testSession()), lostGateway, engine = lostEngine)
            lost.load("party-1")
            lost.uiState.awaitState { lostEngine.prepares.size == 1 }
            lostEngine.emit(PlaybackEngineEvent.Ready)
            lost.uiState.awaitState { it.phase == PartyLivePhase.Ready }
            lostStream.tryEmit(
                roomFrame(
                    "party.updated",
                    """{"event":"party.updated","state":"live","seats":[
                        {"user_id":"user-2","display_name":"Bob","ready":false,"connected":true}
                    ],"transport":null}"""
                )
            )
            val lostState = lost.uiState.awaitState { it.phase is PartyLivePhase.Failed }
            assertEquals(
                context.getString(R.string.party_notAMember),
                (lostState.phase as PartyLivePhase.Failed).message
            )

            val removedGateway = FakePartyGateway()
            var partyCalls = 0
            removedGateway.partyHandler = {
                partyCalls += 1
                if (partyCalls == 1) {
                    samplePartyDetail(state = PartyState.Live)
                } else {
                    throw MarinerError.Server(404)
                }
            }
            removedGateway.partyEventsHandler = { flow { throw MarinerError.Server(404) } }
            val removed =
                createViewModel(
                    FakeSessionGateway(testSession()),
                    removedGateway,
                    engine = FakePlaybackEngine()
                )
            removed.load("party-1")
            val removedState = removed.uiState.awaitState { it.phase is PartyLivePhase.Ended }
            assertEquals(
                PartyEndReason.ItemCompleted,
                (removedState.phase as PartyLivePhase.Ended).reason
            )

            val engineSession = FakeSessionGateway(testSession())
            val engineGateway = FakePartyGateway()
            engineGateway.partyEventsHandler = { suspendedStream() }
            val failedEngine = FakePlaybackEngine()
            val engineFailed = createViewModel(engineSession, engineGateway, engine = failedEngine)
            engineFailed.load("party-1")
            engineFailed.uiState.awaitState { failedEngine.prepares.size == 1 }
            failedEngine.emit(PlaybackEngineEvent.Ready)
            engineFailed.uiState.awaitState { it.phase == PartyLivePhase.Ready }
            failedEngine.emit(PlaybackEngineEvent.Failed(statusCode = 500))
            val failed = engineFailed.uiState.awaitState { it.phase is PartyLivePhase.Failed }
            assertEquals(
                context.getString(R.string.errors_requestFailed),
                (failed.phase as PartyLivePhase.Failed).message
            )
        }

    @Test
    fun `engine ended does not auto play another item and unauthorized routes expiry`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        gateway.partyEventsHandler = { suspendedStream() }
        val engine = FakePlaybackEngine()
        val viewModel = createViewModel(session, gateway, engine = engine)
        viewModel.load("party-1")
        viewModel.uiState.awaitState { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PartyLivePhase.Ready }
        engine.emit(PlaybackEngineEvent.Ended)
        val ended = viewModel.uiState.awaitState { it.phase is PartyLivePhase.PlaybackEnded }
        assertEquals(1, engine.prepares.size)
        assertEquals(PartyLivePhase.PlaybackEnded, ended.phase)

        val session2 = FakeSessionGateway(testSession())
        val gateway2 = FakePartyGateway()
        gateway2.partyEventsHandler = { suspendedStream() }
        val engine2 = FakePlaybackEngine()
        val unauthorized = createViewModel(session2, gateway2, engine = engine2)
        unauthorized.load("party-1")
        unauthorized.uiState.awaitState { engine2.prepares.size == 1 }
        engine2.emit(PlaybackEngineEvent.Ready)
        unauthorized.uiState.awaitState { it.phase == PartyLivePhase.Ready }
        engine2.emit(PlaybackEngineEvent.Failed(unauthorized = true))
        unauthorized.uiState.awaitState { session2.sessionState.value == null }
        assertEquals(1, session2.unauthorizedCalls)
    }

    @Test
    fun `leave best effort calls leaveParty and tears down while close after end does not leave`() =
        runTest {
            val session = FakeSessionGateway(testSession())
            val gateway = FakePartyGateway()
            gateway.partyEventsHandler = { suspendedStream() }
            val engine = FakePlaybackEngine()
            val viewModel = createViewModel(session, gateway, engine = engine)
            viewModel.load("party-1")
            viewModel.uiState.awaitState { engine.prepares.size == 1 }
            engine.emit(PlaybackEngineEvent.Ready)
            viewModel.uiState.awaitState { it.phase == PartyLivePhase.Ready }

            viewModel.leaveAndClose()
            val closed = viewModel.uiState.awaitState { it.isClosed }
            assertTrue(closed.isClosed)
            assertEquals(listOf("party-1"), gateway.leaveRequests)
            assertTrue(engine.releaseCount >= 1)

            val gateway2 = FakePartyGateway()
            gateway2.partyEventsHandler = { suspendedStream() }
            val engine2 = FakePlaybackEngine()
            val ended = createViewModel(session, gateway2, engine = engine2)
            ended.load("party-1")
            ended.uiState.awaitState { engine2.prepares.size == 1 }
            ended.closeAfterEnd()
            ended.uiState.awaitState { it.isClosed }
            assertTrue(gateway2.leaveRequests.isEmpty())
        }

    @Test
    fun `shared subtitle selection sends normalized control and observes session echo`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        val stream = MutableSharedFlow<SseStreamEvent>(extraBufferCapacity = 16)
        gateway.partyEventsHandler = { stream }
        gateway.subtitlesHandler = {
            listOf(
                PlaybackSubtitleTrack(
                    id = "pgs-1",
                    mediaItemId = "item-1",
                    format = "hdmv_pgs_subtitle",
                    servable = false,
                    burnable = true,
                    language = "en",
                    title = "English"
                )
            )
        }
        val engine = FakePlaybackEngine()
        val sleeper = ManualPartySleeper()
        val viewModel = createViewModel(session, gateway, engine = engine, sleeper = sleeper)
        viewModel.load("party-1")
        viewModel.uiState.awaitState { engine.prepares.size == 1 }
        viewModel.uiState.awaitState {
            it.subtitles.phase == PartySubtitleDiscoveryPhase.Loaded
        }
        assertEquals(
            listOf("pgs-1"),
            viewModel.uiState.value.subtitles.burnableTracks.map {
                it.id
            }
        )

        viewModel.selectSharedSubtitle("pgs-1")
        viewModel.uiState.awaitState { it.subtitles.isUpdating }
        assertEquals(
            PartyControlAction.SetSubtitle("pgs-1"),
            gateway.controlRequests.last().second
        )
        assertEquals("pgs-1", viewModel.uiState.value.subtitles.effectiveTrackId)

        stream.tryEmit(
            roomFrame(
                "party.transport",
                transportJson(
                    sessionId = "party-session-1",
                    startSeconds = 10.0,
                    position = 30.0,
                    playing = true,
                    subtitleTrackId = "pgs-1"
                )
            )
        )
        val updated = viewModel.uiState.awaitState {
            it.subtitles.sharedTrackId == "pgs-1" && !it.subtitles.isUpdating
        }
        assertEquals("pgs-1", updated.subtitles.effectiveTrackId)

        viewModel.clearSharedSubtitle()
        viewModel.uiState.awaitState { it.subtitles.isUpdating }
        assertEquals(PartyControlAction.SetSubtitle(null), gateway.controlRequests.last().second)
        stream.tryEmit(
            roomFrame(
                "party.transport",
                transportJson(
                    sessionId = "party-session-1",
                    startSeconds = 10.0,
                    position = 30.0,
                    playing = true,
                    subtitleTrackId = null
                )
            )
        )
        viewModel.uiState.awaitState { it.subtitles.sharedTrackId == null }
    }

    @Test
    fun `chat events update unread toasts and reactions and opening chat clears them`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        val stream = MutableSharedFlow<SseStreamEvent>(extraBufferCapacity = 16)
        gateway.partyEventsHandler = { stream }
        val engine = FakePlaybackEngine()
        val viewModel = createViewModel(session, gateway, engine = engine)
        viewModel.load("party-1")
        viewModel.uiState.awaitState { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PartyLivePhase.Ready }

        stream.tryEmit(
            roomFrame(
                "party.chat",
                """{"event":"party.chat","message":{"id":1,"kind":"text",
                    "user_id":"user-2","display_name":"Bob","body":"Hi"}}"""
            )
        )
        val text = viewModel.uiState.awaitState { it.chat.unreadCount == 1 }
        assertEquals(1, text.chat.toasts.size)

        stream.tryEmit(
            roomFrame(
                "party.chat",
                """{"event":"party.chat","message":{"id":2,"kind":"reaction",
                    "user_id":"user-2","display_name":"Bob","body":"\uD83D\uDD25"}}"""
            )
        )
        val reaction = viewModel.uiState.awaitState { it.chat.visibleReactions.isNotEmpty() }
        assertEquals(1, reaction.chat.unreadCount)
        assertEquals(1, reaction.chat.toasts.size)

        viewModel.onChatOpenChanged(true)
        val open = viewModel.uiState.awaitState { it.chat.unreadCount == 0 }
        assertTrue(open.chat.toasts.isEmpty())

        viewModel.onChatDraftChanged("Hello")
        viewModel.sendChat()
        viewModel.uiState.awaitState {
            gateway.chatRequests.any { it.second == PartyChatKind.Text && it.third == "Hello" }
        }
    }

    @Test
    fun `background during initial load fences room stream and subtitles and foreground reloads`() =
        runTest {
            val session = FakeSessionGateway(testSession())
            val gateway = FakePartyGateway()
            val engine = FakePlaybackEngine()
            val firstStarted = CompletableDeferred<Unit>()
            val firstGate = CompletableDeferred<Unit>()
            var partyCalls = 0
            var streamCalls = 0
            gateway.partyHandler = {
                partyCalls += 1
                if (partyCalls == 1) {
                    firstStarted.complete(Unit)
                    firstGate.await()
                }
                samplePartyDetail(state = PartyState.Live)
            }
            gateway.partyEventsHandler = {
                streamCalls += 1
                suspendedStream()
            }
            val viewModel = createViewModel(session, gateway, engine = engine)
            viewModel.load("party-1")
            firstStarted.await()
            viewModel.onBackground()
            firstGate.complete(Unit)
            runCurrent()
            assertEquals(0, streamCalls)
            assertTrue(gateway.subtitleRequests.isEmpty())
            assertTrue(engine.prepares.isEmpty())
            assertTrue(viewModel.uiState.value.chat.messages.isEmpty())

            viewModel.onForeground()
            viewModel.uiState.awaitState { engine.prepares.size == 1 }
            assertEquals(2, partyCalls)
            assertEquals(1, streamCalls)
            assertEquals(1, gateway.subtitleRequests.size)
            viewModel.onBackground()
        }

    @Test
    fun `background during re-mint pauses old player and foreground reattaches`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        val stream = MutableSharedFlow<SseStreamEvent>(extraBufferCapacity = 16)
        gateway.partyEventsHandler = { stream }
        val engine = FakePlaybackEngine()
        val newStatusStarted = CompletableDeferred<Unit>()
        val newStatusGate = CompletableDeferred<Unit>()
        gateway.hlsStatusHandler = { url ->
            if (url.contains("party-session-2")) {
                newStatusStarted.complete(Unit)
                newStatusGate.await()
            }
            200
        }
        val viewModel = createViewModel(session, gateway, engine = engine)
        viewModel.load("party-1")
        viewModel.uiState.awaitState { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PartyLivePhase.Ready }
        assertTrue(engine.playing)

        stream.tryEmit(
            roomFrame(
                "party.transport",
                transportJson(
                    sessionId = "party-session-2",
                    startSeconds = 20.0,
                    position = 35.0,
                    playing = true
                )
            )
        )
        newStatusStarted.await()
        assertTrue(engine.pauseCalls >= 1)
        assertFalse(engine.playing)

        viewModel.onBackground()
        assertFalse(engine.playing)
        newStatusGate.complete(Unit)
        runCurrent()
        assertEquals(1, engine.prepares.size)
        gateway.partyHandler = {
            samplePartyDetail(
                state = PartyState.Live,
                transport = samplePartyTransport(
                    positionSeconds = 35.0,
                    session = samplePartySession("party-session-2", startSeconds = 20.0)
                )
            )
        }

        viewModel.onForeground()
        viewModel.uiState.awaitState { engine.prepares.size == 2 }
        assertEquals(2, engine.prepares.size)
        assertTrue(engine.prepares.last().request.source.url.contains("party-session-2"))
        viewModel.onBackground()
    }

    @Test
    fun `engine ready while backgrounded reconciles playback on foreground`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        gateway.partyEventsHandler = { suspendedStream() }
        val engine = FakePlaybackEngine()
        val viewModel = createViewModel(session, gateway, engine = engine)
        viewModel.load("party-1")
        viewModel.uiState.awaitState { engine.prepares.size == 1 }
        assertTrue(engine.playing)

        viewModel.onBackground()
        assertFalse(engine.playing)
        engine.emit(PlaybackEngineEvent.Ready)

        viewModel.onForeground()
        viewModel.uiState.awaitState { engine.playCalls >= 1 }
        val ready = viewModel.uiState.awaitState { it.phase == PartyLivePhase.Ready }
        assertTrue(ready.isPlaying)
        assertTrue(engine.playing)
        viewModel.onBackground()
    }

    @Test
    fun `engine ended while backgrounded stays ended across foreground and ignores heartbeats`() =
        runTest {
            val session = FakeSessionGateway(testSession())
            val gateway = FakePartyGateway()
            val stream = MutableSharedFlow<SseStreamEvent>(extraBufferCapacity = 16)
            gateway.partyEventsHandler = { stream }
            val engine = FakePlaybackEngine()
            val viewModel = createViewModel(session, gateway, engine = engine)
            viewModel.load("party-1")
            viewModel.uiState.awaitState { engine.prepares.size == 1 }
            engine.emit(PlaybackEngineEvent.Ready)
            viewModel.uiState.awaitState { it.phase == PartyLivePhase.Ready }

            viewModel.onBackground()
            engine.emit(PlaybackEngineEvent.Ended)
            val ended = viewModel.uiState.awaitState { it.phase == PartyLivePhase.PlaybackEnded }
            assertFalse(ended.isPlaying)
            assertFalse(ended.isSynced)

            viewModel.onForeground()
            viewModel.uiState.awaitState { gateway.partyRequests.size >= 2 }
            runCurrent()
            emitTransport(stream, position = 60.0, playing = true)
            viewModel.uiState.awaitState { it.phase == PartyLivePhase.PlaybackEnded }
            assertTrue(engine.seekCalls.isEmpty())
            assertEquals(0, engine.playCalls)
            assertEquals(PartyLivePhase.PlaybackEnded, viewModel.uiState.value.phase)
            viewModel.onBackground()
        }

    @Test
    fun `engine 404 while live resyncs re-mints and reattaches the fresh transport session`() =
        runTest {
            val session = FakeSessionGateway(testSession())
            val gateway = FakePartyGateway()
            val stream = MutableSharedFlow<SseStreamEvent>(extraBufferCapacity = 16)
            gateway.partyEventsHandler = { stream }
            var partyCalls = 0
            gateway.partyHandler = {
                partyCalls += 1
                if (partyCalls == 1) {
                    samplePartyDetail(
                        state = PartyState.Live,
                        transport = samplePartyTransport(session = samplePartySession("s-1"))
                    )
                } else {
                    samplePartyDetail(
                        state = PartyState.Live,
                        transport = samplePartyTransport(
                            positionSeconds = 30.0,
                            session = samplePartySession("s-2", startSeconds = 20.0)
                        )
                    )
                }
            }
            val engine = FakePlaybackEngine()
            val viewModel = createViewModel(session, gateway, engine = engine)
            viewModel.load("party-1")
            viewModel.uiState.awaitState { engine.prepares.size == 1 }
            engine.emit(PlaybackEngineEvent.Ready)
            viewModel.uiState.awaitState { it.phase == PartyLivePhase.Ready }
            val streamStarts = gateway.partyEventLastIds.size

            engine.emit(PlaybackEngineEvent.Failed(statusCode = 404))
            viewModel.uiState.awaitState { engine.prepares.size == 2 }
            assertEquals(streamStarts, gateway.partyEventLastIds.size)
            assertTrue(
                engine.prepares.last().request.source.url.contains("s-2/master.m3u8")
            )
            engine.emit(PlaybackEngineEvent.Ready)
            val ready = viewModel.uiState.awaitState { it.phase == PartyLivePhase.Ready }
            assertEquals("s-2", ready.detail?.transport?.session?.sessionId)
            assertTrue(gateway.leaveRequests.isEmpty())
            viewModel.onBackground()
        }

    @Test
    fun `engine 404 with gone detail resync ends the party`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        gateway.partyEventsHandler = { suspendedStream() }
        var partyCalls = 0
        gateway.partyHandler = {
            partyCalls += 1
            if (partyCalls == 1) {
                samplePartyDetail(state = PartyState.Live)
            } else {
                throw MarinerError.Server(404, code = "not_found")
            }
        }
        val engine = FakePlaybackEngine()
        val viewModel = createViewModel(session, gateway, engine = engine)
        viewModel.load("party-1")
        viewModel.uiState.awaitState { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PartyLivePhase.Ready }

        engine.emit(PlaybackEngineEvent.Failed(statusCode = 404))
        val ended = viewModel.uiState.awaitState { it.phase is PartyLivePhase.Ended }
        assertEquals(
            PartyEndReason.ItemCompleted,
            (ended.phase as PartyLivePhase.Ended).reason
        )
        viewModel.onBackground()
    }

    @Test
    fun `non-404 playback failure offers retry and retry reloads and plays again`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        gateway.partyEventsHandler = { suspendedStream() }
        val engine = FakePlaybackEngine()
        val viewModel = createViewModel(session, gateway, engine = engine)
        viewModel.load("party-1")
        viewModel.uiState.awaitState { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PartyLivePhase.Ready }

        engine.emit(PlaybackEngineEvent.Failed(statusCode = 500))
        val failed = viewModel.uiState.awaitState { it.phase is PartyLivePhase.Failed }
        val phase = failed.phase as PartyLivePhase.Failed
        assertTrue(phase.canRetry)
        assertEquals(context.getString(R.string.errors_requestFailed), phase.message)

        viewModel.retry()
        viewModel.uiState.awaitState { engine.prepares.size == 2 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PartyLivePhase.Ready }
        assertEquals(2, engine.prepares.size)
        viewModel.onBackground()
    }

    @Test
    fun `natural end stops same-session drift and a new session clears ended`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        val stream = MutableSharedFlow<SseStreamEvent>(extraBufferCapacity = 16)
        gateway.partyEventsHandler = { stream }
        val engine = FakePlaybackEngine()
        val viewModel = createViewModel(session, gateway, engine = engine)
        viewModel.load("party-1")
        viewModel.uiState.awaitState { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PartyLivePhase.Ready }

        engine.emit(PlaybackEngineEvent.Ended)
        viewModel.uiState.awaitState { it.phase == PartyLivePhase.PlaybackEnded }
        emitTransport(stream, position = 60.0, playing = true)
        emitTransport(stream, position = 80.0, playing = false)
        runCurrent()
        assertEquals(PartyLivePhase.PlaybackEnded, viewModel.uiState.value.phase)
        assertTrue(engine.seekCalls.isEmpty())
        assertEquals(0, engine.playCalls)
        assertEquals(0, engine.pauseCalls)

        stream.tryEmit(
            roomFrame(
                "party.transport",
                transportJson(
                    sessionId = "party-session-2",
                    startSeconds = 0.0,
                    position = 10.0,
                    playing = true
                )
            )
        )
        viewModel.uiState.awaitState { engine.prepares.size == 2 }
        assertTrue(engine.prepares.last().request.source.url.contains("party-session-2"))
        viewModel.onBackground()
    }

    @Test
    fun `authoritative position beyond known duration marks the session ended`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        val stream = MutableSharedFlow<SseStreamEvent>(extraBufferCapacity = 16)
        gateway.partyEventsHandler = { stream }
        val engine = FakePlaybackEngine()
        val viewModel = createViewModel(session, gateway, engine = engine)
        viewModel.load("party-1")
        viewModel.uiState.awaitState { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PartyLivePhase.Ready }

        emitTransport(stream, position = 120.0, playing = true)
        viewModel.uiState.awaitState { it.phase == PartyLivePhase.PlaybackEnded }
        assertTrue(engine.seekCalls.isEmpty())
        assertFalse(viewModel.uiState.value.isSynced)
        viewModel.onBackground()
    }

    @Test
    fun `terminal party state guards chat reactions controls and shared subtitles`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        val stream = MutableSharedFlow<SseStreamEvent>(extraBufferCapacity = 16)
        gateway.partyEventsHandler = { stream }
        gateway.subtitlesHandler = {
            listOf(
                PlaybackSubtitleTrack(
                    id = "pgs-1",
                    mediaItemId = "item-1",
                    format = "hdmv_pgs_subtitle",
                    servable = false,
                    burnable = true
                )
            )
        }
        val engine = FakePlaybackEngine()
        val viewModel = createViewModel(session, gateway, engine = engine)
        viewModel.load("party-1")
        viewModel.uiState.awaitState { engine.prepares.size == 1 }
        viewModel.uiState.awaitState {
            it.subtitles.phase == PartySubtitleDiscoveryPhase.Loaded
        }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PartyLivePhase.Ready }

        engine.emit(PlaybackEngineEvent.Ended)
        viewModel.uiState.awaitState { it.phase == PartyLivePhase.PlaybackEnded }
        viewModel.onChatDraftChanged("blocked")
        viewModel.sendChat()
        viewModel.sendReaction("\uD83D\uDD25")
        viewModel.selectSharedSubtitle("pgs-1")
        viewModel.clearSharedSubtitle()
        viewModel.retrySharedSubtitles()
        viewModel.togglePlayback()
        viewModel.seekTo(30.0)
        runCurrent()
        assertTrue(gateway.chatRequests.isEmpty())
        assertTrue(gateway.controlRequests.isEmpty())
        assertEquals(PartyLivePhase.PlaybackEnded, viewModel.uiState.value.phase)
        viewModel.onBackground()
    }

    @Test
    fun `background during a pending chat send restores the text draft`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        gateway.partyEventsHandler = { suspendedStream() }
        val chatGate = CompletableDeferred<Unit>()
        gateway.chatHandler = { _, _, _ -> chatGate.await() }
        val engine = FakePlaybackEngine()
        val viewModel = createViewModel(session, gateway, engine = engine)
        viewModel.load("party-1")
        viewModel.uiState.awaitState { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PartyLivePhase.Ready }

        viewModel.onChatDraftChanged("Pending message")
        viewModel.sendChat()
        viewModel.uiState.awaitState { it.chat.pendingCount == 1 }
        assertEquals("", viewModel.uiState.value.chat.draft)

        viewModel.onBackground()
        val restored = viewModel.uiState.awaitState { it.chat.draft == "Pending message" }
        assertEquals(0, restored.chat.pendingCount)
        assertEquals(1, gateway.chatRequests.size)
        chatGate.complete(Unit)
    }

    @Test
    fun `leave survives ViewModelStore clear while request is pending`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        gateway.partyEventsHandler = { suspendedStream() }
        val leaveGate = CompletableDeferred<Unit>()
        val leaveFinished = CompletableDeferred<Unit>()
        gateway.leaveHandler = {
            leaveGate.await()
            leaveFinished.complete(Unit)
        }
        val engine = FakePlaybackEngine()
        val leaveScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val viewModel = createViewModel(
            session,
            gateway,
            engine = engine,
            leaveDispatcher = PartyLeaveDispatcher(gateway, session, leaveScope)
        )
        val store = androidx.lifecycle.ViewModelStore()
        val owner = object : androidx.lifecycle.ViewModelStoreOwner {
            override val viewModelStore: androidx.lifecycle.ViewModelStore = store
        }
        val provider = androidx.lifecycle.ViewModelProvider(
            owner,
            object : androidx.lifecycle.ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T =
                    viewModel as T
            }
        )
        provider[PartyLiveViewModel::class.java]
        viewModel.load("party-1")
        viewModel.uiState.awaitState { engine.prepares.size == 1 }

        viewModel.leaveAndClose()
        val closed = viewModel.uiState.awaitState { it.isClosed }
        assertTrue(closed.isClosed)
        assertEquals(listOf("party-1"), gateway.leaveRequests)
        assertFalse(leaveFinished.isCompleted)

        store.clear()
        leaveGate.complete(Unit)
        leaveFinished.await()
        assertTrue(leaveFinished.isCompleted)
    }

    @Test
    fun `failed member close leaves while ended background and gone close do not`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        gateway.partyEventsHandler = { suspendedStream() }
        val engine = FakePlaybackEngine()
        val viewModel = createViewModel(session, gateway, engine = engine)
        viewModel.load("party-1")
        viewModel.uiState.awaitState { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PartyLivePhase.Ready }

        viewModel.onBackground()
        assertTrue(gateway.leaveRequests.isEmpty())
        viewModel.onForeground()
        viewModel.uiState.awaitState { engine.playCalls >= 1 }
        engine.emit(PlaybackEngineEvent.Failed(statusCode = 500))
        viewModel.uiState.awaitState { it.phase is PartyLivePhase.Failed }
        viewModel.closeAfterEnd()
        viewModel.uiState.awaitState { it.isClosed }
        assertEquals(listOf("party-1"), gateway.leaveRequests)

        val endedGateway = FakePartyGateway()
        val endedStream = MutableSharedFlow<SseStreamEvent>(extraBufferCapacity = 8)
        endedGateway.partyEventsHandler = { endedStream }
        val endedEngine = FakePlaybackEngine()
        val ended = createViewModel(
            FakeSessionGateway(testSession()),
            endedGateway,
            engine = endedEngine
        )
        ended.load("party-1")
        ended.uiState.awaitState { endedEngine.prepares.size == 1 }
        endedEngine.emit(PlaybackEngineEvent.Ready)
        ended.uiState.awaitState { it.phase == PartyLivePhase.Ready }
        endedStream.tryEmit(
            roomFrame("party.ended", """{"event":"party.ended","reason":"stream_failed"}""")
        )
        ended.uiState.awaitState { it.phase is PartyLivePhase.Ended }
        ended.closeAfterEnd()
        ended.uiState.awaitState { it.isClosed }
        assertTrue(endedGateway.leaveRequests.isEmpty())
    }

    private suspend fun emitTransport(
        stream: MutableSharedFlow<SseStreamEvent>,
        position: Double,
        playing: Boolean,
        pausedBy: PartyMember? = null,
        sessionId: String = "party-session-1",
        subtitleTrackId: String? = null
    ) {
        stream.tryEmit(
            roomFrame(
                "party.transport",
                transportJson(
                    sessionId = sessionId,
                    startSeconds = 10.0,
                    position = position,
                    playing = playing,
                    pausedBy = pausedBy,
                    subtitleTrackId = subtitleTrackId
                )
            )
        )
    }

    private fun transportJson(
        sessionId: String,
        startSeconds: Double,
        position: Double,
        playing: Boolean,
        pausedBy: PartyMember? = null,
        subtitleTrackId: String? = null
    ): String {
        val paused = pausedBy?.let {
            """{"user_id":"${it.userId}","display_name":"${it.displayName}","avatar_key":null}"""
        } ?: "null"
        val subtitle = subtitleTrackId?.let { "\"$it\"" } ?: "null"
        return """{"event":"party.transport","transport":{"playing":$playing,
            "position_seconds":$position,"paused_by":$paused,
            "session":{"session_id":"$sessionId","session_start_seconds":$startSeconds,
            "tier_names":["720p"],"subtitle_track_id":$subtitle}}}"""
    }

    private fun suspendedStream() = flow<SseStreamEvent> {
        emit(SseStreamEvent.Connected(reconnected = false))
        kotlinx.coroutines.awaitCancellation()
    }

    private fun createViewModel(
        session: FakeSessionGateway,
        gateway: FakePartyGateway,
        engine: FakePlaybackEngine = FakePlaybackEngine(),
        ticker: FakePlaybackTicker = FakePlaybackTicker(),
        sleeper: PartySleeper = FakePartySleeper(),
        clock: PartyClock = FakePartyClock(),
        timing: PartyTiming = PartyTiming(),
        leaveDispatcher: PartyLeaveDispatcher = PartyLeaveDispatcher(
            gateway,
            session,
            CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        ),
        preferencesSource: blue.mariner.mariner.preferences.PlaybackPreferencesSource =
            blue.mariner.mariner.playback.FakePlaybackPreferencesSource()
    ): PartyLiveViewModel = PartyLiveViewModel(
        sessionGateway = session,
        partyGateway = gateway,
        engine = engine,
        ticker = ticker,
        errorMessages = MarinerErrorMessages(context),
        sleeper = sleeper,
        timing = timing,
        clock = clock,
        leaveDispatcher = leaveDispatcher,
        preferencesSource = preferencesSource,
        context = context
    )
}
