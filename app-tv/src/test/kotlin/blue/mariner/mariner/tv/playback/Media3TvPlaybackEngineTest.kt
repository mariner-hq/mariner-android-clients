package blue.mariner.mariner.tv.playback

import android.content.Context
import android.os.Looper
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.playback.PlaybackEngineEvent as TvPlaybackEngineEvent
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
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class Media3TvPlaybackEngineTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val engine = Media3TvPlaybackEngine(context)
    private val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = MockResponse.Builder()
                .code(401)
                .body("""{"code":"unauthorized","message":"expired"}""")
                .build()
        }
        start()
    }
    private val request = PlaybackMediaRequest(
        PlaybackSource(server.url("/sample.mp4").toString(), PlaybackMode.Direct)
    )

    @After
    fun release() {
        engine.release()
        server.close()
    }

    private fun TestScope.record(): List<TvPlaybackEngineEvent> {
        val events = mutableListOf<TvPlaybackEngineEvent>()
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) {
            engine.events.toList(events)
        }
        return events
    }

    @Test
    fun `replacement and release invalidate queued callbacks`() = runTest {
        val events = record()
        engine.prepare(request, 0L, false)
        engine.prepare(request, 100L, false)
        runCurrent()
        assertEquals(listOf(TvPlaybackEngineEvent.Buffering), events)
        engine.prepare(request, 200L, false)
        engine.release()
        runCurrent()
        assertEquals(listOf(TvPlaybackEngineEvent.Buffering), events)
    }

    @Test
    fun `queued unauthorized failure cannot expire the replacement`() = runTest {
        val events = record()
        val surface = engine.createSurface(context) as PlayerView
        engine.prepare(request, 0L, false)
        awaitPlayerError(requireNotNull(surface.player))
        engine.prepare(request, 100L, false)
        runCurrent()
        assertEquals(listOf(TvPlaybackEngineEvent.Buffering), events)
    }

    @Test
    fun `stalled collector receives unauthorized failure after buffering burst`() = runTest {
        val events = record()
        val surface = engine.createSurface(context) as PlayerView
        engine.prepare(request, 0L, false)
        val player = requireNotNull(surface.player)
        repeat(127) {
            player.stop()
            player.prepare()
        }
        awaitPlayerError(player)
        runCurrent()
        val expected = TvPlaybackEngineEvent.Failed(unauthorized = true, statusCode = 401)
        assertEquals(expected, events.last())
        assertEquals(List(63) { TvPlaybackEngineEvent.Buffering }, events.dropLast(1))
    }

    private fun awaitPlayerError(player: Player) {
        // Drain Media3's main looper while the event collector remains suspended.
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        val main = shadowOf(Looper.getMainLooper())
        while (player.playerError == null && System.nanoTime() < deadline) {
            main.idleFor(10, TimeUnit.MILLISECONDS)
            Thread.yield()
        }
        assertNotNull(player.playerError)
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
