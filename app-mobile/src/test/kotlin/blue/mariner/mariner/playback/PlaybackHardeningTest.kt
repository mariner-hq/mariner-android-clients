package blue.mariner.mariner.playback

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.HlsSessionResponse
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
class PlaybackHardeningTest {
    @get:Rule
    val mainDispatcherRule = PlaybackTestRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `unknown hls duration never fabricates duration or writes completion`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = { sampleTechnicalInfo(probeState = "pending") }
        gateway.startHlsHandler = { request ->
            HlsSessionResponse(
                sessionId = "live-session",
                masterPlaylistUrl = "/api/v1/hls/live-session/master.m3u8",
                activeTiers = listOf("720p"),
                durationSeconds = 0.0,
                startSeconds = request.startSeconds ?: 0.0,
                deliveredMode = "sdr_tone_mapped"
            )
        }
        val engine = FakePlaybackEngine()
        engine.duration = 10_000L
        val ticker = FakePlaybackTicker()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine,
            ticker = ticker
        )
        viewModel.load("item-1", "Live")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        assertEquals(0L, viewModel.uiState.value.durationMs)

        engine.positionMs = 10_000L
        ticker.tick()
        awaitCondition { viewModel.uiState.value.positionMs == 10_000L }
        engine.duration = 45_000L
        engine.positionMs = 40_000L
        ticker.tick()
        awaitCondition { viewModel.uiState.value.positionMs == 40_000L }
        assertEquals(0L, viewModel.uiState.value.durationMs)

        engine.positionMs = 50_000L
        engine.emit(PlaybackEngineEvent.Ended)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ended }
        assertEquals(0L, viewModel.uiState.value.durationMs)
        viewModel.close()
        withContext(Dispatchers.Default) { delay(30L) }
        assertTrue(gateway.updateRequests.isEmpty())
    }

    @Test
    fun `unknown hls duration uses only reliable probe duration for progress`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = {
            sampleTechnicalInfo(container = "asf", durationSeconds = 300.0)
        }
        gateway.startHlsHandler = { request ->
            HlsSessionResponse(
                sessionId = "hls-session-1",
                masterPlaylistUrl = "/api/v1/hls/session-1/master.m3u8",
                activeTiers = listOf("720p"),
                durationSeconds = 0.0,
                startSeconds = request.startSeconds ?: 0.0,
                deliveredMode = "sdr_tone_mapped"
            )
        }
        val engine = FakePlaybackEngine()
        engine.duration = 10_000L
        val ticker = FakePlaybackTicker()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine,
            ticker = ticker
        )
        viewModel.load("item-1", "Reliable")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        assertEquals(300_000L, viewModel.uiState.value.durationMs)

        engine.duration = 1_200_000L
        engine.positionMs = 30_000L
        ticker.tick()
        awaitCondition { gateway.updateRequests.size == 1 }
        assertEquals(30.0, gateway.updateRequests.single().second.positionSeconds, 0.0)
        assertEquals(300.0, gateway.updateRequests.single().second.durationSeconds, 0.0)
        assertEquals(300_000L, viewModel.uiState.value.durationMs)
    }

    @Test
    fun `hls playlist readiness retries transient statuses until ready`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = { sampleTechnicalInfo(probeState = "pending") }
        val statuses = mutableListOf(404, 503, 200)
        gateway.hlsPlaylistStatusHandler = {
            if (statuses.isNotEmpty()) statuses.removeAt(0) else 200
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine
        )

        viewModel.load("item-1", "Adaptive")
        awaitCondition { engine.prepares.size == 1 }

        assertEquals(
            listOf(
                "/api/v1/hls/session-1/master.m3u8",
                "/api/v1/hls/session-1/master.m3u8",
                "/api/v1/hls/session-1/master.m3u8"
            ),
            gateway.hlsPlaylistStatusRequests
        )
        assertEquals(1, gateway.startHlsRequests.size)
        assertEquals(PlaybackMode.Hls, engine.prepares.single().request.source.mode)
    }

    @Test
    fun `hls playlist persistent 404 times out deletes session and shows localized error`() =
        runTest {
            val gateway = FakePlaybackGateway()
            gateway.technicalInfoHandler = { sampleTechnicalInfo(probeState = "pending") }
            gateway.hlsPlaylistStatusHandler = { 404 }
            val engine = FakePlaybackEngine()
            val timing = testPlaybackTiming.copy(
                hlsPlaylistPollIntervalMs = 5L,
                hlsPlaylistTimeoutMs = 40L
            )
            val viewModel = mainDispatcherRule.createPlaybackViewModel(
                context = context,
                gateway = gateway,
                engine = engine,
                timing = timing
            )

            viewModel.load("item-1", "Adaptive")
            val failed = viewModel.uiState.awaitState { it.phase is PlaybackUiPhase.Failed }
            assertEquals(
                context.getString(R.string.playback_errorPlaylistTimeout),
                (failed.phase as PlaybackUiPhase.Failed).message
            )
            assertTrue(gateway.hlsPlaylistStatusRequests.size >= 2)
            assertTrue(engine.prepares.isEmpty())
            awaitCondition { gateway.endHlsRequests.size == 1 }
            assertEquals("hls-session-1", gateway.endHlsRequests.single().sessionId)
            assertEquals("client-session-1", gateway.endHlsRequests.single().clientSessionId)
        }

    @Test
    fun `closing during playlist polling cancels and deletes hls session`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = { sampleTechnicalInfo(probeState = "pending") }
        gateway.hlsPlaylistStatusHandler = { 404 }
        val engine = FakePlaybackEngine()
        val timing = testPlaybackTiming.copy(
            hlsPlaylistPollIntervalMs = 10L,
            hlsPlaylistTimeoutMs = 1_000L
        )
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine,
            timing = timing
        )

        viewModel.load("item-1", "Adaptive")
        awaitCondition { gateway.hlsPlaylistStatusRequests.isNotEmpty() }
        assertEquals(0, gateway.endHlsRequests.size)
        viewModel.close()

        awaitCondition { gateway.endHlsRequests.size == 1 }
        assertEquals("hls-session-1", gateway.endHlsRequests.single().sessionId)
        assertTrue(engine.prepares.isEmpty())
        assertEquals(PlaybackUiPhase.Idle, viewModel.uiState.value.phase)
    }

    @Test
    fun `stale playlist polling after item replacement is fenced and deleted`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = { itemId ->
            if (itemId == "item-old") {
                sampleTechnicalInfo(probeState = "pending")
            } else {
                sampleTechnicalInfo(itemId = itemId)
            }
        }
        gateway.hlsPlaylistStatusHandler = { 404 }
        val engine = FakePlaybackEngine()
        val timing = testPlaybackTiming.copy(
            hlsPlaylistPollIntervalMs = 10L,
            hlsPlaylistTimeoutMs = 1_000L
        )
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine,
            timing = timing
        )

        viewModel.load("item-old", "Old")
        awaitCondition { gateway.hlsPlaylistStatusRequests.isNotEmpty() }
        viewModel.load("item-new", "New")
        awaitCondition { engine.prepares.size == 1 }

        assertEquals(PlaybackMode.Direct, engine.prepares.single().request.source.mode)
        assertEquals(listOf("item-new"), gateway.directRequests)
        awaitCondition { gateway.endHlsRequests.size == 1 }
        assertEquals("hls-session-1", gateway.endHlsRequests.single().sessionId)
        assertEquals("New", viewModel.uiState.value.title)
        assertEquals(1, gateway.startHlsRequests.size)
    }

    @Test
    fun `playlist 401 routes session expiry and deletes hls session`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = { sampleTechnicalInfo(probeState = "pending") }
        gateway.hlsPlaylistStatusHandler = { 401 }
        val session = FakeSessionGateway()
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            session = session,
            engine = engine
        )

        viewModel.load("item-1", "Adaptive")
        awaitCondition { session.unauthorizedCalls == 1 && gateway.endHlsRequests.size == 1 }

        assertEquals(1, session.unauthorizedCalls)
        assertNull(session.session.value)
        assertTrue(engine.prepares.isEmpty())
        awaitCondition { viewModel.uiState.value.phase == PlaybackUiPhase.Idle }
    }

    @Test
    fun `far forward hls seek reanchors fresh session and preserves play intent`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = { sampleTechnicalInfo(probeState = "pending") }
        gateway.playbackStateHandler = {
            samplePlaybackState(positionSeconds = 100.0, durationSeconds = 300.0)
        }
        gateway.startHlsHandler = { request ->
            HlsSessionResponse(
                sessionId = "hls-session-${gateway.startHlsRequests.size}",
                masterPlaylistUrl = "/api/v1/hls/session-${gateway.startHlsRequests.size}" +
                    "/master.m3u8",
                activeTiers = listOf("720p"),
                durationSeconds = 300.0,
                startSeconds = request.startSeconds ?: 0.0,
                deliveredMode = "sdr_tone_mapped"
            )
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine
        )

        viewModel.load("item-1", "Adaptive")
        awaitCondition { engine.prepares.size == 1 }
        assertEquals(100.0, gateway.startHlsRequests.single().startSeconds ?: -1.0, 0.0)
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }

        engine.seekableEndMs = 20_000L
        viewModel.seekTo(200_000L)
        awaitCondition { engine.prepares.size == 2 }
        val forwardPrepare = engine.prepares.last()
        assertEquals(PlaybackMode.Hls, forwardPrepare.request.source.mode)
        assertEquals(0L, forwardPrepare.startPositionMs)
        assertTrue(forwardPrepare.playWhenReady)
        assertEquals(200.0, gateway.startHlsRequests.last().startSeconds ?: -1.0, 0.0)
        assertEquals("client-session-2", gateway.startHlsRequests.last().clientSessionId)
        awaitCondition { gateway.endHlsRequests.size == 1 }
        assertEquals("hls-session-1", gateway.endHlsRequests.single().sessionId)
        assertEquals(200_000L, viewModel.uiState.value.positionMs)

        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        viewModel.togglePlayPause()
        assertFalse(viewModel.uiState.value.isPlaying)
        engine.seekableEndMs = 10_000L
        viewModel.seekTo(250_000L)
        awaitCondition { engine.prepares.size == 3 }
        assertFalse(engine.prepares.last().playWhenReady)
        assertEquals(250.0, gateway.startHlsRequests.last().startSeconds ?: -1.0, 0.0)
        assertEquals("client-session-3", gateway.startHlsRequests.last().clientSessionId)
        awaitCondition { gateway.endHlsRequests.size == 2 }
    }

    @Test
    fun `background during loading parks preparation without autoplay`() = runTest {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = {
            started.complete(Unit)
            release.await()
            sampleTechnicalInfo()
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine
        )

        viewModel.load("item-1", "Arrival")
        awaitCondition { started.isCompleted }
        viewModel.onBackground()
        release.complete(Unit)
        awaitCondition { engine.prepares.size == 1 }

        assertFalse(engine.prepares.single().playWhenReady)
        assertFalse(engine.playing)
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        assertFalse(viewModel.uiState.value.isPlaying)
        viewModel.onForeground()
        assertFalse(viewModel.uiState.value.isPlaying)
        assertEquals(0, engine.playCalls)
    }

    @Test
    fun `background during loading after prepare pauses active engine`() = runTest {
        val gateway = FakePlaybackGateway()
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine
        )

        viewModel.load("item-1", "Arrival")
        awaitCondition { engine.prepares.size == 1 }
        assertEquals(PlaybackUiPhase.Loading, viewModel.uiState.value.phase)
        assertTrue(engine.playing)

        viewModel.onBackground()
        assertEquals(1, engine.pauseCalls)
        assertFalse(engine.playing)
        assertFalse(viewModel.uiState.value.isPlaying)
        viewModel.onForeground()
        assertFalse(viewModel.uiState.value.isPlaying)
        assertEquals(0, engine.playCalls)
        assertTrue(gateway.updateRequests.isEmpty())
    }

    @Test
    fun `hls start 503 busy retries and succeeds`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = { sampleTechnicalInfo(probeState = "pending") }
        var calls = 0
        gateway.startHlsHandler = { request ->
            calls += 1
            if (calls <= 2) throw MarinerError.Server(503, "busy", "busy")
            HlsSessionResponse(
                sessionId = "hls-session-$calls",
                masterPlaylistUrl = "/api/v1/hls/session-$calls/master.m3u8",
                activeTiers = listOf("720p"),
                durationSeconds = 100.0,
                startSeconds = request.startSeconds ?: 0.0,
                deliveredMode = "sdr_tone_mapped"
            )
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine
        )

        viewModel.load("item-1", "Adaptive")
        awaitCondition { engine.prepares.size == 1 }

        assertEquals(3, gateway.startHlsRequests.size)
        assertEquals(1, gateway.hlsPlaylistStatusRequests.size)
        assertEquals(PlaybackMode.Hls, viewModel.uiState.value.mode)
    }

    @Test
    fun `hls start 503 exhaustion preserves typed localized failure`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = { sampleTechnicalInfo(probeState = "pending") }
        gateway.startHlsHandler = {
            throw MarinerError.Server(503, "busy raw prose", "busy")
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine
        )

        viewModel.load("item-1", "Adaptive")
        val failed = viewModel.uiState.awaitState { it.phase is PlaybackUiPhase.Failed }

        val failure = failed.phase as PlaybackUiPhase.Failed
        assertEquals(context.getString(R.string.errors_requestFailed), failure.message)
        assertFalse(failure.message.contains("busy raw prose"))
        assertEquals(3, gateway.startHlsRequests.size)
        assertTrue(gateway.hlsPlaylistStatusRequests.isEmpty())
        assertTrue(engine.prepares.isEmpty())
    }

    @Test
    fun `stale hls start retry after item replacement is fenced`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = { itemId ->
            if (itemId == "item-old") {
                sampleTechnicalInfo(probeState = "pending")
            } else {
                sampleTechnicalInfo(itemId = itemId)
            }
        }
        var oldCalls = 0
        val engine = FakePlaybackEngine()
        val timing = testPlaybackTiming.copy(hlsStartRetryDelaysMs = listOf(60L))
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine,
            timing = timing
        )
        gateway.startHlsHandler = { first ->
            oldCalls += 1
            if (oldCalls == 1) throw MarinerError.Server(503, "busy", "busy")
            HlsSessionResponse(
                sessionId = "late-$oldCalls",
                masterPlaylistUrl = "/api/v1/hls/late-$oldCalls/master.m3u8",
                activeTiers = listOf("720p"),
                durationSeconds = 100.0,
                startSeconds = first.startSeconds ?: 0.0,
                deliveredMode = "sdr_tone_mapped"
            )
        }

        viewModel.load("item-old", "Old")
        awaitCondition { gateway.startHlsRequests.size == 1 }
        viewModel.load("item-new", "New")
        awaitCondition { engine.prepares.size == 1 }
        withContext(Dispatchers.Default) { delay(100L) }

        assertEquals(1, gateway.startHlsRequests.size)
        assertEquals(listOf("item-new"), gateway.directRequests)
        assertEquals(PlaybackMode.Direct, engine.prepares.single().request.source.mode)
        assertEquals("item-new", viewModel.uiState.value.itemId)
        assertFalse(viewModel.uiState.value.phase is PlaybackUiPhase.Failed)
    }

    @Test
    fun `malformed master playlist url fails safely and deletes session`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = { sampleTechnicalInfo(probeState = "pending") }
        gateway.hlsMediaRequestFailure = IllegalArgumentException("malformed url")
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine
        )

        viewModel.load("item-1", "Adaptive")
        val failed = viewModel.uiState.awaitState { it.phase is PlaybackUiPhase.Failed }

        val failure = failed.phase as PlaybackUiPhase.Failed
        assertEquals(context.getString(R.string.playback_errorMessage), failure.message)
        assertFalse(failure.message.contains("malformed url"))
        awaitCondition { gateway.endHlsRequests.size == 1 }
        assertEquals("hls-session-1", gateway.endHlsRequests.single().sessionId)
        assertTrue(engine.prepares.isEmpty())
    }

    @Test
    fun `synchronous engine prepare failure fails safely and ends hls session`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = { sampleTechnicalInfo(probeState = "pending") }
        val engine = FakePlaybackEngine()
        engine.prepareFailure = IllegalStateException("engine exploded")
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine
        )

        viewModel.load("item-1", "Adaptive")
        val failed = viewModel.uiState.awaitState { it.phase is PlaybackUiPhase.Failed }

        assertEquals(
            context.getString(R.string.playback_errorMessage),
            (failed.phase as PlaybackUiPhase.Failed).message
        )
        assertEquals(1, engine.prepares.size)
        awaitCondition { gateway.endHlsRequests.size == 1 }
        assertEquals("hls-session-1", gateway.endHlsRequests.single().sessionId)
    }

    @Test
    fun `replay after ended starts at zero while gated final completion still persists`() =
        runTest {
            val gateway = FakePlaybackGateway()
            gateway.technicalInfoHandler = { sampleTechnicalInfo() }
            gateway.playbackStateHandler = {
                samplePlaybackState(positionSeconds = 80.0, durationSeconds = 100.0)
            }
            val engine = FakePlaybackEngine()
            val viewModel = mainDispatcherRule.createPlaybackViewModel(
                context,
                gateway = gateway,
                engine = engine
            )

            viewModel.load("item-1", "Arrival")
            awaitCondition { engine.prepares.size == 1 }
            assertEquals(80_000L, engine.prepares.single().startPositionMs)
            assertEquals(1, gateway.playbackStateRequests.size)
            engine.duration = 100_000L
            engine.emit(PlaybackEngineEvent.Ready)
            viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }

            val updateStarted = CompletableDeferred<Unit>()
            val updateGate = CompletableDeferred<Unit>()
            val updateFinished = CompletableDeferred<Unit>()
            gateway.updateHandler = { itemId, request ->
                updateStarted.complete(Unit)
                updateGate.await()
                val result = samplePlaybackState(
                    itemId = itemId,
                    positionSeconds = request.positionSeconds,
                    durationSeconds = request.durationSeconds,
                    completed = true
                )
                updateFinished.complete(Unit)
                result
            }
            engine.positionMs = 100_000L
            engine.emit(PlaybackEngineEvent.Ended)
            viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ended }
            awaitCondition { updateStarted.isCompleted }

            viewModel.replay()
            awaitCondition { engine.prepares.size == 2 }
            val replayPrepare = engine.prepares.last()
            assertEquals(0L, replayPrepare.startPositionMs)
            assertTrue(replayPrepare.playWhenReady)
            assertNull(gateway.directStartSeconds.last())
            assertEquals(1, gateway.playbackStateRequests.size)

            updateGate.complete(Unit)
            awaitCondition { updateFinished.isCompleted }
            val finalSave = gateway.updateRequests.single().second
            assertEquals(100.0, finalSave.positionSeconds, 0.0)
            assertEquals(100.0, finalSave.durationSeconds, 0.0)
        }

    @Test
    fun `hdr request delivered as sdr tone mapped is carried into state`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = {
            sampleTechnicalInfo(
                videoCodec = "h264",
                videoPixFmt = "yuv420p10le",
                sourceHdr = true,
                highBitDepth = true,
                hdrOutputAvailable = true,
                hdrOutputCodec = "hevc",
                durationSeconds = 300.0
            )
        }
        gateway.startHlsHandler = { request ->
            HlsSessionResponse(
                sessionId = "hls-hdr",
                masterPlaylistUrl = "/api/v1/hls/hls-hdr/master.m3u8",
                activeTiers = listOf("1080p"),
                durationSeconds = 300.0,
                startSeconds = request.startSeconds ?: 0.0,
                deliveredMode = "sdr_tone_mapped"
            )
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine,
            capabilities = hdrCapabilities
        )

        viewModel.load("item-1", "HDR")
        awaitCondition { engine.prepares.size == 1 }

        val state = viewModel.uiState.value
        assertTrue(state.hdrRequested)
        assertEquals("sdr_tone_mapped", state.deliveredMode)
        assertTrue(isToneMappedFallback(state))
    }

    @Test
    fun `engine failures map http statuses to localized playback messages`() = runTest {
        val expected = listOf(
            404 to R.string.playback_errorUnavailable,
            416 to R.string.playback_errorUnavailable,
            422 to R.string.playback_errorNotPlayable,
            429 to R.string.errors_rateLimited
        )
        expected.forEach { (status, messageResource) ->
            val gateway = FakePlaybackGateway()
            gateway.technicalInfoHandler = { sampleTechnicalInfo(probeState = "pending") }
            val engine = FakePlaybackEngine()
            val viewModel = mainDispatcherRule.createPlaybackViewModel(
                context,
                gateway = gateway,
                engine = engine
            )
            viewModel.load("item-1", "Adaptive")
            awaitCondition { engine.prepares.size == 1 }
            engine.emit(PlaybackEngineEvent.Ready)
            viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }

            engine.emit(PlaybackEngineEvent.Failed(statusCode = status, code = "server_code"))
            val failed = viewModel.uiState.awaitState { it.phase is PlaybackUiPhase.Failed }
            assertEquals(
                context.getString(messageResource),
                (failed.phase as PlaybackUiPhase.Failed).message
            )
        }
    }

    @Test
    fun `delayed hls delete does not block session expiry`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = { sampleTechnicalInfo(probeState = "pending") }
        val session = FakeSessionGateway()
        val engine = FakePlaybackEngine()
        val deleteStarted = CompletableDeferred<Unit>()
        val deleteGate = CompletableDeferred<Unit>()
        gateway.endHlsHandler = { _, _ ->
            deleteStarted.complete(Unit)
            deleteGate.await()
        }
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            session = session,
            engine = engine
        )
        viewModel.load("item-1", "Adaptive")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }

        engine.emit(PlaybackEngineEvent.Failed(statusCode = 401))
        awaitCondition { session.unauthorizedCalls == 1 }
        awaitCondition { deleteStarted.isCompleted }
        assertNull(session.session.value)
        assertEquals("hls-session-1", gateway.endHlsRequests.single().sessionId)
        deleteGate.complete(Unit)
        awaitCondition { viewModel.uiState.value.phase == PlaybackUiPhase.Idle }
    }

    @Test
    fun `automatic paused event saves final progress without duplicates`() = runTest {
        val gateway = FakePlaybackGateway()
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine
        )
        viewModel.load("item-1", "Arrival")
        awaitCondition { engine.prepares.size == 1 }
        engine.duration = 100_000L
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        engine.positionMs = 25_000L

        engine.emit(PlaybackEngineEvent.Paused)
        awaitCondition { gateway.updateRequests.size == 1 }
        assertEquals(25.0, gateway.updateRequests.single().second.positionSeconds, 0.0)
        assertFalse(viewModel.uiState.value.isPlaying)

        engine.emit(PlaybackEngineEvent.Paused)
        withContext(Dispatchers.Default) { delay(40L) }
        assertEquals(1, gateway.updateRequests.size)
    }

    @Test
    fun `mismatched saved playback state item id is ignored`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = { sampleTechnicalInfo() }
        gateway.playbackStateHandler = {
            samplePlaybackState(
                itemId = "other-item",
                positionSeconds = 50.0,
                durationSeconds = 100.0
            )
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine
        )

        viewModel.load("item-1", "Arrival")
        awaitCondition { engine.prepares.size == 1 }

        assertEquals(0L, engine.prepares.single().startPositionMs)
        assertNull(gateway.directStartSeconds.single())
        assertFalse(engine.prepares.single().request.source.url.contains("start_seconds"))
    }
}
