package blue.mariner.mariner.tv

import android.content.Context
import android.media.AudioManager
import android.media.session.PlaybackState
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.playback.PlaybackEngineEvent
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.tv.playback.TvMediaSession
import blue.mariner.mariner.tv.playback.TvPlaybackUiPhase
import blue.mariner.mariner.tv.playback.TvPlaybackUiState
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class TvPlaybackTransportTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val audio = shadowOf(requireNotNull(context.getSystemService(AudioManager::class.java)))
    private val engine = FakeTvPlaybackEngine()

    @Test
    @Config(sdk = [24])
    fun `legacy transient loss followed by Home abandons listener and ignores late gain`() =
        runTest {
            val player = createTvPlaybackViewModel(context, engine = engine)
            player.loadAndAwaitPrepare(engine, "Arrival")
            player.emitReadyAndAwaitState(engine)
            val listener = audio.lastAudioFocusRequest.listener
            listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
            assertFalse(engine.playing)
            player.onBackground()
            assertSame(listener, audio.lastAbandonedAudioFocusListener)
            listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
            assertTrue(engine.playCalls.isEmpty())
            player.onForeground()
            awaitTvCondition { engine.prepares.size == 2 }
            assertFalse(engine.prepares.last().playWhenReady)
            player.close()
        }

    @Test
    fun `focus denial gates autoplay and explicit play until a grant`() = runTest {
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        val player = createTvPlaybackViewModel(context, engine = engine)
        player.loadAndAwaitPrepare(engine, "Arrival")
        assertFalse(engine.prepares.single().playWhenReady)
        assertFalse(player.emitReadyAndAwaitState(engine).isPlaying)
        player.togglePlayPause()
        assertTrue(engine.playCalls.isEmpty())
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        player.togglePlayPause()
        assertTrue(engine.playing)
        val grant = audio.lastAudioFocusRequest
        player.onBackground()
        assertSame(grant.audioFocusRequest, audio.lastAbandonedAudioFocusRequest)
        assertFalse(engine.playing)
        player.close()
    }

    @Test
    fun `duck pauses video and stale grants cannot interrupt another attempt`() = runTest {
        val player = createTvPlaybackViewModel(context, engine = engine)
        player.loadAndAwaitPrepare(engine, "Arrival")
        val grant = audio.lastAudioFocusRequest
        assertTrue(grant.audioFocusRequest.willPauseWhenDucked())
        grant.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)
        assertFalse(player.emitReadyAndAwaitState(engine).isPlaying)
        player.togglePlayPause()
        assertFalse(engine.playing)
        grant.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        assertFalse(engine.playing)
        player.togglePlayPause()
        grant.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS)
        assertTrue(engine.playing)
        val latest = audio.lastAudioFocusRequest
        engine.emit(PlaybackEngineEvent.Ended)
        player.uiState.awaitTvState { it.phase == TvPlaybackUiPhase.Ended }
        assertSame(latest.audioFocusRequest, audio.lastAbandonedAudioFocusRequest)
        assertEquals(1, engine.releaseCount)
        player.close()
    }

    @Test
    fun `permanent loss closes HLS and waits for explicit resume at content time`() = runTest {
        val gateway = pendingHlsGateway()
        val player = createTvPlaybackViewModel(context, gateway, engine = engine)
        player.loadAndAwaitPrepare(engine, "Arrival")
        player.emitReadyAndAwaitState(engine)
        engine.positionMs = 5_000
        val grant = audio.lastAudioFocusRequest
        grant.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS)
        assertSame(grant.audioFocusRequest, audio.lastAbandonedAudioFocusRequest)
        awaitTvCondition { gateway.endHlsRequests.size == 1 }
        assertEquals(35_000L, player.uiState.value.positionMs)
        assertFalse(player.uiState.value.isPlaying)
        assertEquals(1, engine.releaseCount)
        player.onBackground()
        player.onForeground()
        assertEquals(1, engine.prepares.size)
        player.togglePlayPause()
        awaitTvCondition { engine.prepares.size == 2 }
        assertEquals(35.0, gateway.startHlsRequests.last().startSeconds ?: -1.0, 0.0)
        player.close()
    }

    @Test
    fun `session reports absolute playback and rejects interrupted and released commands`() {
        val commands = mutableListOf<Boolean>()
        val seeks = mutableListOf<Long>()
        var stops = 0
        val session = TvMediaSession(context, commands::add, seeks::add, { 35_000 }) { stops++ }
        val ready = TvPlaybackUiState(phase = TvPlaybackUiPhase.Ready, positionMs = 35_000)
        val playing = session.playbackState(ready, true, 1.5f, false)
        assertEquals(35_000L, playing.position)
        assertEquals(1.5f, playing.playbackSpeed)
        assertEquals(PlaybackState.STATE_PLAYING, playing.state)
        assertEquals(0L, playing.actions and PlaybackState.ACTION_PLAY)
        assertTrue(playing.actions and PlaybackState.ACTION_PAUSE != 0L)
        val initial = TvPlaybackUiState(phase = TvPlaybackUiPhase.Loading)
        val loading = session.playbackState(initial, true, 1f, false)
        assertEquals(PlaybackState.STATE_BUFFERING, loading.state)
        assertEquals(0L, loading.actions and PlaybackState.ACTION_SEEK_TO)
        session.publish(ready, true, 1.5f, false)
        val callback = session.callback
        callback.onPause()
        callback.onPlay()
        callback.onSeekTo(1234)
        callback.onRewind()
        callback.onFastForward()
        callback.onStop()
        session.publish(ready, false, 1f, true)
        callback.onPlay()
        session.release()
        callback.onStop()
        assertEquals(listOf(false, true), commands)
        assertEquals(listOf(1234L, 25_000L, 45_000L), seeks)
        assertEquals(1, stops)
    }
}
