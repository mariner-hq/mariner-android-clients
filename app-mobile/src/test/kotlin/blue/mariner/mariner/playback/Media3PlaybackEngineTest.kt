package blue.mariner.mariner.playback

import android.content.Context
import android.os.Looper
import androidx.media3.ui.PlayerView
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.playback.PlaybackEngineEvent
import blue.mariner.mariner.core.playback.PlaybackMediaRequest
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackSource
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
@OptIn(ExperimentalCoroutinesApi::class)
class Media3PlaybackEngineTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val engine = Media3PlaybackEngine(context)
    private val request = PlaybackMediaRequest(
        PlaybackSource("file:///sample.mp4", PlaybackMode.Direct)
    )

    @After
    fun release() = engine.release()

    @Test
    fun `mobile volume clamps and survives local player replacement`() {
        val surface = engine.createSurface(context) as PlayerView
        engine.prepare(request, 0L, false)
        val first = requireNotNull(surface.player)
        assertEquals(1f, first.volume, 0f)
        engine.setVolume(-1f)
        assertEquals(0f, first.volume, 0f)
        engine.setVolume(0.25f)
        engine.prepare(request, 0L, false)
        val replacement = requireNotNull(surface.player)
        assertEquals(0.25f, replacement.volume, 0f)
        engine.setVolume(Float.NaN)
        assertEquals(1f, replacement.volume, 0f)
    }

    @Test
    fun `collector spanning replacement receives only current player events`() = runTest {
        val events = mutableListOf<PlaybackEngineEvent>()
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) {
            engine.events.toList(events)
        }
        engine.prepare(request, 0L, false)
        engine.prepare(request, 100L, false)
        runCurrent()
        assertEquals(listOf(PlaybackEngineEvent.Buffering), events)

        engine.prepare(request, 200L, false)
        engine.release()
        runCurrent()
        assertEquals(listOf(PlaybackEngineEvent.Buffering), events)
    }

    @Test
    fun `slow collector receives terminal file error after buffering burst`() = runTest {
        assertBurst(bufferingCount = 41, retained = 41)
    }

    @Test
    fun `overflow retains the real file error behind the newest state changes`() = runTest {
        assertBurst(bufferingCount = 128, retained = 63)
    }

    private fun TestScope.assertBurst(bufferingCount: Int, retained: Int) {
        val events = mutableListOf<PlaybackEngineEvent>()
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) {
            engine.events.toList(events)
        }
        val surface = engine.createSurface(context) as PlayerView
        engine.prepare(request, 0L, false)
        val player = requireNotNull(surface.player)
        repeat(bufferingCount - 1) {
            player.stop()
            player.prepare()
        }
        // Drain real ExoPlayer callbacks while keeping the collector dispatcher paused.
        val deadline = System.nanoTime() + 5_000_000_000L
        val main = shadowOf(Looper.getMainLooper())
        while (player.playerError == null && System.nanoTime() < deadline) {
            main.idleFor(10, TimeUnit.MILLISECONDS)
            Thread.yield()
        }
        assertNotNull(player.playerError)
        runCurrent()
        assertEquals(retained, events.count { it == PlaybackEngineEvent.Buffering })
        assertTrue(events.last() is PlaybackEngineEvent.Failed)
        assertEquals(
            "ERROR_CODE_IO_FILE_NOT_FOUND",
            (events.last() as PlaybackEngineEvent.Failed).code
        )
    }

    @Test
    fun `new surface takes ownership before old surface disposal`() {
        val old = engine.createSurface(context) as PlayerView
        engine.prepare(request, 0L, false)
        val player = old.player
        assertNotNull(player)
        val current = engine.createSurface(context) as PlayerView
        assertNull(old.player)
        engine.detachSurface(old)
        assertSame(player, current.player)
        engine.release()
        assertNull(current.player)
    }

    @Test
    fun `failed replacement leaves no released player bound to the surface`() {
        val surface = engine.createSurface(context) as PlayerView
        engine.prepare(request, 100L, false)
        assertThrows(IllegalArgumentException::class.java) {
            engine.prepare(request, -1L, false)
        }
        assertNull(surface.player)
        assertEquals(0L, engine.currentPositionMs())
        engine.prepare(request, 200L, false)
        assertNotNull(surface.player)
    }
}
