package blue.mariner.mariner.playback

import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackEngineEvent
import blue.mariner.mariner.core.playback.PlaybackMode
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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class PlaybackHardeningTest : PlaybackViewModelFixture() {
    private fun probePendingOnlyForOldItem() {
        gateway.technicalInfoHandler = { itemId ->
            if (itemId == "item-old") {
                sampleTechnicalInfo(probeState = "pending")
            } else {
                sampleTechnicalInfo(itemId = itemId)
            }
        }
    }

    @Test
    fun `unknown hls duration never fabricates duration or writes completion`() = runTest {
        pendingProbe()
        gateway.startHlsHandler = { request ->
            hlsResponse(request, "live-session", durationSeconds = 0.0)
        }
        engine.duration = 10_000L
        val viewModel = createPlayer()
        viewModel.loadReady("Live")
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
        gateway.technicalInfoHandler = {
            sampleTechnicalInfo(container = "asf", durationSeconds = 300.0)
        }
        gateway.startHlsHandler = { request ->
            hlsResponse(
                request,
                "hls-session-1",
                durationSeconds = 0.0,
                masterUrl = "/api/v1/hls/session-1/master.m3u8"
            )
        }
        engine.duration = 10_000L
        val viewModel = createPlayer()
        viewModel.loadReady("Reliable")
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
        pendingProbe()
        val statuses = mutableListOf(404, 503, 200)
        gateway.hlsPlaylistStatusHandler = {
            if (statuses.isNotEmpty()) statuses.removeAt(0) else 200
        }
        val viewModel = createPlayer()

        viewModel.prepareFirst("Adaptive")

        assertEquals(
            List(3) { "/api/v1/hls/session-1/master.m3u8" },
            gateway.hlsPlaylistStatusRequests
        )
        assertEquals(1, gateway.startHlsRequests.size)
        assertEquals(PlaybackMode.Hls, engine.prepares.single().request.source.mode)
    }

    @Test
    fun `hls playlist persistent 404 times out deletes session and shows localized error`() =
        runTest {
            pendingProbe()
            gateway.hlsPlaylistStatusHandler = { 404 }
            val timing = testPlaybackTiming.copy(
                hlsPlaylistPollIntervalMs = 5L,
                hlsPlaylistTimeoutMs = 40L
            )
            val viewModel = createPlayer(timing = timing)

            viewModel.load("item-1", "Adaptive")
            viewModel.assertFailure(R.string.playback_errorPlaylistTimeout)
            assertTrue(gateway.hlsPlaylistStatusRequests.size >= 2)
            assertTrue(engine.prepares.isEmpty())
            assertSingleDelete("hls-session-1")
            assertEquals("client-session-1", gateway.endHlsRequests.single().clientSessionId)
        }

    @Test
    fun `closing during playlist polling cancels and deletes hls session`() = runTest {
        pendingProbe()
        gateway.hlsPlaylistStatusHandler = { 404 }
        val timing = testPlaybackTiming.copy(
            hlsPlaylistPollIntervalMs = 10L,
            hlsPlaylistTimeoutMs = 1_000L
        )
        val viewModel = createPlayer(timing = timing)

        viewModel.load("item-1", "Adaptive")
        awaitCondition { gateway.hlsPlaylistStatusRequests.isNotEmpty() }
        assertEquals(0, gateway.endHlsRequests.size)
        viewModel.close()

        assertSingleDelete("hls-session-1")
        assertTrue(engine.prepares.isEmpty())
        assertEquals(PlaybackUiPhase.Idle, viewModel.uiState.value.phase)
    }

    @Test
    fun `stale playlist polling after item replacement is fenced and deleted`() = runTest {
        probePendingOnlyForOldItem()
        gateway.hlsPlaylistStatusHandler = { 404 }
        val timing = testPlaybackTiming.copy(
            hlsPlaylistPollIntervalMs = 10L,
            hlsPlaylistTimeoutMs = 1_000L
        )
        val viewModel = createPlayer(timing = timing)

        viewModel.load("item-old", "Old")
        awaitCondition { gateway.hlsPlaylistStatusRequests.isNotEmpty() }
        viewModel.prepareFirst("New", itemId = "item-new")

        assertEquals(PlaybackMode.Direct, engine.prepares.single().request.source.mode)
        assertEquals(listOf("item-new"), gateway.directRequests)
        assertSingleDelete("hls-session-1")
        assertEquals("New", viewModel.uiState.value.title)
        assertEquals(1, gateway.startHlsRequests.size)
    }

    @Test
    fun `playlist 401 routes session expiry and deletes hls session`() = runTest {
        pendingProbe()
        gateway.hlsPlaylistStatusHandler = { 401 }
        val viewModel = createPlayer()

        viewModel.load("item-1", "Adaptive")
        awaitCondition { session.unauthorizedCalls == 1 && gateway.endHlsRequests.size == 1 }

        assertExpired()
        assertTrue(engine.prepares.isEmpty())
        awaitCondition { viewModel.uiState.value.phase == PlaybackUiPhase.Idle }
    }

    @Test
    fun `far forward hls seek reanchors fresh session and preserves play intent`() = runTest {
        resumedHls(100.0)
        val viewModel = createPlayer()

        viewModel.prepareFirst("Adaptive")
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
        assertSingleDelete("hls-session-1")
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
        gateway.technicalInfoHandler = {
            started.complete(Unit)
            release.await()
            sampleTechnicalInfo()
        }
        val viewModel = createPlayer()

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
        val viewModel = createPlayer()

        viewModel.prepareFirst("Arrival")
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
        pendingProbe()
        var calls = 0
        gateway.startHlsHandler = { request ->
            calls += 1
            if (calls <= 2) throw MarinerError.Server(503, "busy", "busy")
            hlsResponse(
                request,
                "hls-session-$calls",
                masterUrl = "/api/v1/hls/session-$calls/master.m3u8"
            )
        }
        val viewModel = createPlayer()

        viewModel.prepareFirst("Adaptive")

        assertEquals(3, gateway.startHlsRequests.size)
        assertEquals(1, gateway.hlsPlaylistStatusRequests.size)
        assertEquals(PlaybackMode.Hls, viewModel.uiState.value.mode)
    }

    @Test
    fun `hls start 503 exhaustion preserves typed localized failure`() = runTest {
        pendingProbe()
        gateway.startHlsHandler = {
            throw MarinerError.Server(503, "busy raw prose", "busy")
        }
        val viewModel = createPlayer()

        viewModel.load("item-1", "Adaptive")
        val message = viewModel.assertFailure(R.string.errors_requestFailed)
        assertFalse(message.contains("busy raw prose"))
        assertEquals(3, gateway.startHlsRequests.size)
        assertTrue(gateway.hlsPlaylistStatusRequests.isEmpty())
        assertTrue(engine.prepares.isEmpty())
    }

    @Test
    fun `stale hls start retry after item replacement is fenced`() = runTest {
        probePendingOnlyForOldItem()
        var oldCalls = 0
        val timing = testPlaybackTiming.copy(hlsStartRetryDelaysMs = listOf(60L))
        val viewModel = createPlayer(timing = timing)
        gateway.startHlsHandler = { first ->
            oldCalls += 1
            if (oldCalls == 1) throw MarinerError.Server(503, "busy", "busy")
            hlsResponse(first, "late-$oldCalls")
        }

        viewModel.load("item-old", "Old")
        awaitCondition { gateway.startHlsRequests.size == 1 }
        viewModel.prepareFirst("New", itemId = "item-new")
        withContext(Dispatchers.Default) { delay(100L) }

        assertEquals(1, gateway.startHlsRequests.size)
        assertEquals(listOf("item-new"), gateway.directRequests)
        assertEquals(PlaybackMode.Direct, engine.prepares.single().request.source.mode)
        assertEquals("item-new", viewModel.uiState.value.itemId)
        assertFalse(viewModel.uiState.value.phase is PlaybackUiPhase.Failed)
    }

    @Test
    fun `malformed master playlist url fails safely and deletes session`() = runTest {
        pendingProbe()
        gateway.hlsMediaRequestFailure = IllegalArgumentException("malformed url")
        val viewModel = createPlayer()

        viewModel.load("item-1", "Adaptive")
        val message = viewModel.assertFailure(R.string.playback_errorMessage)
        assertFalse(message.contains("malformed url"))
        assertSingleDelete("hls-session-1")
        assertTrue(engine.prepares.isEmpty())
    }

    @Test
    fun `synchronous engine prepare failure fails safely and ends hls session`() = runTest {
        pendingProbe()
        engine.prepareFailure = IllegalStateException("engine exploded")
        val viewModel = createPlayer()

        viewModel.load("item-1", "Adaptive")
        viewModel.assertFailure(R.string.playback_errorMessage)
        assertEquals(1, engine.prepares.size)
        assertSingleDelete("hls-session-1")
    }

    @Test
    fun `replay after ended starts at zero while gated final completion still persists`() =
        runTest {
            gateway.technicalInfoHandler = { sampleTechnicalInfo() }
            gateway.playbackStateHandler = {
                samplePlaybackState(positionSeconds = 80.0, durationSeconds = 100.0)
            }
            val viewModel = createPlayer()

            viewModel.prepareFirst("Arrival")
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
        gateway.technicalInfoHandler = { hdrTechnicalInfo() }
        gateway.startHlsHandler = { request ->
            hlsResponse(request, "hls-hdr", durationSeconds = 300.0).copy(
                activeTiers = listOf("1080p")
            )
        }
        val viewModel = createPlayer(capabilities = hdrCapabilities)

        viewModel.prepareFirst("HDR")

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
            val isolatedGateway = FakePlaybackGateway().apply {
                technicalInfoHandler = { sampleTechnicalInfo(probeState = "pending") }
            }
            val isolatedEngine = FakePlaybackEngine()
            val viewModel = mainDispatcherRule.createPlaybackViewModel(
                context,
                gateway = isolatedGateway,
                engine = isolatedEngine
            )
            viewModel.load("item-1", "Adaptive")
            viewModel.readyFirstSource(isolatedEngine)

            isolatedEngine.emit(
                PlaybackEngineEvent.Failed(statusCode = status, code = "server_code")
            )
            viewModel.assertFailure(messageResource)
        }
    }

    @Test
    fun `delayed hls delete does not block session expiry`() = runTest {
        pendingProbe()
        val deleteStarted = CompletableDeferred<Unit>()
        val deleteGate = CompletableDeferred<Unit>()
        gateway.endHlsHandler = { _, _ ->
            deleteStarted.complete(Unit)
            deleteGate.await()
        }
        val viewModel = createPlayer()
        viewModel.loadReady("Adaptive")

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
        val viewModel = createPlayer()
        viewModel.loadReady("Arrival", durationMs = 100_000L)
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
        gateway.technicalInfoHandler = { sampleTechnicalInfo() }
        gateway.playbackStateHandler = {
            samplePlaybackState(
                itemId = "other-item",
                positionSeconds = 50.0,
                durationSeconds = 100.0
            )
        }
        val viewModel = createPlayer()

        viewModel.prepareFirst("Arrival")

        assertEquals(0L, engine.prepares.single().startPositionMs)
        assertNull(gateway.directStartSeconds.single())
        assertFalse(engine.prepares.single().request.source.url.contains("start_seconds"))
    }
}
