package blue.mariner.mariner.core.playback

import android.content.Context
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadow.api.Shadow

private const val PLAYER_IMPL = "androidx.media3.exoplayer.ExoPlayerImpl"

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(shadows = [PlaybackPlayerConstructionTest.PlayerProbe::class])
class PlaybackPlayerConstructionTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val server = MockWebServer().apply {
        repeat(2) { enqueue(MockResponse(code = 404)) }
        start()
    }
    private val request = PlaybackMediaRequest(
        PlaybackSource(server.url("/sample.mp4").toString(), PlaybackMode.Direct)
    )
    private val engine = object : Media3PlayerEngine(context) {}
    private val players = PlayerProbe.players
    private val releases = PlayerProbe.releases

    // Intercept the synchronous boundary, keeping real Media3 state and release behavior.
    @Implements(className = PLAYER_IMPL, isInAndroidSdk = false)
    class PlayerProbe {
        @RealObject
        lateinit var player: ExoPlayer

        @Implementation
        fun prepare() {
            players += player
            if (players.size == 1) onFirstPrepare()
            Shadow.directlyOn<Void>(player, PLAYER_IMPL, "prepare")
        }

        @Implementation
        fun release() {
            releases += player
            Shadow.directlyOn<Void>(player, PLAYER_IMPL, "release")
            releaseFailure?.let { throw it }
        }

        companion object {
            val players = mutableListOf<ExoPlayer>()
            val releases = mutableListOf<ExoPlayer>()
            var onFirstPrepare: () -> Unit = {}
            var releaseFailure: RuntimeException? = null
        }
    }

    @After
    fun cleanup() {
        PlayerProbe.onFirstPrepare = {}
        PlayerProbe.releaseFailure = null
        engine.release()
        players.filterNot { it.isReleased }.forEach { it.release() }
        players.clear()
        releases.clear()
        server.close()
    }

    @Test
    fun `preparation failure releases the player before propagating the original exception`() {
        val failure = IllegalStateException("Preparation failed")
        PlayerProbe.onFirstPrepare = { throw failure }
        val error = assertThrows(IllegalStateException::class.java) {
            PlaybackMedia3Boundary.createPlayer(context, request)
        }
        assertSame(failure, error)
        assertTrue(players.single().isReleased)
        assertEquals(players, releases)
    }

    @Test
    fun `cleanup failure does not mask preparation cancellation`() {
        val cancellation = CancellationException("Superseded")
        val cleanup = IllegalStateException("Release failed")
        PlayerProbe.onFirstPrepare = { throw cancellation }
        PlayerProbe.releaseFailure = cleanup
        val error = assertThrows(CancellationException::class.java) {
            PlaybackMedia3Boundary.createPlayer(context, request)
        }
        assertSame(cancellation, error)
        assertSame(cleanup, error.suppressed.single())
        assertTrue(players.single().isReleased)
        assertEquals(players, releases)
    }

    @Test
    fun `release during preparation discards the returning player exactly once`() {
        val surface = engine.createSurface(context) as PlayerView
        PlayerProbe.onFirstPrepare = { engine.release() }
        engine.prepare(request, 100L, false)
        assertTrue(players.single().isReleased)
        assertNull(surface.player)
        engine.release()
        assertEquals(players, releases)
    }

    @Test
    fun `replacement requested during preparation survives the older return`() =
        checkReplacement(cancelFirst = false)

    @Test
    fun `replacement requested during preparation survives the older cancellation`() =
        checkReplacement(cancelFirst = true)

    private fun checkReplacement(cancelFirst: Boolean) = runTest {
        val surface = engine.createSurface(context) as PlayerView
        val events = mutableListOf<PlaybackEngineEvent>()
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) {
            engine.events.toList(events)
        }
        val cancellation = CancellationException("Superseded")
        PlayerProbe.onFirstPrepare = {
            engine.prepare(request, 300L, false)
            if (cancelFirst) throw cancellation
        }
        if (cancelFirst) {
            val error = assertThrows(CancellationException::class.java) {
                engine.prepare(request, 100L, false)
            }
            assertSame(cancellation, error)
        } else {
            engine.prepare(request, 100L, false)
        }
        runCurrent()
        assertEquals(2, players.size)
        assertTrue(players.first().isReleased)
        assertFalse(players.last().isReleased)
        assertSame(players.last(), surface.player)
        assertEquals(300L, engine.currentPositionMs())
        assertEquals(listOf(PlaybackEngineEvent.Buffering), events)
        engine.release()
        assertEquals(players, releases)
        assertNull(surface.player)
    }
}
