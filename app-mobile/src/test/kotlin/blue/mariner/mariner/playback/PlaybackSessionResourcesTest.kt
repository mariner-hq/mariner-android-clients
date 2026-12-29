package blue.mariner.mariner.playback

import blue.mariner.mariner.core.playback.PlaybackMediaRequest
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackSource
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackSessionResourcesTest {
    private val request = PlaybackMediaRequest(
        PlaybackSource("file:///sample.mp4", PlaybackMode.Direct)
    )
    private val player = FakePlaybackEngine()

    private fun TestScope.resources(engine: PlaybackEngine) = PlaybackSessionResources(
        engine,
        sequentialClientSessionIds(),
        backgroundScope,
        testPlaybackTiming
    )

    @Test
    fun `failure after engine starts releases the player exactly once`() = runTest {
        val resources = resources(object : PlaybackEngine by player {
            override fun setVolume(volume: Float) = error("Volume failed")
        })
        assertThrows(IllegalStateException::class.java) {
            resources.prepareEngine(request, 0L, true)
        }
        resources.releaseAttempt()
        assertFalse(player.playing)
        assertEquals(1, player.releaseCount)
    }

    @Test
    fun `inline replacement keeps its volume when superseded prepare returns`() = runTest {
        val resources = replacingResources(failAfterReplacement = false)
        resources.prepareEngine(request, 0L, true)
        assertEquals(listOf(0.5f), player.volumes)
        resources.releaseAttempt()
        assertEquals(2, player.releaseCount)
    }

    @Test
    fun `superseded prepare failure cannot orphan its replacement`() = runTest {
        val resources = replacingResources(failAfterReplacement = true)
        assertThrows(IllegalStateException::class.java) {
            resources.prepareEngine(request, 0L, true)
        }
        assertTrue(resources.isPlayerActive())
        assertTrue(player.playing)
        resources.releaseAttempt()
        assertEquals(2, player.releaseCount)
    }

    private fun TestScope.replacingResources(
        failAfterReplacement: Boolean
    ): PlaybackSessionResources {
        val engine = object : PlaybackEngine by player {
            var replace: () -> Unit = {}

            override fun prepare(
                request: PlaybackMediaRequest,
                startPositionMs: Long,
                playWhenReady: Boolean
            ) {
                player.prepare(request, startPositionMs, playWhenReady)
                if (startPositionMs == 0L) replace()
            }
        }
        val owner = resources(engine)
        engine.replace = {
            owner.releaseAttempt()
            owner.prepareEngine(request, 100L, true, volume = 0.5f)
            if (failAfterReplacement) error("Old prepare failed")
        }
        return owner
    }
}
