package blue.mariner.mariner.tv

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.AuthCredentialsProvider
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackCapabilities
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackReason
import blue.mariner.mariner.core.session.SessionNotice
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.tv.error.TvErrorMessages
import blue.mariner.mariner.tv.playback.TvPlaybackClientSessionIdProvider
import blue.mariner.mariner.tv.playback.TvPlaybackEngineEvent
import blue.mariner.mariner.tv.playback.TvPlaybackUiPhase
import blue.mariner.mariner.tv.playback.TvPlaybackViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
    fun `direct plan resumes saved position and drives ready and play pause`() = runTest {
        val gateway = FakeTvGateway()
        gateway.playbackStateHandler = { sampleTvPlaybackState(positionSeconds = 30.0) }
        val engine = FakeTvPlaybackEngine()
        val viewModel = createTvPlaybackViewModel(context, gateway = gateway, engine = engine)

        viewModel.load("item-1", "Arrival")
        awaitTvCondition { engine.prepares.size == 1 }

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
        engine.emit(TvPlaybackEngineEvent.Ready)
        val ready = viewModel.uiState.awaitTvState { it.phase == TvPlaybackUiPhase.Ready }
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

            viewModel.load("item-1", "Movie")
            awaitTvCondition { engine.prepares.size == 1 }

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
        val gateway = FakeTvGateway()
        gateway.technicalInfoHandler = { sampleTvTechnicalInfo(probeState = "pending") }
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

        viewModel.load("item-1", "HLS")
        awaitTvCondition { engine.prepares.size == 1 }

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
        val gateway = FakeTvGateway()
        gateway.technicalInfoHandler = { sampleTvTechnicalInfo(probeState = "pending") }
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

        viewModel.load("item-1", "Movie")
        awaitTvCondition { engine.prepares.size == 1 }
        engine.duration = 120_000L
        engine.positionMs = 20_000L
        engine.emit(TvPlaybackEngineEvent.Ready)
        viewModel.uiState.awaitTvState { it.phase == TvPlaybackUiPhase.Ready }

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
        val gateway = FakeTvGateway()
        gateway.technicalInfoHandler = { sampleTvTechnicalInfo(probeState = "pending") }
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
        player.load("item-1", "Movie")
        awaitTvCondition { engine.prepares.size == 1 }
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
        player.load("item-1", "Movie")
        awaitTvCondition { engine.prepares.size == 1 }
        engine.emit(TvPlaybackEngineEvent.Ready)
        player.uiState.awaitTvState { it.phase == TvPlaybackUiPhase.Ready }
        engine.positionMs = 30_000L
        player.close()
        session.assertReplacementSurvives()
        assertEquals(1, gateway.updateRequests.size)
    }

    @Test
    fun `unauthorized start or engine failure routes session expiry`() = runTest {
        val gateway = FakeTvGateway()
        gateway.technicalInfoHandler = { sampleTvTechnicalInfo(probeState = "pending") }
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
        second.load("item-2", "Movie")
        awaitTvCondition { secondEngine.prepares.size == 1 }
        secondEngine.emit(
            TvPlaybackEngineEvent.Failed(unauthorized = true)
        )
        awaitTvCondition { secondSession.unauthorizedCalls == 1 }
        assertEquals(SessionNotice.SessionExpired, secondSession.noticeState.value)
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
            viewModel.load("item-1", "Movie")
            awaitTvCondition { engine.prepares.size == 1 }
            engine.duration = 100_000L
            engine.positionMs = 10_000L
            engine.emit(TvPlaybackEngineEvent.Ready)
            viewModel.uiState.awaitTvState { it.phase == TvPlaybackUiPhase.Ready }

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
            viewModel.load("item-1", "HLS")
            awaitTvCondition { engine.prepares.size == 1 }
            engine.emit(TvPlaybackEngineEvent.Ready)
            viewModel.uiState.awaitTvState { it.phase == TvPlaybackUiPhase.Ready }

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
        engine.emit(TvPlaybackEngineEvent.Ready)
        val state = viewModel.uiState.awaitTvState { it.phase == TvPlaybackUiPhase.Ready }
        assertEquals("item-2", state.itemId)
        assertEquals("item-2", gateway.directRequests.single().itemId)
        assertEquals(1, engine.prepares.size)
        viewModel.close()
    }

    @Test
    fun `close ends hls and saves final progress once and duplicate load is ignored`() = runTest {
        val gateway = FakeTvGateway()
        gateway.technicalInfoHandler = { sampleTvTechnicalInfo(probeState = "pending") }
        val engine = FakeTvPlaybackEngine()
        val viewModel = createTvPlaybackViewModel(context, gateway = gateway, engine = engine)

        viewModel.load("item-1", "HLS")
        viewModel.load("item-1", "HLS")
        awaitTvCondition { engine.prepares.size == 1 }
        assertEquals(1, gateway.technicalInfoRequests.size)
        engine.emit(TvPlaybackEngineEvent.Ready)
        viewModel.uiState.awaitTvState { it.phase == TvPlaybackUiPhase.Ready }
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
        engine.emit(TvPlaybackEngineEvent.Ready)
        viewModel.uiState.awaitTvState { it.phase == TvPlaybackUiPhase.Ready }
        viewModel.close()
        assertEquals(2, engine.releaseCount)
    }

    @Test
    fun `cleanup cannot use a replacement client for the same account`() = runTest {
        fun client() = MarinerApiClient(
            "https://media.example.com",
            AuthCredentialsProvider {
                null
            }
        )
        val sessions = FakeTvSessionGateway().apply { client = client() }
        val gateway = pendingHlsGateway()
        val engine = FakeTvPlaybackEngine()
        val viewModel = createTvPlaybackViewModel(context, gateway, sessions, engine)
        viewModel.load("item-1", "Movie")
        awaitTvCondition { engine.prepares.size == 1 }
        sessions.client = client()
        viewModel.close()
        assertEquals(1, engine.releaseCount)
        assertTrue(gateway.endHlsRequests.isEmpty())
    }

    @Test
    fun `session switch fences and resets active playback`() = runTest {
        val gateway = FakeTvGateway()
        gateway.technicalInfoHandler = { sampleTvTechnicalInfo(probeState = "pending") }
        val sessionGateway = FakeTvSessionGateway()
        val engine = FakeTvPlaybackEngine()
        val viewModel = createTvPlaybackViewModel(
            context = context,
            gateway = gateway,
            sessionGateway = sessionGateway,
            engine = engine
        )
        viewModel.load("item-1", "HLS")
        awaitTvCondition { engine.prepares.size == 1 }

        sessionGateway.sessionState.value = testTvSession(userId = "user-2", username = "sam")
        val state = viewModel.uiState.awaitTvState { it.itemId.isEmpty() }
        assertEquals("", state.title)
        assertEquals(TvPlaybackUiPhase.Idle, state.phase)
        assertTrue(engine.releaseCount >= 1)
        assertTrue(gateway.endHlsRequests.isEmpty())
    }
}
