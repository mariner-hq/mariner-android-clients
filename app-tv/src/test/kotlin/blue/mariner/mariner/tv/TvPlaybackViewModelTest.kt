package blue.mariner.mariner.tv

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.AudioTrackResponse
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PlaybackSyncResponse
import blue.mariner.mariner.core.playback.EpisodeAction
import blue.mariner.mariner.core.playback.EpisodeNavigationState
import blue.mariner.mariner.core.playback.PlaybackCapabilities
import blue.mariner.mariner.core.playback.PlaybackEngineEvent as TvPlaybackEngineEvent
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackReason
import blue.mariner.mariner.core.session.SessionNotice
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.tv.error.TvErrorMessages
import blue.mariner.mariner.tv.playback.TvPlaybackChanges
import blue.mariner.mariner.tv.playback.TvPlaybackClientSessionIdProvider
import blue.mariner.mariner.tv.playback.TvPlaybackUiPhase
import blue.mariner.mariner.tv.playback.TvPlaybackViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TvPlaybackViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `TV audio description survives replacement seek and foreground without another launch`() =
        runTest {
            val gateway = pendingHlsGateway()
            gateway.technicalInfoHandler = {
                sampleTvTechnicalInfo(container = "unsupported").copy(
                    audioTracks = listOf(
                        AudioTrackResponse(3),
                        AudioTrackResponse(19, language = "fr", visualImpaired = true)
                    ),
                    preferredAudioIndex = 3,
                    hlsAudioSelection = true
                )
            }
            gateway.snapshot = PlaybackSyncResponse(
                1,
                "user-1",
                1,
                sampleTvPlaybackState(positionSeconds = 30.0),
                "current",
                true,
                "launch"
            )
            val engine = FakeTvPlaybackEngine()
            val player = createTvPlaybackViewModel(context, gateway = gateway, engine = engine)
            player.loadAndAwaitPrepare(engine, "HLS")
            val ready = player.emitReadyAndAwaitState(engine)
            engine.positionMs = 6_750
            player.switchAudio(ready.nativeOptions.single { it.selected })
            player.switchAudio(ready.nativeOptions.single { it.audioDescription })
            awaitTvCondition { engine.prepares.size == 2 }
            assertTrue(engine.prepares.last().playWhenReady)
            val switched = player.emitReadyAndAwaitState(engine)
            assertEquals(19L, switched.nativeOptions.single { it.selected }.serverAudioIndex)
            player.togglePlayPause()
            player.seekTo(10_000)
            awaitTvCondition { engine.prepares.size == 3 }
            engine.positionMs = 0
            player.emitReadyAndAwaitState(engine)
            player.onBackground()
            player.onForeground()
            awaitTvCondition { engine.prepares.size == 4 }
            assertFalse(engine.prepares.last().playWhenReady)
            val requests = gateway.startHlsRequests
            assertEquals(listOf(3L, 19L, 19L, 19L), requests.map { it.audioIndex })
            assertEquals(listOf(30.0, 36.75, 10.0, 10.0), requests.map { it.startSeconds })
            assertEquals(listOf(true), gateway.launches)
            assertEquals(3, gateway.endHlsRequests.size)
        }

    @Test
    fun `late final after same viewer signs in again cannot invalidate Home`() = runTest {
        val session = TvExpiryFixture()
        val gateway = FakeTvGateway()
        val engine = FakeTvPlaybackEngine()
        val changes = TvPlaybackChanges()
        val save = CompletableDeferred<Unit>()
        gateway.updateHandler = { id, request ->
            save.await()
            sampleTvPlaybackState(id, request.positionSeconds)
        }
        val player = createTvPlaybackViewModel(context, gateway, session, engine, changes = changes)
        player.loadAndAwaitPrepare(engine, "Arrival")
        player.emitReadyAndAwaitState(engine)
        engine.positionMs = 42_000
        player.close()
        assertEquals(1, gateway.updateRequests.size)
        val old = session.currentSignOutFence()
        session.signOutFence.value = old.copy(generation = old.generation + 1)
        save.complete(Unit)
        assertNull(changes.changes.value)
    }

    @Test
    fun `pause and duplicate close publish a single change only on exit`() = runTest {
        val gateway = FakeTvGateway()
        val resume = sampleTvPlaybackState()
        val initial = PlaybackSyncResponse(1, "user-1", 8, resume, "current", true, "launch")
        gateway.snapshot = initial
        gateway.syncHandler = {
            initial.copy(
                outcome = "applied",
                revision = 9,
                state = resume.copy(positionSeconds = 42.0)
            )
        }
        val session = FakeTvSessionGateway()
        val engine = FakeTvPlaybackEngine()
        val changes = TvPlaybackChanges()
        val player = createTvPlaybackViewModel(context, gateway, session, engine, changes = changes)
        player.loadAndAwaitPrepare(engine, "Arrival")
        player.emitReadyAndAwaitState(engine)
        engine.positionMs = 42_000
        player.togglePlayPause()
        assertEquals(1, gateway.mutations.size)
        assertNull(changes.changes.value)
        player.close()
        val change = changes.changes.value
        assertEquals(session.currentSignOutFence(), change?.account)
        player.close()
        assertEquals(change, changes.changes.value)
        assertEquals(1, gateway.mutations.size)
    }

    @Test
    fun `ignored legacy progress and sync conflict do not invalidate Home`() = runTest {
        val gateway = FakeTvGateway()
        gateway.updateHandler = { _, _ -> null }
        val changes = TvPlaybackChanges()
        suspend fun playAndClose() {
            val engine = FakeTvPlaybackEngine()
            val player = createTvPlaybackViewModel(
                context,
                gateway,
                engine = engine,
                changes = changes
            )
            player.loadAndAwaitPrepare(engine, "Arrival")
            player.emitReadyAndAwaitState(engine)
            engine.positionMs = 42_000
            player.close()
            assertNull(changes.changes.value)
        }
        playAndClose()
        assertEquals(1, gateway.updateRequests.size)
        val resume = sampleTvPlaybackState()
        gateway.snapshot = PlaybackSyncResponse(1, "user-1", 8, resume, "current", true, "launch")
        playAndClose()
        assertEquals(1, gateway.mutations.size)
    }

    @Test
    fun `resumed HLS ends and replays from content zero on the completion revision`() = runTest {
        val gateway = pendingHlsGateway()
        val resume = sampleTvPlaybackState(positionSeconds = 30.0)
        val initial = PlaybackSyncResponse(1, "user-1", 8, resume, "current", true, "launch")
        gateway.snapshot = initial
        gateway.syncHandler = {
            val finish = gateway.mutations.size == 1
            initial.copy(
                outcome = "applied",
                state = resume.copy(
                    positionSeconds = if (finish) 120.0 else 20.0,
                    completed = finish
                ),
                revision = if (finish) 9 else 10,
                launchId = null
            )
        }
        val engine = FakeTvPlaybackEngine()
        val player = createTvPlaybackViewModel(context, gateway = gateway, engine = engine)
        player.loadAndAwaitPrepare(engine, "Arrival")
        assertEquals(30_000L, player.emitReadyAndAwaitState(engine).positionMs)
        engine.positionMs = 90_000L
        engine.emit(TvPlaybackEngineEvent.Ended)
        player.uiState.awaitTvState { it.phase == TvPlaybackUiPhase.Ended }
        awaitTvCondition { gateway.mutations.size == 1 }

        player.replay()
        awaitTvCondition { engine.prepares.size == 2 }
        assertEquals(listOf(30.0, 0.0), gateway.startHlsRequests.map { it.startSeconds })
        engine.positionMs = engine.prepares.last().startPositionMs
        assertEquals(0L, player.emitReadyAndAwaitState(engine).positionMs)
        player.seekTo(20_000L)
        awaitTvCondition { gateway.mutations.size == 2 }
        assertEquals(listOf(true), gateway.launches)
        assertEquals(listOf("launch", "launch"), gateway.mutations.map { it.launchId })
        assertEquals(listOf("progress", "replay"), gateway.mutations.map { it.intent })
        assertEquals(listOf(8L, 9L), gateway.mutations.map { it.baseRevision })
        assertEquals(listOf(120.0, 20.0), gateway.mutations.map { it.positionSeconds })
    }

    @Test
    fun `one launch survives direct fallback and foreground HLS remint after conflict`() = runTest {
        val gateway = FakeTvGateway()
        gateway.snapshot = PlaybackSyncResponse(
            1,
            "user-1",
            8,
            sampleTvPlaybackState(),
            "current",
            true,
            "launch"
        )
        val engine = FakeTvPlaybackEngine()
        val player = createTvPlaybackViewModel(context, gateway = gateway, engine = engine)
        player.loadAndAwaitPrepare(engine, "Arrival")
        player.emitReadyAndAwaitState(engine)
        assertEquals(DirectRequestCall("item-1", 30.0), gateway.directRequests.single())
        player.seekTo(40_000L)
        awaitTvCondition { gateway.mutations.size == 1 }
        engine.emit(TvPlaybackEngineEvent.Failed(statusCode = 500))
        awaitTvCondition { engine.prepares.size == 2 }
        player.emitReadyAndAwaitState(engine)
        gateway.technicalInfoHandler = { sampleTvTechnicalInfo(probeState = "pending") }
        player.onBackground()
        player.onForeground()
        awaitTvCondition { engine.prepares.size == 3 }
        player.close()
        assertEquals(listOf(true), gateway.launches)
        assertEquals(listOf(true, true, true), gateway.readOnlyRequests)
        assertEquals(2, gateway.startHlsRequests.size)
        assertEquals("launch", gateway.mutations.single().launchId)
        assertTrue(gateway.updateRequests.isEmpty())
        assertTrue(gateway.playbackStateRequests.isEmpty())
    }

    @Test
    fun `direct plan resumes saved position and drives ready and play pause`() = runTest {
        val gateway = FakeTvGateway()
        gateway.playbackStateHandler = { sampleTvPlaybackState(positionSeconds = 30.0) }
        val engine = FakeTvPlaybackEngine()
        val viewModel = createTvPlaybackViewModel(context, gateway = gateway, engine = engine)

        viewModel.loadAndAwaitPrepare(engine, "Arrival")

        assertEquals(listOf("item-1"), gateway.technicalInfoRequests)
        assertEquals(listOf("item-1"), gateway.playbackStateRequests)
        assertEquals(DirectRequestCall("item-1", 30.0), gateway.directRequests.single())
        assertTrue(gateway.startHlsRequests.isEmpty())
        val prepare = engine.prepares.single()
        assertEquals(PlaybackMode.Direct, prepare.request.source.mode)
        assertEquals(30_000L, prepare.startPositionMs)
        assertTrue(prepare.playWhenReady)
        assertEquals("Arrival", viewModel.uiState.value.title)
        assertEquals(TvPlaybackUiPhase.Loading, viewModel.uiState.value.phase)
        assertEquals(PlaybackMode.Direct, viewModel.uiState.value.mode)
        assertEquals(PlaybackReason.DirectSupported, viewModel.uiState.value.reason)

        engine.duration = 120_000L
        engine.positionMs = 30_000L
        val ready = viewModel.emitReadyAndAwaitState(engine)
        assertEquals(30_000L, ready.positionMs)
        assertEquals(120_000L, ready.durationMs)
        assertTrue(ready.isPlaying)

        viewModel.togglePlayPause()
        awaitTvCondition { engine.pauseCalls.size == 1 }
        assertFalse(viewModel.uiState.value.isPlaying)
        awaitTvCondition { gateway.updateRequests.isNotEmpty() }
        assertEquals(30.0, gateway.updateRequests.last().second.positionSeconds, 0.001)

        viewModel.togglePlayPause()
        awaitTvCondition { engine.playCalls.size == 1 }
        assertTrue(viewModel.uiState.value.isPlaying)
    }

    @Test
    fun `completed saved state restarts at zero and pending probe plans HLS without HDR`() =
        runTest {
            val gateway = FakeTvGateway()
            gateway.playbackStateHandler = {
                sampleTvPlaybackState(positionSeconds = 80.0, completed = true)
            }
            gateway.technicalInfoHandler = { sampleTvTechnicalInfo(probeState = "pending") }
            val engine = FakeTvPlaybackEngine()
            val viewModel = createTvPlaybackViewModel(context, gateway = gateway, engine = engine)

            viewModel.loadAndAwaitPrepare(engine, "Movie")

            val start = gateway.startHlsRequests.single()
            assertEquals("item-1", start.itemId)
            assertEquals(0.0, start.startSeconds ?: -1.0, 0.0)
            assertEquals("client-session-1", start.clientSessionId)
            assertNull(start.subtitleTrackId)
            assertNull(start.hdr)
            assertEquals(listOf("/api/v1/hls/session-1/master.m3u8"), gateway.hlsMediaRequests)
            assertEquals(listOf("/api/v1/hls/session-1/master.m3u8"), gateway.hlsStatusRequests)
            assertEquals(PlaybackMode.Hls, engine.prepares.single().request.source.mode)
            assertEquals(0L, engine.prepares.single().startPositionMs)
            assertEquals(PlaybackMode.Hls, viewModel.uiState.value.mode)
            assertEquals(PlaybackReason.ProbePending, viewModel.uiState.value.reason)
        }

    @Test
    fun `hls start retries 503 and playlist readiness polls 503 until ready`() = runTest {
        val gateway = pendingProbeGateway()
        var starts = 0
        gateway.startHlsHandler = { request ->
            starts += 1
            if (starts == 1) throw MarinerError.Server(503)
            request.session("session-ready")
        }
        var statusCalls = 0
        gateway.hlsPlaylistStatusHandler = {
            statusCalls += 1
            if (statusCalls < 3) 503 else 200
        }
        val engine = FakeTvPlaybackEngine()
        val viewModel = createTvPlaybackViewModel(context, gateway = gateway, engine = engine)

        viewModel.loadAndAwaitPrepare(engine, "HLS")

        assertEquals(2, gateway.startHlsRequests.size)
        assertEquals(3, gateway.hlsStatusRequests.size)
        assertEquals(
            listOf("client-session-1", "client-session-1"),
            gateway.startHlsRequests.map { it.clientSessionId }
        )
        assertEquals(PlaybackMode.Hls, engine.prepares.single().request.source.mode)
    }

    @Test
    fun `playlist timeout fails with localized message and ends the started session`() = runTest {
        val gateway = pendingProbeGateway()
        gateway.hlsPlaylistStatusHandler = { 404 }
        val engine = FakeTvPlaybackEngine()
        val timing = testTvPlaybackTiming().copy(
            hlsPlaylistPollIntervalMs = 2L,
            hlsPlaylistTimeoutMs = 40L
        )
        val viewModel =
            createTvPlaybackViewModel(context, gateway = gateway, engine = engine, timing = timing)

        viewModel.load("item-1", "HLS")
        val failed = viewModel.uiState.awaitTvState {
            it.phase is TvPlaybackUiPhase.Failed
        }
        assertEquals(
            context.getString(R.string.tvPlayback_errorPlaylistTimeout),
            (failed.phase as TvPlaybackUiPhase.Failed).message
        )
        assertTrue(engine.prepares.isEmpty())
        awaitTvCondition { gateway.endHlsRequests.size == 1 }
        assertEquals("hls-session-1", gateway.endHlsRequests.single().first)
        assertEquals("client-session-1", gateway.endHlsRequests.single().second)
    }

    @Test
    fun `direct playback failure falls back once to HLS at current position`() = runTest {
        val gateway = FakeTvGateway()
        gateway.technicalInfoHandler = { sampleTvTechnicalInfo(probeState = "ok") }
        val engine = FakeTvPlaybackEngine()
        val viewModel = createTvPlaybackViewModel(context, gateway = gateway, engine = engine)

        viewModel.loadAndAwaitPrepare(engine, "Movie")
        engine.duration = 120_000L
        engine.positionMs = 20_000L
        viewModel.emitReadyAndAwaitState(engine)

        engine.emit(
            TvPlaybackEngineEvent.Failed(statusCode = 500)
        )
        awaitTvCondition { engine.prepares.size == 2 }
        val start = gateway.startHlsRequests.single()
        assertEquals(20.0, start.startSeconds ?: -1.0, 0.0)
        assertEquals(PlaybackMode.Hls, engine.prepares.last().request.source.mode)
        assertEquals(PlaybackReason.PlaybackError, viewModel.uiState.value.reason)
        assertTrue(viewModel.uiState.value.isFallback)

        engine.emit(
            TvPlaybackEngineEvent.Failed(statusCode = 500)
        )
        val failed = viewModel.uiState.awaitTvState {
            it.phase is TvPlaybackUiPhase.Failed
        }
        assertEquals(
            context.getString(R.string.tvPlayback_errorMessage),
            (failed.phase as TvPlaybackUiPhase.Failed).message
        )
        assertEquals(2, engine.prepares.size)
        assertEquals(1, gateway.startHlsRequests.size)
    }

    @Test
    fun `playback start error maps typed failure and retry recovers`() = runTest {
        val gateway = pendingProbeGateway()
        var fail = true
        gateway.startHlsHandler = { request ->
            if (fail) throw MarinerError.Server(422)
            request.session("session-ok")
        }
        val engine = FakeTvPlaybackEngine()
        val viewModel = createTvPlaybackViewModel(context, gateway = gateway, engine = engine)

        viewModel.load("item-1", "Movie")
        val failed = viewModel.uiState.awaitTvState { it.phase is TvPlaybackUiPhase.Failed }
        assertEquals(
            context.getString(R.string.tvPlayback_errorNotPlayable),
            (failed.phase as TvPlaybackUiPhase.Failed).message
        )

        fail = false
        viewModel.retry()
        awaitTvCondition { engine.prepares.size == 1 }
        assertEquals(PlaybackMode.Hls, engine.prepares.single().request.source.mode)
        assertEquals(PlaybackReason.ProbePending, viewModel.uiState.value.reason)
    }

    @Test
    fun `engine expiry keeps the original playback generation through cleanup`() = runTest {
        val session = TvExpiryFixture()
        val engine = FakeTvPlaybackEngine()
        val player = createTvPlaybackViewModel(context, sessionGateway = session, engine = engine)
        player.loadAndAwaitPrepare(engine, "Movie")
        engine.emit(TvPlaybackEngineEvent.Failed(unauthorized = true))
        session.assertReplacementSurvives()
        player.close()
    }

    @Test
    fun `final progress expiry after close cannot clear a replacement login`() = runTest {
        val session = TvExpiryFixture()
        val engine = FakeTvPlaybackEngine()
        val gateway = FakeTvGateway()
        gateway.updateHandler = { _, _ -> throw MarinerError.Unauthorized() }
        val player = createTvPlaybackViewModel(context, gateway, session, engine)
        player.loadAndAwaitPrepare(engine, "Movie")
        player.emitReadyAndAwaitState(engine)
        engine.positionMs = 30_000L
        player.close()
        session.assertReplacementSurvives()
        assertEquals(1, gateway.updateRequests.size)
    }

    @Test
    fun `unauthorized start or engine failure routes session expiry`() = runTest {
        val gateway = pendingProbeGateway()
        gateway.startHlsHandler = { throw MarinerError.Unauthorized() }
        val sessionGateway = FakeTvSessionGateway()
        val engine = FakeTvPlaybackEngine()
        val viewModel = createTvPlaybackViewModel(
            context = context,
            gateway = gateway,
            sessionGateway = sessionGateway,
            engine = engine
        )
        viewModel.load("item-1", "Movie")
        awaitTvCondition { sessionGateway.unauthorizedCalls == 1 }
        assertEquals(SessionNotice.SessionExpired, sessionGateway.noticeState.value)
        assertNull(sessionGateway.sessionState.value)

        val secondGateway = FakeTvGateway()
        val secondSession = FakeTvSessionGateway()
        val secondEngine = FakeTvPlaybackEngine()
        val second = createTvPlaybackViewModel(
            context = context,
            gateway = secondGateway,
            sessionGateway = secondSession,
            engine = secondEngine
        )
        second.loadAndAwaitPrepare(secondEngine, "Movie", itemId = "item-2")
        secondEngine.emit(
            TvPlaybackEngineEvent.Failed(unauthorized = true)
        )
        awaitTvCondition { secondSession.unauthorizedCalls == 1 }
        assertEquals(SessionNotice.SessionExpired, secondSession.noticeState.value)
    }

    @Test
    fun `TV retry after a pending probe starts HLS with the preferred second track`() = runTest {
        val gateway = pendingProbeGateway()
        val engine = FakeTvPlaybackEngine()
        val player = createTvPlaybackViewModel(context, gateway = gateway, engine = engine)
        player.loadAndAwaitPrepare(engine, "HLS")
        engine.emit(TvPlaybackEngineEvent.Failed(statusCode = 500))
        player.uiState.awaitTvState { it.phase is TvPlaybackUiPhase.Failed }

        gateway.technicalInfoHandler = {
            sampleTvTechnicalInfo(container = "unsupported").copy(
                audioTracks = listOf(AudioTrackResponse(2), AudioTrackResponse(7)),
                preferredAudioIndex = 7L,
                hlsAudioSelection = true
            )
        }
        player.retry()
        awaitTvCondition { engine.prepares.size == 2 }
        assertEquals(listOf(null, 7L), gateway.startHlsRequests.map { it.audioIndex })
        player.close()
    }

    @Test
    fun `TV retains server audio index during a backward HLS seek`() = runTest {
        val gateway = pendingHlsGateway()
        gateway.technicalInfoHandler = {
            sampleTvTechnicalInfo(container = "unsupported").copy(
                audioTracks = listOf(AudioTrackResponse(2), AudioTrackResponse(7)),
                preferredAudioIndex = 7L,
                hlsAudioSelection = true
            )
        }
        val engine = FakeTvPlaybackEngine()
        val player = createTvPlaybackViewModel(context, gateway = gateway, engine = engine)
        player.loadAndAwaitPrepare(engine, "HLS")
        player.emitReadyAndAwaitState(engine)
        player.seekTo(10_000L)
        awaitTvCondition { engine.prepares.size == 2 }
        assertEquals(listOf(7L, 7L), gateway.startHlsRequests.map { it.audioIndex })
        assertEquals(listOf(30.0, 10.0), gateway.startHlsRequests.map { it.startSeconds })
    }

    @Test
    fun `profile controls the TV floor and the tick that bypasses throttling`() = runTest {
        val gateway = FakeTvGateway().apply {
            profile = blue.mariner.mariner.core.playback.PlaybackProfile(25, 75)
        }
        val engine = FakeTvPlaybackEngine()
        val ticker = FakeTvPlaybackTicker()
        val player = createTvPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine,
            ticker = ticker
        )
        player.loadAndAwaitPrepare(engine, "Movie")
        engine.duration = 100_000L
        player.emitReadyAndAwaitState(engine)
        for (position in listOf(24_000L, 25_000L, 74_000L, 75_000L)) {
            engine.positionMs = position
            ticker.tick()
            awaitTvCondition { player.uiState.value.positionMs == position }
        }
        awaitTvCondition { gateway.updateRequests.size >= 3 }
        val saved = gateway.updateRequests.map { it.second.positionSeconds }
        assertEquals(listOf(25.0, 74.0, 75.0), saved)
    }

    @Test
    fun `periodic progress throttles completion bypasses and final save is deduplicated`() =
        runTest {
            val gateway = FakeTvGateway()
            gateway.playbackStateHandler = { sampleTvPlaybackState(positionSeconds = 10.0) }
            val engine = FakeTvPlaybackEngine()
            val ticker = FakeTvPlaybackTicker()
            val viewModel =
                createTvPlaybackViewModel(
                    context,
                    gateway = gateway,
                    engine = engine,
                    ticker = ticker
                )
            viewModel.loadAndAwaitPrepare(engine, "Movie")
            engine.duration = 100_000L
            engine.positionMs = 10_000L
            viewModel.emitReadyAndAwaitState(engine)

            ticker.tick()
            awaitTvCondition { gateway.updateRequests.size == 1 }
            assertEquals(10.0, gateway.updateRequests.last().second.positionSeconds, 0.001)
            ticker.tick()
            assertEquals(1, gateway.updateRequests.size)

            engine.positionMs = 18_000L
            ticker.tick()
            awaitTvCondition { gateway.updateRequests.size == 2 }
            assertEquals(18.0, gateway.updateRequests.last().second.positionSeconds, 0.001)

            engine.positionMs = 96_000L
            ticker.tick()
            awaitTvCondition { gateway.updateRequests.size == 3 }
            assertEquals(96.0, gateway.updateRequests.last().second.positionSeconds, 0.001)

            viewModel.togglePlayPause()
            awaitTvCondition { gateway.updateRequests.size == 4 }
            assertEquals(96.0, gateway.updateRequests.last().second.positionSeconds, 0.001)
            viewModel.togglePlayPause()
            viewModel.togglePlayPause()
            assertEquals(4, gateway.updateRequests.size)
        }

    @Test
    fun `hls seek uses relative engine position and reanchors backward seek ending old session`() =
        runTest {
            val gateway = pendingHlsGateway()
            val engine = FakeTvPlaybackEngine()
            val ticker = FakeTvPlaybackTicker()
            val viewModel =
                createTvPlaybackViewModel(
                    context,
                    gateway = gateway,
                    engine = engine,
                    ticker = ticker
                )
            viewModel.loadAndAwaitPrepare(engine, "HLS")
            viewModel.emitReadyAndAwaitState(engine)

            viewModel.seekTo(40_000L)
            awaitTvCondition { engine.seekCalls.size == 1 }
            assertEquals(listOf(10_000L), engine.seekCalls)
            assertEquals(40_000L, viewModel.uiState.value.positionMs)
            awaitTvCondition { gateway.updateRequests.isNotEmpty() }
            assertEquals(40.0, gateway.updateRequests.last().second.positionSeconds, 0.001)

            viewModel.seekTo(20_000L)
            awaitTvCondition { engine.prepares.size == 2 }
            awaitTvCondition { gateway.endHlsRequests.size == 1 }
            assertEquals("session-1", gateway.endHlsRequests.single().first)
            assertEquals(2, gateway.startHlsRequests.size)
            assertEquals(20.0, gateway.startHlsRequests.last().startSeconds ?: -1.0, 0.0)
            assertEquals("client-session-1", gateway.startHlsRequests.last().clientSessionId)
        }

    @Test
    fun `replacement requested by cancellation owns the player and reader`() = runTest {
        val gateway = pendingHlsGateway()
        val engine = FakeTvPlaybackEngine()
        val viewModel = createTvPlaybackViewModel(context, gateway = gateway, engine = engine)
        gateway.technicalInfoHandler = { id ->
            if (id == "item-1") {
                try {
                    awaitCancellation()
                } finally {
                    viewModel.load("item-3", "Third")
                }
            }
            sampleTvTechnicalInfo(itemId = id, probeState = "pending")
        }
        try {
            viewModel.load("item-1", "First")
            viewModel.load("item-2", "Second")
            awaitTvCondition { engine.prepares.isNotEmpty() }
            assertEquals(listOf("item-1", "item-3"), gateway.technicalInfoRequests)
            assertEquals(1, engine.prepares.size)
            assertEquals(0, engine.releaseCount)
            assertTrue(gateway.endHlsRequests.isEmpty())
            assertEquals("item-3", viewModel.emitReadyAndAwaitState(engine).itemId)
        } finally {
            viewModel.close()
        }
        awaitTvCondition { gateway.endHlsRequests.size == 1 }
        assertEquals(1, engine.releaseCount)
    }

    @Test
    fun `late direct resume cannot replace the next item or its collectors`() = runTest {
        val gateway = FakeTvGateway()
        val release = CompletableDeferred<Unit>()
        gateway.playbackStateHandler = { id ->
            if (id == "item-1") withContext(NonCancellable) { release.await() }
            sampleTvPlaybackState(itemId = id)
        }
        val engine = FakeTvPlaybackEngine()
        val viewModel = createTvPlaybackViewModel(context, gateway = gateway, engine = engine)
        viewModel.load("item-1", "First")
        assertEquals(listOf("item-1"), gateway.playbackStateRequests)
        viewModel.load("item-2", "Second")
        release.complete(Unit)
        val state = viewModel.emitReadyAndAwaitState(engine)
        assertEquals("item-2", state.itemId)
        assertEquals("item-2", gateway.directRequests.single().itemId)
        assertEquals(1, engine.prepares.size)
        viewModel.close()
    }

    @Test
    fun `close ends hls and saves final progress once and duplicate load is ignored`() = runTest {
        val gateway = pendingProbeGateway()
        val engine = FakeTvPlaybackEngine()
        val viewModel = createTvPlaybackViewModel(context, gateway = gateway, engine = engine)

        viewModel.load("item-1", "HLS")
        viewModel.load("item-1", "HLS")
        awaitTvCondition { engine.prepares.size == 1 }
        assertEquals(1, gateway.technicalInfoRequests.size)
        viewModel.emitReadyAndAwaitState(engine)
        engine.positionMs = 25_000L

        viewModel.close()
        awaitTvCondition { gateway.endHlsRequests.size == 1 }
        awaitTvCondition { gateway.updateRequests.isNotEmpty() }
        viewModel.close()
        assertEquals(1, gateway.endHlsRequests.size)
        assertEquals(1, gateway.updateRequests.size)
        assertEquals("hls-session-1", gateway.endHlsRequests.single().first)
    }

    @Test
    fun `late HLS start cleans only its own client when session id is reused`() = runTest {
        val gateway = pendingHlsGateway()
        val release = CompletableDeferred<Unit>()
        gateway.startHlsHandler = { request ->
            when (gateway.startHlsRequests.size) {
                1 -> throw MarinerError.Server(503)
                2 -> withContext(NonCancellable) { release.await() }
            }
            request.session("shared")
        }
        val engine = FakeTvPlaybackEngine()
        var nextId = 0
        val viewModel = TvPlaybackViewModel(
            gateway = gateway,
            sessionGateway = FakeTvSessionGateway(),
            engine = engine,
            capabilities = PlaybackCapabilities(),
            errorMessages = TvErrorMessages(context),
            ticker = FakeTvPlaybackTicker(),
            clientSessionIdProvider = TvPlaybackClientSessionIdProvider { "client-${++nextId}" },
            timing = testTvPlaybackTiming().copy(hlsStartRetryDelaysMs = listOf(0L)),
            context = context
        )
        viewModel.load("item-1", "Movie")
        assertEquals(2, gateway.startHlsRequests.size)
        viewModel.retry()
        awaitTvCondition { engine.prepares.size == 1 }
        release.complete(Unit)
        assertEquals(
            listOf("client-1", "client-1", "client-2"),
            gateway.startHlsRequests.map { it.clientSessionId }
        )
        assertEquals(listOf("shared" to "client-1"), gateway.endHlsRequests)
        assertEquals(1, engine.prepares.size)
        viewModel.close()
        assertEquals("shared" to "client-2", gateway.endHlsRequests.last())
    }

    @Test
    fun `late playlist completion cannot delete the replacement reader`() = runTest {
        val gateway = pendingHlsGateway()
        val release = CompletableDeferred<Unit>()
        gateway.hlsPlaylistStatusHandler = {
            if (gateway.hlsStatusRequests.size == 1) withContext(NonCancellable) { release.await() }
            200
        }
        val engine = FakeTvPlaybackEngine()
        val viewModel = createTvPlaybackViewModel(context, gateway = gateway, engine = engine)
        viewModel.load("item-1", "Movie")
        assertEquals(1, gateway.hlsStatusRequests.size)
        viewModel.retry()
        awaitTvCondition { engine.prepares.size == 1 }
        release.complete(Unit)
        assertEquals(listOf("session-1"), gateway.endHlsRequests.map { it.first })
        viewModel.close()
        assertEquals(listOf("session-1", "session-2"), gateway.endHlsRequests.map { it.first })
    }

    @Test
    fun `failed prepare releases engine once and retry can play`() = runTest {
        val engine = FakeTvPlaybackEngine()
        engine.prepareFailure = IllegalStateException()
        val viewModel = createTvPlaybackViewModel(context, engine = engine)
        viewModel.load("item-1", "Movie")
        viewModel.uiState.awaitTvState { it.phase is TvPlaybackUiPhase.Failed }
        assertEquals(1, engine.releaseCount)
        engine.prepareFailure = null
        viewModel.retry()
        viewModel.emitReadyAndAwaitState(engine)
        viewModel.close()
        assertEquals(2, engine.releaseCount)
    }

    @Test
    fun `cleanup cannot use a replacement client for the same account`() = runTest {
        MockWebServer().use { server ->
            val item = """{"id":"item-1","library_id":"lib","season_id":"s","episode_number":2}"""
            server.enqueue(MockResponse.Builder().body(item).build())
            repeat(2) { server.enqueue(MockResponse.Builder().code(204).build()) }
            server.start()
            val url = server.url("/").toString()
            val sessions = FakeTvSessionGateway(testTvSession(serverUrl = url)).apply {
                client = MarinerApiClient(url)
            }
            val gateway = pendingHlsGateway()
            val engine = FakeTvPlaybackEngine()
            val viewModel = createTvPlaybackViewModel(context, gateway, sessions, engine)
            viewModel.loadAndAwaitPrepare(engine, "Episode")
            val holder = checkNotNull(viewModel.episodeNavigation.value)
            val navigation = holder.navigation
            navigation.state.awaitTvState {
                it.episode &&
                    it.next == EpisodeAction.Unavailable &&
                    it.previous == EpisodeAction.Unavailable &&
                    server.requestCount == 3
            }
            viewModel.load("item-1", "Updated")
            assertSame(holder, viewModel.episodeNavigation.value)
            sessions.client = MarinerApiClient(url)
            navigation.open()
            assertFalse(navigation.state.value.open)
            viewModel.close()
            assertEquals(EpisodeNavigationState(), navigation.state.value)
            assertNull(viewModel.episodeNavigation.value)
            assertEquals(1, engine.releaseCount)
            assertTrue(gateway.endHlsRequests.isEmpty())
            assertEquals(3, server.requestCount)
        }
    }

    @Test
    fun `episode lookup expiry stops playback through the captured session`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse.Builder().code(401).build())
            server.start()
            val url = server.url("/").toString()
            val sessions = FakeTvSessionGateway(testTvSession(serverUrl = url)).apply {
                client = MarinerApiClient(url)
            }
            val player = createTvPlaybackViewModel(context, sessionGateway = sessions)
            player.load("item-1", "Episode")
            sessions.notice.awaitTvState { it == SessionNotice.SessionExpired }
            assertEquals(1, sessions.unauthorizedCalls)
            assertNull(player.episodeNavigation.value)
            player.close()
        }
    }

    @Test
    fun `session switch fences and resets active playback`() = runTest {
        val gateway = pendingProbeGateway()
        val sessionGateway = FakeTvSessionGateway()
        val engine = FakeTvPlaybackEngine()
        val viewModel = createTvPlaybackViewModel(
            context = context,
            gateway = gateway,
            sessionGateway = sessionGateway,
            engine = engine
        )
        viewModel.loadAndAwaitPrepare(engine, "HLS")

        sessionGateway.sessionState.value = testTvSession(userId = "user-2", username = "sam")
        val state = viewModel.uiState.awaitTvState { it.itemId.isEmpty() }
        assertEquals("", state.title)
        assertEquals(TvPlaybackUiPhase.Idle, state.phase)
        assertTrue(engine.releaseCount >= 1)
        assertTrue(gateway.endHlsRequests.isEmpty())
    }
}
