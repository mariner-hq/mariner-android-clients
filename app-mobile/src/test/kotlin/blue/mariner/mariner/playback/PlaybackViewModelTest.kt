package blue.mariner.mariner.playback

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.HlsSessionResponse
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackReason
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.testSession
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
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
class PlaybackViewModelTest {
    @get:Rule
    val mainDispatcherRule = PlaybackTestRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `direct plan requests stream and resumes saved position`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = { sampleTechnicalInfo(itemId = it) }
        gateway.playbackStateHandler = {
            samplePlaybackState(positionSeconds = 30.0, durationSeconds = 100.0)
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine
        )

        viewModel.load("item-1", "Arrival")
        awaitCondition { engine.prepares.size == 1 }

        assertEquals(listOf("item-1"), gateway.technicalInfoRequests)
        assertEquals(listOf("item-1"), gateway.playbackStateRequests)
        assertEquals(listOf("item-1"), gateway.directRequests)
        assertTrue(gateway.startHlsRequests.isEmpty())
        val prepare = engine.prepares.single()
        assertEquals(PlaybackMode.Direct, prepare.request.source.mode)
        assertEquals(
            "https://media.example.com/api/v1/items/item-1/stream?start_seconds=30.0",
            prepare.request.source.url
        )
        assertEquals(30.0, gateway.directStartSeconds.single() ?: -1.0, 0.0)
        assertEquals(30_000L, prepare.startPositionMs)
        assertTrue(prepare.playWhenReady)
        val loading = viewModel.uiState.value
        assertEquals("Arrival", loading.title)
        assertEquals(PlaybackMode.Direct, loading.mode)
        assertEquals(PlaybackReason.DirectSupported, loading.reason)
        assertEquals(PlaybackUiPhase.Loading, loading.phase)

