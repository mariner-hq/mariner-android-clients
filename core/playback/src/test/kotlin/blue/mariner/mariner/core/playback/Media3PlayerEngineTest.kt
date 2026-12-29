package blue.mariner.mariner.core.playback

import android.content.Context
import androidx.media3.ui.PlayerView
import androidx.test.core.app.ApplicationProvider
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class Media3PlayerEngineTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val engine = object : Media3PlayerEngine(context) {
        fun windowEnd() = seekableWindowEndMs()
    }

    @Test
    fun `transport targets the attached player and release resets timeline reads`() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse(code = 404))
            server.start()
            val request = PlaybackMediaRequest(
                PlaybackSource(server.url("/sample.mp4").toString(), PlaybackMode.Direct)
            )
            val surface = engine.createSurface(context) as PlayerView
            try {
                engine.prepare(request, 300L, false)
                val player = requireNotNull(surface.player)
                assertFalse(surface.useController)
                assertEquals(300L, engine.currentPositionMs())
                assertEquals(0L, engine.durationMs())
                assertNull(engine.windowEnd())
                engine.play()
                assertTrue(player.playWhenReady)
                engine.pause()
                assertFalse(player.playWhenReady)
                engine.seekTo(-50L)
                assertEquals(0L, player.currentPosition)
                engine.seekTo(500L)
                assertEquals(500L, engine.currentPositionMs())
            } finally {
                engine.release()
            }
            assertNull(surface.player)
            assertFalse(engine.isPlaying())
            assertEquals(0L, engine.currentPositionMs())
            assertEquals(0L, engine.durationMs())
            assertNull(engine.windowEnd())
        }
    }
}
