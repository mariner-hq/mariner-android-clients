package blue.mariner.mariner.playback

import android.app.Activity
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