        engine.duration = 100_000L
        engine.emit(PlaybackEngineEvent.Ready)
        val ready = viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        assertEquals(30_000L, ready.positionMs)
        assertEquals(100_000L, ready.durationMs)
        assertTrue(ready.isPlaying)
        engine.emit(PlaybackEngineEvent.Playing)
        assertTrue(viewModel.uiState.value.isPlaying)
    }

    @Test
    fun `completed saved state restarts from the beginning and missing state starts at zero`() =
        runTest {
            val gateway = FakePlaybackGateway()
            gateway.playbackStateHandler = {
                samplePlaybackState(
                    positionSeconds = 80.0,
                    durationSeconds = 100.0,
                    completed = true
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

            val secondGateway = FakePlaybackGateway()
            val secondEngine = FakePlaybackEngine()
            secondGateway.technicalInfoHandler = {
                sampleTechnicalInfo(probeState = "pending")
            }
            secondGateway.playbackStateHandler = { null }
            val second = mainDispatcherRule.createPlaybackViewModel(
                context,
                gateway = secondGateway,
                engine = secondEngine
            )
            second.load("item-2", "Second")
            awaitCondition { secondEngine.prepares.size == 1 }
            assertEquals(0.0, secondGateway.startHlsRequests.single().startSeconds ?: -1.0, 0.0)
            assertEquals(
                PlaybackReason.ProbePending,
                second.uiState.value.reason
            )
        }

    @Test
    fun `hls session requests resume hdr client id and tracks absolute position`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = {
            sampleTechnicalInfo(
                itemId = it,
                videoCodec = "h264",
                videoPixFmt = "yuv420p10le",
                sourceHdr = true,
                highBitDepth = true,
                hdrOutputAvailable = true,
                hdrOutputCodec = "hevc",
                durationSeconds = 300.0
            )
        }
        gateway.playbackStateHandler = {
            samplePlaybackState(positionSeconds = 120.5, durationSeconds = 300.0)
        }
        gateway.startHlsHandler = { request ->
            HlsSessionResponse(
                sessionId = "session-hdr",
                masterPlaylistUrl = "/api/v1/hls/session-hdr/master.m3u8",
                activeTiers = listOf("1080p"),
                durationSeconds = 300.0,
                startSeconds = request.startSeconds ?: 0.0,
                deliveredMode = "hdr"
            )
        }
        val engine = FakePlaybackEngine()
        val ticker = FakePlaybackTicker()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine,
            ticker = ticker,
            capabilities = hdrCapabilities
        )

        viewModel.load("item-1", "HDR Movie")
        awaitCondition { engine.prepares.size == 1 }

        val start = gateway.startHlsRequests.single()
        assertEquals("item-1", start.itemId)
        assertEquals(120.5, start.startSeconds ?: 0.0, 0.0)
        assertEquals("client-session-1", start.clientSessionId)
        assertEquals(null, start.subtitleTrackId)
        assertEquals(true, start.hdr)
        assertEquals(listOf("/api/v1/hls/session-hdr/master.m3u8"), gateway.hlsMediaRequests)
        val prepare = engine.prepares.single()
        assertEquals(PlaybackMode.Hls, prepare.request.source.mode)
        assertEquals(
            "https://media.example.com/api/v1/hls/session-hdr/master.m3u8",
            prepare.request.source.url
        )
        assertEquals(0L, prepare.startPositionMs)
        assertEquals(PlaybackMode.Hls, viewModel.uiState.value.mode)
        assertEquals(PlaybackReason.HdrUnsupported, viewModel.uiState.value.reason)
        assertEquals(120_500L, viewModel.uiState.value.positionMs)

        engine.emit(PlaybackEngineEvent.Ready)
        awaitCondition { viewModel.uiState.value.phase == PlaybackUiPhase.Ready }
        engine.positionMs = 10_000L
        ticker.tick()
        awaitCondition { viewModel.uiState.value.positionMs == 130_500L }
        assertEquals(300_000L, viewModel.uiState.value.durationMs)
        awaitCondition { gateway.updateRequests.size == 1 }
        assertEquals(130.5, gateway.updateRequests.single().second.positionSeconds, 0.001)
    }

    @Test
    fun `hls seek is relative to session start and backward seek reanchors session`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = { sampleTechnicalInfo(probeState = "pending") }
        gateway.playbackStateHandler = {
            samplePlaybackState(positionSeconds = 120.5, durationSeconds = 300.0)
        }
        gateway.startHlsHandler = { request ->
            HlsSessionResponse(
                sessionId = "hls-session-${gateway.startHlsRequests.size}",
                masterPlaylistUrl = "/api/v1/hls/session-" +
                    "${gateway.startHlsRequests.size}/master.m3u8",
                activeTiers = listOf("720p"),
                durationSeconds = 300.0,
                startSeconds = request.startSeconds ?: 0.0,
                deliveredMode = "sdr_tone_mapped"
            )
        }
        val engine = FakePlaybackEngine()
        val ticker = FakePlaybackTicker()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine,
            ticker = ticker
        )
        viewModel.load("item-1", "Adaptive")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }

        viewModel.seekTo(150_000L)
        awaitCondition { engine.seekCalls.size == 1 }
        assertEquals(listOf(29_500L), engine.seekCalls)
        assertEquals(150_000L, viewModel.uiState.value.positionMs)
        awaitCondition { gateway.updateRequests.isNotEmpty() }
        assertEquals(150.0, gateway.updateRequests.last().second.positionSeconds, 0.0)

        viewModel.seekTo(30_000L)
        awaitCondition { engine.prepares.size == 2 }
        awaitCondition { gateway.endHlsRequests.size == 1 }
        assertEquals("hls-session-1", gateway.endHlsRequests.single().sessionId)
        assertEquals("client-session-1", gateway.endHlsRequests.single().clientSessionId)
        assertEquals(2, gateway.startHlsRequests.size)
        assertEquals(30.0, gateway.startHlsRequests.last().startSeconds ?: -1.0, 0.0)
        assertEquals("client-session-2", gateway.startHlsRequests.last().clientSessionId)
        assertEquals(1, engine.releaseCount)
        assertEquals(30_000L, viewModel.uiState.value.positionMs)
        viewModel.close()
        awaitCondition { gateway.endHlsRequests.size == 2 }
        assertEquals("hls-session-2", gateway.endHlsRequests.last().sessionId)
    }

    @Test
    fun `sd hls starts at zero without hdr and close ends session once`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = { sampleTechnicalInfo(container = "asf") }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine
        )

        viewModel.load("item-1", "Adaptive")
        awaitCondition { engine.prepares.size == 1 }
        val start = gateway.startHlsRequests.single()
        assertEquals(0.0, start.startSeconds ?: -1.0, 0.0)
        assertEquals(null, start.hdr)
        val sessionId = "hls-session-1"
        assertEquals(PlaybackReason.ContainerUnsupported, viewModel.uiState.value.reason)

        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        viewModel.close()
        awaitCondition { gateway.endHlsRequests.size == 1 }
        val ended = gateway.endHlsRequests.single()
        assertEquals(sessionId, ended.sessionId)
        assertEquals("client-session-1", ended.clientSessionId)
        assertEquals(1, engine.releaseCount)

        viewModel.close()
        engine.emit(PlaybackEngineEvent.Failed())
        assertEquals(1, gateway.endHlsRequests.size)
        assertEquals(1, engine.releaseCount)
        assertEquals(PlaybackUiPhase.Idle, viewModel.uiState.value.phase)
    }

    @Test
    fun `progress sync saves periodic throttles explicit seek pause and close final`() = runTest {
        val gateway = FakePlaybackGateway()
        val engine = FakePlaybackEngine()
        val ticker = FakePlaybackTicker()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine,
            ticker = ticker
        )
        viewModel.load("item-1", "Arrival")
        awaitCondition { engine.prepares.size == 1 }
        engine.duration = 100_000L
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }

        engine.positionMs = 10_000L
        ticker.tick()
        awaitCondition { gateway.updateRequests.size == 1 }
        assertEquals(10.0, gateway.updateRequests.last().second.positionSeconds, 0.0)

        engine.positionMs = 12_000L
        ticker.tick()
        awaitCondition { viewModel.uiState.value.positionMs == 12_000L }
        assertEquals(1, gateway.updateRequests.size)

        viewModel.seekTo(12_500L)
        awaitCondition { gateway.updateRequests.size == 2 }
        assertEquals(listOf(12_500L), engine.seekCalls)
        assertEquals(12.5, gateway.updateRequests.last().second.positionSeconds, 0.0)
        assertEquals(12_500L, viewModel.uiState.value.positionMs)

        viewModel.togglePlayPause()
        assertEquals(1, engine.pauseCalls)
        awaitCondition { gateway.updateRequests.size == 3 }
        assertEquals(12.5, gateway.updateRequests.last().second.positionSeconds, 0.0)
        assertFalse(viewModel.uiState.value.isPlaying)

        viewModel.togglePlayPause()
        assertEquals(1, engine.playCalls)
        assertTrue(viewModel.uiState.value.isPlaying)
        engine.positionMs = 20_000L
        viewModel.close()
        awaitCondition { gateway.updateRequests.size == 4 }
        assertEquals(20.0, gateway.updateRequests.last().second.positionSeconds, 0.0)
        assertEquals(1, engine.releaseCount)
    }

    @Test
    fun `failed progress save leaves policy state retryable`() = runTest {
        val gateway = FakePlaybackGateway()
        var calls = 0
        gateway.updateHandler = { itemId, request ->
            calls += 1
            if (calls == 1) throw MarinerError.Server(500)
            samplePlaybackState(
                itemId = itemId,
                positionSeconds = request.positionSeconds,
                durationSeconds = request.durationSeconds
            )
        }
        val engine = FakePlaybackEngine()
        val ticker = FakePlaybackTicker()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine,
            ticker = ticker
        )
        viewModel.load("item-1", "Arrival")
        awaitCondition { engine.prepares.size == 1 }
        engine.duration = 100_000L
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }

        val first = CompletableDeferred<Unit>()
        gateway.updateHandler = { itemId, request ->
            calls += 1
            if (calls == 1) {
                first.complete(Unit)
                throw MarinerError.Server(500)
            }
            samplePlaybackState(
                itemId = itemId,
                positionSeconds = request.positionSeconds,
                durationSeconds = request.durationSeconds
            )
        }
        engine.positionMs = 15_000L
        ticker.tick()
        awaitCondition { gateway.updateRequests.size == 1 }
        awaitCondition { first.isCompleted }
        ticker.tick()
        awaitCondition { gateway.updateRequests.size == 2 }
        assertEquals(15.0, gateway.updateRequests.last().second.positionSeconds, 0.0)
        ticker.tick()
        awaitCondition { viewModel.uiState.value.positionMs == 15_000L }
        assertEquals(2, gateway.updateRequests.size)
    }

    @Test
    fun `direct runtime failure falls back once to hls at current position and preserves pause`() =
        runTest {
            val gateway = FakePlaybackGateway()
            gateway.technicalInfoHandler = {
                sampleTechnicalInfo(
                    videoCodec = "h264",
                    videoPixFmt = "yuv420p10le",
                    sourceHdr = true,
                    highBitDepth = true,
                    hdrOutputAvailable = true,
                    hdrOutputCodec = "hevc"
                )
            }
            gateway.startHlsHandler = { request ->
                HlsSessionResponse(
                    sessionId = "fallback-session",
                    masterPlaylistUrl = "/api/v1/hls/fallback-session/master.m3u8",
                    activeTiers = listOf("720p"),
                    durationSeconds = 100.0,
                    startSeconds = request.startSeconds ?: 0.0,
                    deliveredMode = "hdr"
                )
            }
            val engine = FakePlaybackEngine()
            val capabilities = blue.mariner.mariner.core.playback.PlaybackCapabilities(
                highBitDepthVideoCodecs = setOf("h264", "hevc"),
                hdrVideoCodecs = setOf("h264", "hevc")
            )
            val viewModel = mainDispatcherRule.createPlaybackViewModel(
                context = context,
                gateway = gateway,
                engine = engine,
                capabilities = capabilities
            )
            viewModel.load("item-1", "HDR")
            awaitCondition { engine.prepares.size == 1 }
            assertEquals(PlaybackMode.Direct, engine.prepares.single().request.source.mode)
            engine.duration = 100_000L
            engine.emit(PlaybackEngineEvent.Ready)
            viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }

            viewModel.togglePlayPause()
            engine.positionMs = 25_000L
            engine.emit(PlaybackEngineEvent.Failed())
            awaitCondition { engine.prepares.size == 2 }
            val fallback = engine.prepares.last()
            assertEquals(PlaybackMode.Hls, fallback.request.source.mode)
            assertEquals(0L, fallback.startPositionMs)
            assertFalse(fallback.playWhenReady)
            val start = gateway.startHlsRequests.single()
            assertEquals(25.0, start.startSeconds ?: -1.0, 0.0)
            assertEquals("client-session-1", start.clientSessionId)
            assertEquals(true, start.hdr)
            val state = viewModel.uiState.value
            assertEquals(PlaybackMode.Hls, state.mode)
            assertEquals(PlaybackReason.PlaybackError, state.reason)
            assertTrue(state.isFallback)

            engine.emit(PlaybackEngineEvent.Ready)
            viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
            engine.emit(PlaybackEngineEvent.Failed())
            val failed = viewModel.uiState.awaitState { it.phase is PlaybackUiPhase.Failed }
            assertEquals(
                context.getString(R.string.playback_errorMessage),
                (failed.phase as PlaybackUiPhase.Failed).message
            )
            assertEquals(1, gateway.startHlsRequests.size)
            assertEquals(2, engine.releaseCount)
            awaitCondition { gateway.endHlsRequests.size == 1 }
            assertEquals("fallback-session", gateway.endHlsRequests.single().sessionId)
            assertEquals("client-session-1", gateway.endHlsRequests.single().clientSessionId)
        }

    @Test
    fun `hls failure ends session and retry starts fresh with a new client session id`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = { sampleTechnicalInfo(probeState = "pending") }
        gateway.startHlsHandler = { request ->
            HlsSessionResponse(
                sessionId = "session-${gateway.startHlsRequests.size}",
                masterPlaylistUrl = "/api/v1/hls/session-" +
                    "${gateway.startHlsRequests.size}/master.m3u8",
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
        engine.emit(PlaybackEngineEvent.Failed())
        val failed = viewModel.uiState.awaitState { it.phase is PlaybackUiPhase.Failed }
        assertEquals(
            context.getString(R.string.playback_errorMessage),
            (failed.phase as PlaybackUiPhase.Failed).message
        )
        awaitCondition { gateway.endHlsRequests.size == 1 }
        assertEquals("session-1", gateway.endHlsRequests.single().sessionId)
        assertEquals("client-session-1", gateway.endHlsRequests.single().clientSessionId)
        assertEquals(1, engine.releaseCount)

        viewModel.retry()
        awaitCondition { engine.prepares.size == 2 }
        val retryStart = gateway.startHlsRequests[1]
        assertEquals("client-session-2", retryStart.clientSessionId)
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        viewModel.close()
        awaitCondition { gateway.endHlsRequests.size == 2 }
        assertEquals("session-2", gateway.endHlsRequests.last().sessionId)
        assertEquals("client-session-2", gateway.endHlsRequests.last().clientSessionId)
        assertEquals(2, engine.releaseCount)
    }

    @Test
    fun `unauthorized api result routes session expiry and releases playback`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = { throw MarinerError.Unauthorized() }
        val session = FakeSessionGateway()
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            session = session,
            engine = engine
        )

        viewModel.load("item-1", "Arrival")
        awaitCondition { session.unauthorizedCalls == 1 }

        assertEquals(1, session.unauthorizedCalls)
        assertNull(session.session.value)
        assertTrue(engine.prepares.isEmpty())
        assertEquals(0, engine.releaseCount)
        assertEquals(PlaybackUiPhase.Idle, viewModel.uiState.value.phase)
    }

    @Test
    fun `engine 401 on active hls ends session releases player and routes expiry`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = { sampleTechnicalInfo(probeState = "pending") }
        val session = FakeSessionGateway()
        val engine = FakePlaybackEngine()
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

        engine.emit(PlaybackEngineEvent.Failed(unauthorized = true))
        awaitCondition { session.unauthorizedCalls == 1 && gateway.endHlsRequests.size == 1 }

        assertEquals("hls-session-1", gateway.endHlsRequests.single().sessionId)
        assertEquals("client-session-1", gateway.endHlsRequests.single().clientSessionId)
        assertEquals(1, engine.releaseCount)
        assertEquals(1, session.unauthorizedCalls)
        assertNull(session.session.value)
        assertEquals(PlaybackUiPhase.Idle, viewModel.uiState.value.phase)
    }

    @Test
    fun `progress save 401 routes session expiry and releases playback`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.updateHandler = { _, _ -> throw MarinerError.Unauthorized() }
        val session = FakeSessionGateway()
        val engine = FakePlaybackEngine()
        val ticker = FakePlaybackTicker()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            session = session,
            engine = engine,
            ticker = ticker
        )
        viewModel.load("item-1", "Arrival")
        awaitCondition { engine.prepares.size == 1 }
        engine.duration = 100_000L
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }

        engine.positionMs = 20_000L
        ticker.tick()
        awaitCondition { session.unauthorizedCalls == 1 }

        assertEquals(1, session.unauthorizedCalls)
        assertNull(session.session.value)
        assertEquals(1, engine.releaseCount)
        assertEquals(PlaybackUiPhase.Idle, viewModel.uiState.value.phase)
    }

    @Test
    fun `background pauses and saves final while staying open`() = runTest {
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
        engine.positionMs = 42_000L

        viewModel.onBackground()
        awaitCondition { gateway.updateRequests.size == 1 }
        assertEquals(42.0, gateway.updateRequests.single().second.positionSeconds, 0.0)
        assertEquals(1, engine.pauseCalls)
        assertFalse(viewModel.uiState.value.isPlaying)
        assertEquals(0, engine.releaseCount)

        viewModel.onBackground()
        assertEquals(1, gateway.updateRequests.size)
        viewModel.onForeground()
        assertFalse(viewModel.uiState.value.isPlaying)
        assertEquals(0, engine.playCalls)
    }

    @Test
    fun `stale item response after replacement is fenced`() = runTest {
        val gateway = FakePlaybackGateway()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        gateway.technicalInfoHandler = { itemId ->
            if (itemId == "item-old") {
                started.complete(Unit)
                release.await()
            }
            sampleTechnicalInfo(itemId = itemId)
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine
        )

        viewModel.load("item-old", "Old")
        awaitCondition { started.isCompleted }
        viewModel.load("item-new", "New")
        awaitCondition { engine.prepares.size == 1 }
        release.complete(Unit)
        awaitCondition { viewModel.uiState.value.itemId == "item-new" }

        assertEquals(listOf("item-old", "item-new"), gateway.technicalInfoRequests)
        assertEquals(listOf("item-new"), gateway.directRequests)
        assertEquals(1, engine.prepares.size)
        assertEquals("New", viewModel.uiState.value.title)
    }

    @Test
    fun `playback expiry waiting at the store cannot clear a same-account replacement`() = runTest {
        val session = PlaybackExpiryFixture()
        val original = session.currentSignOutFence()
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = { throw MarinerError.Unauthorized() }
        val model = mainDispatcherRule.createPlaybackViewModel(context, gateway, session)

        model.load("item-1", "Arrival")
        assertEquals(original, session.dispatched.await())
        session.owner.relogin()
        model.uiState.awaitState { it.phase == PlaybackUiPhase.Idle }
        session.release.complete(Unit)

        assertFalse(session.expired.await())
        assertEquals(0, session.owner.unauthorizedCalls)
        assertEquals("user-1", session.session.value?.userId)
    }

    @Test
    fun `late progress 401 after same-account sign-in leaves new playback alone`() = runTest {
        val session = PlaybackExpiryFixture()
        val gateway = FakePlaybackGateway()
        val reply = CompletableDeferred<Unit>()
        gateway.updateHandler = { _, _ ->
            reply.await()
            throw MarinerError.Unauthorized()
        }
        val engine = FakePlaybackEngine()
        val ticker = FakePlaybackTicker()
        val model = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            session = session,
            engine = engine,
            ticker = ticker
        )
        model.load("item-1", "Arrival")
        model.readyFirstSource(engine)
        engine.positionMs = 15_000L
        ticker.tick()
        awaitCondition { gateway.updateRequests.size == 1 }
        session.owner.relogin()
        awaitCondition { engine.releaseCount == 1 }
        model.load("item-2", "Replacement")
        awaitCondition { engine.prepares.size == 2 }
        reply.complete(Unit)

        assertFalse(session.dispatched.isCompleted)
        assertEquals("item-2", model.uiState.value.itemId)
        assertEquals(1, engine.releaseCount)
    }

    @Test
    fun `stale progress save after account switch does not alter new session state`() = runTest {
        val gateway = FakePlaybackGateway()
        val updateGate = CompletableDeferred<Unit>()
        val updateStarted = CompletableDeferred<Unit>()
        val session = FakeSessionGateway()
        val engine = FakePlaybackEngine()
        val ticker = FakePlaybackTicker()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            session = session,
            engine = engine,
            ticker = ticker
        )
        viewModel.load("item-1", "Arrival")
        awaitCondition { engine.prepares.size == 1 }
        engine.duration = 100_000L
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        gateway.updateHandler = { itemId, request ->
            updateStarted.complete(Unit)
            updateGate.await()
            samplePlaybackState(
                itemId = itemId,
                positionSeconds = request.positionSeconds,
                durationSeconds = request.durationSeconds
            )
        }
        engine.positionMs = 15_000L
        ticker.tick()
        awaitCondition { updateStarted.isCompleted }

        session.sessionState.value = testSession(userId = "user-2", username = "other")
        awaitCondition { engine.releaseCount == 1 }
        updateGate.complete(Unit)

        assertEquals(PlaybackUiPhase.Idle, viewModel.uiState.value.phase)
        assertEquals("", viewModel.uiState.value.itemId)
        assertEquals(0, session.unauthorizedCalls)
        assertEquals(1, gateway.updateRequests.size)
    }

    @Test
    fun `sign out and account switch release player and hls session`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = { sampleTechnicalInfo(probeState = "pending") }
        val session = FakeSessionGateway()
        val engine = FakePlaybackEngine()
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

        session.sessionState.value = testSession(userId = "user-2", username = "other")
        awaitCondition { engine.releaseCount == 1 && gateway.endHlsRequests.size == 1 }

        assertEquals("hls-session-1", gateway.endHlsRequests.single().sessionId)
        assertEquals("client-session-1", gateway.endHlsRequests.single().clientSessionId)
        assertEquals(PlaybackUiPhase.Idle, viewModel.uiState.value.phase)

        val signOutGateway = FakePlaybackGateway()
        val signOutEngine = FakePlaybackEngine()
        val signOutSession = FakeSessionGateway()
        val signOutViewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = signOutGateway,
            session = signOutSession,
            engine = signOutEngine
        )
        signOutViewModel.load("item-2", "Arrival")
        awaitCondition { signOutEngine.prepares.size == 1 }
        signOutSession.sessionState.value = null
        awaitCondition { signOutEngine.releaseCount == 1 }
        assertEquals(PlaybackUiPhase.Idle, signOutViewModel.uiState.value.phase)
    }

    @Test
    fun `api network failure maps localized playback error and retry reloads`() = runTest {
        val gateway = FakePlaybackGateway()
        var calls = 0
        gateway.technicalInfoHandler = { itemId ->
            calls += 1
            if (calls == 1) throw MarinerError.Network(IOException("offline"))
            sampleTechnicalInfo(itemId = itemId)
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine
        )

        viewModel.load("item-1", "Arrival")
        val failed = viewModel.uiState.awaitState { it.phase is PlaybackUiPhase.Failed }
        assertEquals(
            context.getString(R.string.errors_offline),
            (failed.phase as PlaybackUiPhase.Failed).message
        )
        assertEquals(0, engine.prepares.size)

        viewModel.retry()
        awaitCondition { engine.prepares.size == 1 }
        assertEquals(2, gateway.technicalInfoRequests.size)
    }

    @Test
    fun `network failure on hls start maps localized message`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = { sampleTechnicalInfo(probeState = "pending") }
        gateway.startHlsHandler = { throw MarinerError.Server(500, "raw server prose") }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine
        )

        viewModel.load("item-1", "Adaptive")
        val failed = viewModel.uiState.awaitState { it.phase is PlaybackUiPhase.Failed }
        val message = (failed.phase as PlaybackUiPhase.Failed).message
        assertEquals(context.getString(R.string.errors_requestFailed), message)
        assertFalse(message.contains("raw server prose"))
        assertEquals(0, engine.prepares.size)
    }
}
