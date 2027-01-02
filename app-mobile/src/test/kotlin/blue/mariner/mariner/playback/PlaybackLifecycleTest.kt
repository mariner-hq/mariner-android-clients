package blue.mariner.mariner.playback

import android.app.Activity
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.playback.PlaybackEngineEvent
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaybackLifecycleTest {
    @get:Rule
    val mainDispatcherRule = PlaybackTestRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private suspend fun stopDuringResolution(
        probeState: String,
        verify: suspend (PlaybackViewModel, FakePlaybackGateway, FakePlaybackEngine) -> Unit
    ) {
        val gateway = hlsGateway(10.0)
        val started = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        gateway.technicalInfoHandler = {
            started.complete(Unit)
            resume.await()
            sampleTechnicalInfo(probeState = probeState)
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.readerViewModel(gateway, engine)
        val activity = Robolectric.buildActivity(Activity::class.java).setup()
        try {
            viewModel.load("item-1", "Adaptive")
            awaitCondition { started.isCompleted }
            activity.pause().stop().start().resume()
            resume.complete(Unit)
            verify(viewModel, gateway, engine)
        } finally {
            viewModel.close()
            activity.pause().stop().destroy()
        }
        if (gateway.startHlsRequests.isNotEmpty()) {
            awaitCondition { gateway.endHlsRequests.size == 1 }
        }
    }

    @Test
    fun `stop and return during resolution parks hls until explicit play`() = runTest {
        stopDuringResolution("pending") { viewModel, gateway, engine ->
            awaitCondition {
                viewModel.uiState.value.phase == PlaybackUiPhase.Ready ||
                    gateway.startHlsRequests.isNotEmpty()
            }
            assertTrue(gateway.startHlsRequests.isEmpty())
            assertTrue(engine.prepares.isEmpty())
            assertFalse(viewModel.uiState.value.isPlaying)
            assertEquals(10_000L, viewModel.uiState.value.positionMs)
            viewModel.togglePlayPause()
            awaitCondition { engine.prepares.size == 1 }
            assertTrue(engine.prepares.single().playWhenReady)
            assertEquals(10.0, gateway.startHlsRequests.single().startSeconds ?: -1.0, 0.0)
        }
    }

    @Test
    fun `stop and return during resolution prepares direct playback paused`() = runTest {
        stopDuringResolution("ok") { viewModel, gateway, engine ->
            viewModel.readyFirstSource(engine)
            assertTrue(gateway.startHlsRequests.isEmpty())
            assertFalse(engine.prepares.single().playWhenReady)
            assertFalse(viewModel.uiState.value.isPlaying)
            viewModel.togglePlayPause()
            assertTrue(engine.playing)
        }
    }

    @Test
    fun `stopped activity ignores late play intent for retained direct source`() = runTest {
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(context, engine = engine)
        val activity = Robolectric.buildActivity(Activity::class.java).setup()
        try {
            viewModel.load("item-1", "Arrival")
            viewModel.readyFirstSource(engine)
            activity.pause().stop()
            viewModel.togglePlayPause()
            assertEquals(0, engine.playCalls)
            assertFalse(engine.playing)
            activity.start().resume()
            viewModel.togglePlayPause()
            assertEquals(1, engine.playCalls)
        } finally {
            viewModel.close()
            activity.destroy()
        }
    }

    @Test
    fun `activity stop while subtitle management is on top pauses saves and ends hls`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = { sampleTechnicalInfo(probeState = "pending") }
        gateway.subtitlesHandler = {
            listOf(samplePlaybackSubtitleTrack(id = "en", language = "en", isDefault = true))
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            session = FakeSessionGateway(),
            engine = engine
        )
        val activityController = Robolectric.buildActivity(Activity::class.java).setup()
        viewModel.load("item-1", "Adaptive")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        engine.positionMs = 42_000L

        // Navigating to SubtitleManagement leaves the retained playback ViewModel
        // active while the activity lifecycle remains the owner of backgrounding.
        activityController.pause().stop()
        awaitCondition {
            gateway.updateRequests.isNotEmpty() && gateway.endHlsRequests.size == 1
        }
        assertFalse(viewModel.uiState.value.isPlaying)
        assertEquals(42.0, gateway.updateRequests.single().second.positionSeconds, 0.0)
        assertEquals(1, engine.pauseCalls)
        assertEquals("hls-session-1", gateway.endHlsRequests.single().sessionId)

        activityController.start().resume()
        assertFalse(viewModel.uiState.value.isPlaying)
        viewModel.close()
        activityController.destroy()
    }

    @Test
    fun `minimized HLS survives rotation then parks at the same anchor on stop`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = { sampleTechnicalInfo(probeState = "pending") }
        val engine = FakePlaybackEngine()
        val player = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine
        )
        val activity = Robolectric.buildActivity(Activity::class.java).setup()
        try {
            player.load("item-1", "Arrival")
            player.readyFirstSource(engine)
            engine.positionMs = 42_000L
            player.minimize()
            activity.configurationChange()
            assertTrue(player.minimized)
            assertEquals(0, engine.pauseCalls)
            assertEquals(1, engine.prepares.size)
            activity.pause().stop()
            awaitCondition { gateway.endHlsRequests.size == 1 }
            activity.start().resume()
            player.showFullscreen("item-1", "Arrival")
            assertFalse(player.uiState.value.isPlaying)
            assertEquals(42_000L, player.uiState.value.positionMs)
            assertEquals(1, gateway.startHlsRequests.size)
        } finally {
            player.close()
            activity.destroy()
        }
    }

    @Test
    fun `pinned HLS expands without another launch and dismisses its reader once`() = runTest {
        val gateway = hlsGateway(10.0)
        val engine = FakePlaybackEngine()
        val player = mainDispatcherRule.readerViewModel(gateway, engine)
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val pip = VideoPictureInPicture(activity.get())
        pip.bind(player::close)
        try {
            player.showFullscreen("item-1", "Arrival")
            player.readyFirstSource(engine)
            engine.positionMs = 32_000L
            pip.modeChanged(true)
            player.minimize()
            activity.pause()
            assertTrue(engine.playing)
            pip.modeChanged(false)
            activity.resume()
            pip.resumed()
            player.showFullscreen("item-1", "Arrival")
            assertEquals(1, engine.prepares.size)
            assertEquals(1, gateway.startHlsRequests.size)
            assertEquals(0, engine.pauseCalls)
            assertEquals(32_000L, engine.positionMs)
            pip.modeChanged(true)
            player.minimize()
            activity.pause()
            pip.stopped()
            activity.stop()
            awaitCondition { gateway.endHlsRequests.size == 1 }
            assertFalse(engine.playing)
            assertEquals(PlaybackUiPhase.Idle, player.uiState.value.phase)
        } finally {
            player.close()
            activity.destroy()
        }
    }

    @Test
    fun `configuration change stop does not background playback`() = runTest {
        val gateway = FakePlaybackGateway()
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine
        )
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        viewModel.load("item-1", "Arrival")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        engine.positionMs = 20_000L
        controller.configurationChange()
        assertEquals(0, engine.pauseCalls)
        viewModel.close()
        controller.destroy()
    }
}
