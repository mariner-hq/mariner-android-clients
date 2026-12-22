package blue.mariner.mariner.playback

import android.app.Activity
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.HlsSessionResponse
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.testSession
import blue.mariner.mariner.downloads.sampleLocalCopy
import blue.mariner.mariner.offline.OfflineLocalPlaybackState
import java.nio.file.Files
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaybackBackgroundRecoveryTest {
    @get:Rule
    val mainDispatcherRule = PlaybackTestRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun hlsResponse(
        request: HlsStartRequest,
        index: Int,
        durationSeconds: Double = 100.0
    ): HlsSessionResponse = HlsSessionResponse(
        sessionId = "session-$index",
        masterPlaylistUrl = "/api/v1/hls/session-$index/master.m3u8",
        activeTiers = listOf("720p"),
        durationSeconds = durationSeconds,
        startSeconds = request.startSeconds ?: 0.0,
        deliveredMode = "sdr_tone_mapped"
    )

    private fun hlsGateway(startedAtSeconds: Double = 10.0): FakePlaybackGateway =
        FakePlaybackGateway().apply {
            technicalInfoHandler = { sampleTechnicalInfo(probeState = "pending") }
            playbackStateHandler = {
                samplePlaybackState(
                    positionSeconds = startedAtSeconds,
                    durationSeconds = 100.0
                )
            }
            startHlsHandler = { request ->
                hlsResponse(request, startHlsRequests.size)
            }
        }

    @Test
    fun `background during hls playback detaches reader and explicit play rebuilds fresh source`() =
        runTest {
            val gateway = hlsGateway()
            val engine = FakePlaybackEngine()
            val viewModel = mainDispatcherRule.createPlaybackViewModel(
                context = context,
                gateway = gateway,
                engine = engine
            )
            viewModel.load("item-1", "Adaptive")
            awaitCondition { engine.prepares.size == 1 }
            assertEquals(10.0, gateway.startHlsRequests.single().startSeconds ?: -1.0, 0.0)
            engine.emit(PlaybackEngineEvent.Ready)
            viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
            engine.positionMs = 32_000L
            val oldPlaylist = engine.prepares.single().request.source.url

            viewModel.onBackground()
            awaitCondition {
                gateway.updateRequests.isNotEmpty() && gateway.endHlsRequests.size == 1
            }

            assertEquals(42.0, gateway.updateRequests.single().second.positionSeconds, 0.0)
            assertEquals("session-1", gateway.endHlsRequests.single().sessionId)
            assertEquals(1, engine.pauseCalls)
            assertEquals(1, engine.releaseCount)
            assertFalse(engine.playing)
            val parked = viewModel.uiState.value
            assertEquals(PlaybackUiPhase.Ready, parked.phase)
            assertEquals(42_000L, parked.positionMs)
            assertEquals(100_000L, parked.durationMs)
            assertEquals(PlaybackMode.Hls, parked.mode)
            assertFalse(parked.isPlaying)

            // Callbacks from the detached source cannot revive, fail or mutate parked state.
            engine.emit(PlaybackEngineEvent.Failed())
            engine.emit(PlaybackEngineEvent.Ended)
            engine.emit(PlaybackEngineEvent.Ready)
            engine.emit(PlaybackEngineEvent.Buffering)
            withContext(Dispatchers.Default) { delay(40L) }
            assertEquals(PlaybackUiPhase.Ready, viewModel.uiState.value.phase)
            assertEquals(42_000L, viewModel.uiState.value.positionMs)
            assertEquals(1, gateway.startHlsRequests.size)
            assertEquals(1, gateway.endHlsRequests.size)

            viewModel.onForeground()
            assertFalse(viewModel.uiState.value.isPlaying)
            assertEquals(0, engine.playCalls)
            assertEquals(1, engine.prepares.size)
            assertEquals(1, gateway.startHlsRequests.size)

            // Explicit Play prepares a fresh session at the captured absolute position.
            viewModel.togglePlayPause()
            awaitCondition { engine.prepares.size == 2 && gateway.startHlsRequests.size == 2 }
            val start = gateway.startHlsRequests.last()
            assertEquals(42.0, start.startSeconds ?: -1.0, 0.0)
            val freshPrepare = engine.prepares.last()
            assertTrue(freshPrepare.playWhenReady)
            assertNotEquals(oldPlaylist, freshPrepare.request.source.url)
            assertTrue(freshPrepare.request.source.url.contains("session-2"))
            assertEquals(0, engine.playCalls)
            assertEquals(42_000L, viewModel.uiState.value.positionMs)
            assertEquals(1, engine.releaseCount)

            engine.emit(PlaybackEngineEvent.Ready)
            viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
            assertTrue(viewModel.uiState.value.isPlaying)
            viewModel.close()
            awaitCondition { gateway.endHlsRequests.size == 2 }
            assertEquals("session-2", gateway.endHlsRequests.last().sessionId)
        }

    @Test
    fun `background during hls resolution defers session start until explicit play`() = runTest {
        val gateway = hlsGateway()
        val infoStarted = CompletableDeferred<Unit>()
        val releaseInfo = CompletableDeferred<Unit>()
        gateway.technicalInfoHandler = {
            infoStarted.complete(Unit)
            releaseInfo.await()
            sampleTechnicalInfo(probeState = "pending")
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine
        )
        viewModel.load("item-1", "Adaptive")
        awaitCondition { infoStarted.isCompleted }

        viewModel.onBackground()
        releaseInfo.complete(Unit)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }

        assertEquals(10_000L, viewModel.uiState.value.positionMs)
        assertTrue(engine.prepares.isEmpty())
        assertTrue(gateway.startHlsRequests.isEmpty())
        assertFalse(viewModel.uiState.value.isPlaying)

        viewModel.onForeground()
        viewModel.togglePlayPause()
        awaitCondition { engine.prepares.size == 1 && gateway.startHlsRequests.size == 1 }
        assertEquals(10.0, gateway.startHlsRequests.single().startSeconds ?: -1.0, 0.0)
        assertTrue(engine.prepares.single().playWhenReady)
        assertTrue(gateway.endHlsRequests.isEmpty())
        viewModel.close()
        awaitCondition { gateway.endHlsRequests.size == 1 }
    }

    @Test
    fun `close during in-flight hls start ends late session`() = runTest {
        val gateway = hlsGateway()
        val startEntered = CompletableDeferred<Unit>()
        val releaseStart = CompletableDeferred<Unit>()
        gateway.startHlsHandler = { request ->
            startEntered.complete(Unit)
            releaseStart.await()
            HlsSessionResponse(
                sessionId = "late-close-session",
                masterPlaylistUrl = "/api/v1/hls/late-close-session/master.m3u8",
                activeTiers = listOf("720p"),
                durationSeconds = 100.0,
                startSeconds = request.startSeconds ?: 0.0,
                deliveredMode = "sdr_tone_mapped"
            )
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine
        )
        viewModel.load("item-1", "Adaptive")
        awaitCondition { startEntered.isCompleted }

        viewModel.close()
        releaseStart.complete(Unit)
        awaitCondition { gateway.endHlsRequests.size == 1 }
        withContext(Dispatchers.Default) { delay(30L) }

        assertEquals("late-close-session", gateway.endHlsRequests.single().sessionId)
        assertTrue(engine.prepares.isEmpty())
        assertEquals(PlaybackUiPhase.Idle, viewModel.uiState.value.phase)
    }

    @Test
    fun `background during in-flight hls start ends late session for fresh play`() = runTest {
        val gateway = hlsGateway()
        val startEntered = CompletableDeferred<Unit>()
        val releaseStart = CompletableDeferred<Unit>()
        var calls = 0
        gateway.startHlsHandler = { request ->
            calls += 1
            if (calls == 1) {
                startEntered.complete(Unit)
                releaseStart.await()
                HlsSessionResponse(
                    sessionId = "late-session",
                    masterPlaylistUrl = "/api/v1/hls/late-session/master.m3u8",
                    activeTiers = listOf("720p"),
                    durationSeconds = 100.0,
                    startSeconds = request.startSeconds ?: 0.0,
                    deliveredMode = "sdr_tone_mapped"
                )
            } else {
                hlsResponse(request, calls)
            }
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine
        )
        viewModel.load("item-1", "Adaptive")
        awaitCondition { startEntered.isCompleted }
        assertTrue(engine.prepares.isEmpty())

        viewModel.onBackground()
        releaseStart.complete(Unit)
        awaitCondition { gateway.endHlsRequests.size == 1 }

        assertEquals("late-session", gateway.endHlsRequests.single().sessionId)
        assertTrue(engine.prepares.isEmpty())
        assertEquals(PlaybackUiPhase.Ready, viewModel.uiState.value.phase)
        assertFalse(viewModel.uiState.value.isPlaying)

        viewModel.onForeground()
        viewModel.togglePlayPause()
        awaitCondition { engine.prepares.size == 1 && gateway.startHlsRequests.size == 2 }
        assertFalse(engine.prepares.single().request.source.url.contains("late-session"))
        assertEquals(10.0, gateway.startHlsRequests.last().startSeconds ?: -1.0, 0.0)
        assertEquals(0, engine.playCalls)
        viewModel.close()
        awaitCondition { gateway.endHlsRequests.size == 2 }
    }

    @Test
    fun `seek while parked updates retained position and explicit play starts there`() = runTest {
        val gateway = hlsGateway()
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine
        )
        viewModel.load("item-1", "Adaptive")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        engine.positionMs = 10_000L

        viewModel.onBackground()
        awaitCondition { gateway.endHlsRequests.size == 1 }
        viewModel.onForeground()
        viewModel.seekTo(55_000L)
        awaitCondition { gateway.updateRequests.any { it.second.positionSeconds == 55.0 } }

        assertEquals(55_000L, viewModel.uiState.value.positionMs)
        assertTrue(engine.seekCalls.isEmpty())
        assertEquals(1, gateway.startHlsRequests.size)

        viewModel.togglePlayPause()
        awaitCondition { engine.prepares.size == 2 && gateway.startHlsRequests.size == 2 }
        assertEquals(55.0, gateway.startHlsRequests.last().startSeconds ?: -1.0, 0.0)
        assertTrue(engine.prepares.last().playWhenReady)
        assertEquals(55_000L, viewModel.uiState.value.positionMs)
        viewModel.close()
    }

    @Test
    fun `paused hls stays paused across background and explicit play resumes at position`() =
        runTest {
            val gateway = hlsGateway()
            val engine = FakePlaybackEngine()
            val viewModel = mainDispatcherRule.createPlaybackViewModel(
                context = context,
                gateway = gateway,
                engine = engine
            )
            viewModel.load("item-1", "Adaptive")
            awaitCondition { engine.prepares.size == 1 }
            engine.emit(PlaybackEngineEvent.Ready)
            viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
            engine.positionMs = 20_000L

            viewModel.togglePlayPause()
            assertFalse(viewModel.uiState.value.isPlaying)
            awaitCondition {
                gateway.updateRequests.any { it.second.positionSeconds == 30.0 }
            }
            viewModel.onBackground()
            awaitCondition { gateway.endHlsRequests.size == 1 }
            assertEquals(1, engine.releaseCount)
            viewModel.onForeground()

            assertFalse(viewModel.uiState.value.isPlaying)
            assertEquals(30_000L, viewModel.uiState.value.positionMs)
            assertEquals(1, gateway.startHlsRequests.size)
            assertEquals(0, engine.playCalls)

            viewModel.togglePlayPause()
            awaitCondition { engine.prepares.size == 2 && gateway.startHlsRequests.size == 2 }
            assertEquals(30.0, gateway.startHlsRequests.last().startSeconds ?: -1.0, 0.0)
            assertTrue(engine.prepares.last().playWhenReady)
            assertEquals(0, engine.playCalls)
            viewModel.close()
        }

    @Test
    fun `subtitle choice survives background rebuild`() = runTest {
        val gateway = hlsGateway(startedAtSeconds = 0.0)
        gateway.subtitlesHandler = {
            listOf(
                samplePlaybackSubtitleTrack(id = "en", language = "en", isDefault = true),
                samplePlaybackSubtitleTrack(id = "fr", language = "fr")
            )
        }
        gateway.subtitleVttFetchHandler = { call ->
            SubtitleVttFetchResult.Success(
                "WEBVTT\n\n00:00:00.000 --> 00:01:00.000\nTrack ${call.trackId}\n"
            )
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine
        )
        viewModel.load("item-1", "Adaptive")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState {
            it.phase == PlaybackUiPhase.Ready && it.extras.subtitleOverlayText == "Track en"
        }
        viewModel.selectSubtitle("fr")
        viewModel.uiState.awaitState {
            it.extras.selectedSubtitleId == "fr" && it.extras.subtitleOverlayText == "Track fr"
        }
        engine.positionMs = 15_000L

        viewModel.onBackground()
        awaitCondition { gateway.endHlsRequests.size == 1 }
        viewModel.onForeground()
        viewModel.togglePlayPause()
        awaitCondition { engine.prepares.size == 2 && gateway.startHlsRequests.size == 2 }
        assertEquals(15.0, gateway.startHlsRequests.last().startSeconds ?: -1.0, 0.0)

        engine.emit(PlaybackEngineEvent.Ready)
        val state = viewModel.uiState.awaitState {
            it.phase == PlaybackUiPhase.Ready &&
                it.extras.selectedSubtitleId == "fr" &&
                it.extras.subtitleOverlayText == "Track fr"
        }
        assertEquals("fr", state.extras.selectedSubtitleId)
        assertEquals(15_000L, state.positionMs)
        viewModel.close()
    }

    @Test
    fun `burn in subtitle choice survives background rebuild`() = runTest {
        val gateway = hlsGateway(startedAtSeconds = 0.0)
        gateway.subtitlesHandler = {
            listOf(
                samplePlaybackSubtitleTrack(
                    id = "pgs-1",
                    format = "hdmv_pgs_subtitle",
                    servable = false,
                    burnable = true
                )
            )
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine
        )
        viewModel.load("item-1", "Adaptive")
        awaitCondition { engine.prepares.size == 1 }
        viewModel.uiState.awaitState { it.extras.subtitles is PlaybackSubtitlesUi.Loaded }
        viewModel.selectSubtitle("pgs-1")
        engine.emit(PlaybackEngineEvent.Ready)
        awaitCondition {
            engine.prepares.size == 2 &&
                gateway.startHlsRequests.size == 2 &&
                gateway.startHlsRequests.last().subtitleTrackId == "pgs-1"
        }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState {
            it.phase == PlaybackUiPhase.Ready && !it.extras.pendingSubtitleSelection
        }
        engine.positionMs = 12_000L

        viewModel.onBackground()
        awaitCondition { gateway.endHlsRequests.size == 2 }
        viewModel.onForeground()
        viewModel.togglePlayPause()
        awaitCondition { gateway.startHlsRequests.size == 3 && engine.prepares.size == 3 }
        assertEquals("pgs-1", gateway.startHlsRequests.last().subtitleTrackId)
        assertEquals(12.0, gateway.startHlsRequests.last().startSeconds ?: -1.0, 0.0)
        viewModel.close()
    }

    @Test
    fun `repeated background stops and close after park are idempotent`() = runTest {
        val gateway = hlsGateway()
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine
        )
        viewModel.load("item-1", "Adaptive")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        engine.positionMs = 32_000L

        viewModel.onBackground()
        viewModel.onBackground()
        awaitCondition {
            gateway.updateRequests.isNotEmpty() && gateway.endHlsRequests.size == 1
        }
        assertEquals(1, engine.pauseCalls)
        assertEquals(1, engine.releaseCount)
        assertEquals(1, gateway.updateRequests.size)

        viewModel.onForeground()
        viewModel.onBackground()
        viewModel.onForeground()
        withContext(Dispatchers.Default) { delay(30L) }
        assertEquals(1, engine.releaseCount)
        assertEquals(1, gateway.endHlsRequests.size)
        assertEquals(1, gateway.updateRequests.size)

        engine.emit(PlaybackEngineEvent.Failed())
        viewModel.close()
        awaitCondition { viewModel.uiState.value.phase == PlaybackUiPhase.Idle }
        assertEquals(1, gateway.endHlsRequests.size)
        assertEquals(1, engine.releaseCount)
    }

    @Test
    fun `account switch while parked clears source and does not rebuild`() = runTest {
        val gateway = hlsGateway()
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
        engine.positionMs = 22_000L
        viewModel.onBackground()
        awaitCondition { gateway.endHlsRequests.size == 1 }

        session.sessionState.value = testSession(userId = "user-2", username = "other")
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Idle }
        viewModel.onForeground()
        viewModel.togglePlayPause()
        withContext(Dispatchers.Default) { delay(30L) }

        assertEquals(PlaybackUiPhase.Idle, viewModel.uiState.value.phase)
        assertEquals(1, gateway.startHlsRequests.size)
        assertEquals(1, gateway.endHlsRequests.size)
        assertEquals(1, engine.releaseCount)
        assertEquals(1, engine.prepares.size)
    }

    @Test
    fun `account switch during in-flight hls start skips old owner cleanup`() = runTest {
        val gateway = hlsGateway()
        val startEntered = CompletableDeferred<Unit>()
        val releaseStart = CompletableDeferred<Unit>()
        gateway.startHlsHandler = { request ->
            startEntered.complete(Unit)
            releaseStart.await()
            HlsSessionResponse(
                sessionId = "late-account-session",
                masterPlaylistUrl = "/api/v1/hls/late-account-session/master.m3u8",
                activeTiers = listOf("720p"),
                durationSeconds = 100.0,
                startSeconds = request.startSeconds ?: 0.0,
                deliveredMode = "sdr_tone_mapped"
            )
        }
        val session = FakeSessionGateway()
        gateway.hlsOwnerProvider = { session.sessionState.value?.userId }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            session = session,
            engine = engine
        )
        viewModel.load("item-1", "Adaptive")
        awaitCondition { startEntered.isCompleted }

        session.sessionState.value = testSession(userId = "user-2", username = "other")
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Idle }
        releaseStart.complete(Unit)
        awaitCondition { gateway.rejectedHlsCleanups.size == 1 }

        assertEquals("late-account-session", gateway.rejectedHlsCleanups.single().sessionId)
        assertEquals("user-1", gateway.rejectedHlsCleanups.single().owner)
        assertTrue(gateway.endHlsRequests.isEmpty())
        assertEquals(listOf("user-1"), gateway.hlsOwnerAcquisitions)
        assertTrue(engine.prepares.isEmpty())
        assertEquals(PlaybackUiPhase.Idle, viewModel.uiState.value.phase)
        viewModel.close()
    }

    @Test
    fun `configuration change does not detach hls source`() = runTest {
        val gateway = hlsGateway()
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine
        )
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        viewModel.load("item-1", "Adaptive")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        engine.positionMs = 20_000L

        controller.configurationChange()
        withContext(Dispatchers.Default) { delay(40L) }

        assertEquals(0, engine.pauseCalls)
        assertEquals(0, engine.releaseCount)
        assertTrue(gateway.endHlsRequests.isEmpty())
        assertTrue(viewModel.uiState.value.isPlaying)
        viewModel.close()
        controller.destroy()
    }

    @Test
    fun `background direct playback keeps source and explicit play resumes without rebuild`() =
        runTest {
            val gateway = FakePlaybackGateway()
            val engine = FakePlaybackEngine()
            val viewModel = mainDispatcherRule.createPlaybackViewModel(
                context = context,
                gateway = gateway,
                engine = engine
            )
            viewModel.load("item-1", "Arrival")
            awaitCondition { engine.prepares.size == 1 }
            engine.emit(PlaybackEngineEvent.Ready)
            viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
            engine.positionMs = 20_000L

            viewModel.onBackground()
            awaitCondition { gateway.updateRequests.size == 1 }
            assertEquals(0, engine.releaseCount)
            assertTrue(gateway.endHlsRequests.isEmpty())
            viewModel.onForeground()
            viewModel.togglePlayPause()

            assertEquals(1, engine.playCalls)
            assertEquals(1, engine.prepares.size)
            assertTrue(viewModel.uiState.value.isPlaying)
            assertTrue(gateway.endHlsRequests.isEmpty())
            viewModel.close()
        }

    @Test
    fun `background local playback keeps local source and resumes without network`() = runTest {
        val file = Files.createTempFile("offline-background", ".mp4").toFile()
        try {
            file.writeBytes(byteArrayOf(1, 2, 3))
            val gateway = FakePlaybackGateway()
            gateway.localCopyHandler = { itemId ->
                sampleLocalCopy(file = file, itemId = itemId)
            }
            gateway.localResumeHandler = { itemId ->
                OfflineLocalPlaybackState(itemId, 0.0, 100.0, false, 1L)
            }
            val engine = FakePlaybackEngine()
            val viewModel = mainDispatcherRule.createPlaybackViewModel(
                context = context,
                gateway = gateway,
                engine = engine
            )
            viewModel.load("item-1", "Offline")
            awaitCondition { engine.prepares.size == 1 }
            engine.emit(PlaybackEngineEvent.Ready)
            viewModel.uiState.awaitState {
                it.phase == PlaybackUiPhase.Ready && it.isLocal
            }
            engine.positionMs = 15_000L

            viewModel.onBackground()
            awaitCondition {
                gateway.saveLocalResumeRequests.any { it.positionSeconds == 15.0 }
            }
            assertEquals(0, engine.releaseCount)
            viewModel.onForeground()
            viewModel.togglePlayPause()

            assertEquals(1, engine.playCalls)
            assertEquals(1, engine.prepares.size)
            assertTrue(viewModel.uiState.value.isLocal)
            assertTrue(gateway.technicalInfoRequests.isEmpty())
            assertTrue(gateway.directRequests.isEmpty())
            viewModel.close()
        } finally {
            file.delete()
        }
    }
}
