package blue.mariner.mariner.playback

import blue.mariner.mariner.core.playback.PlaybackEngineEvent
import blue.mariner.mariner.discovery.awaitState
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class MusicPlaybackTest : PlaybackViewModelFixture() {
    @Test
    fun `music starts from zero and a natural end advances once until replay`() = runTest {
        gateway.technicalInfoHandler = { sampleTechnicalInfo(videoCodec = null) }
        val player = createPlayer()
        player.loadMusic("item-1", "Song", true)
        awaitCondition { engine.prepares.size == 1 }
        assertEquals(0L, engine.prepares.single().startPositionMs)
        engine.emit(PlaybackEngineEvent.Ready)
        engine.emit(PlaybackEngineEvent.Ended)
        engine.emit(PlaybackEngineEvent.Ended)
        assertTrue(player.uiState.awaitState { it.phase == PlaybackUiPhase.Ended }.advanceMusic)
        player.replay()
        awaitCondition { engine.prepares.size == 2 }
        assertFalse(player.uiState.value.advanceMusic)
        engine.emit(PlaybackEngineEvent.Ready)
        player.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        player.onBackground()
        engine.emit(PlaybackEngineEvent.Ended)
        assertFalse(player.uiState.awaitState { it.phase == PlaybackUiPhase.Ended }.advanceMusic)
    }

    @Test
    fun `paused selection stays paused and a seek to end does not autoplay`() = runTest {
        val player = createPlayer()
        player.loadMusic("item-1", "Song", false)
        awaitCondition { engine.prepares.size == 1 }
        assertFalse(engine.prepares.single().playWhenReady)
        engine.emit(PlaybackEngineEvent.Ready)
        player.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        player.seekTo(100_000)
        engine.emit(PlaybackEngineEvent.Ended)
        assertFalse(player.uiState.awaitState { it.phase == PlaybackUiPhase.Ended }.advanceMusic)
        session.signOut()
        val cleared = player.uiState.awaitState { it.phase == PlaybackUiPhase.Idle }
        assertEquals(PlaybackUiState(), cleared)
    }
}
