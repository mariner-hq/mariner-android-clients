package blue.mariner.mariner.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SoloPlaybackLifecycleTest {
    @Test
    fun `direct and local sources stay engaged while hls detaches once`() {
        listOf(PlaybackSourceOwner.Direct, PlaybackSourceOwner.Local).forEach { owner ->
            val lifecycle = DefaultSoloPlaybackLifecycle()
            lifecycle.beginAttempt(playWhenReady = true)
            lifecycle.useSource(owner)
            assertNull(lifecycle.detachHls("item-1", 20_000L, 100_000L))
            assertEquals(owner, lifecycle.owner)
        }

        val lifecycle = DefaultSoloPlaybackLifecycle()
        lifecycle.beginAttempt(playWhenReady = true)
        lifecycle.useSource(PlaybackSourceOwner.SoloHls)
        lifecycle.setBackgrounded(true)
        val parked = lifecycle.detachHls("item-1", 42_000L, 100_000L)
        assertEquals(ParkedSoloPlayback("item-1", 42_000L, 100_000L), parked)
        assertNull(lifecycle.detachHls("item-1", 42_000L, 100_000L))
        assertNull(lifecycle.owner)
        assertTrue(lifecycle.backgrounded)
        assertFalse(lifecycle.playIntent)
    }

    @Test
    fun `parked position drives state and clamps seeks until rebuild or reset`() {
        val lifecycle = DefaultSoloPlaybackLifecycle()
        lifecycle.beginAttempt(playWhenReady = true)
        lifecycle.useSource(PlaybackSourceOwner.SoloHls)
        lifecycle.setBackgrounded(true)
        lifecycle.detachHls("item-1", 42_000L, 100_000L)
        lifecycle.setBackgrounded(false)

        assertEquals(42_000L, lifecycle.positionMs(10_000L, 0L))
        assertEquals(100_000L, lifecycle.durationMs(10_000L))
        assertEquals(
            ParkedSoloPlayback("item-1", 100_000L, 100_000L),
            lifecycle.seekParked(120_000L, 100_000L)
        )
        assertEquals(100_000L, lifecycle.positionMs(null, 0L))

        lifecycle.beginAttempt(playWhenReady = true)
        assertNull(lifecycle.parked)
        lifecycle.setBackgrounded(true)
        assertFalse(lifecycle.playIntent)
        lifecycle.setPlayIntent(true)
        assertFalse(lifecycle.playIntent)
        lifecycle.reset()
        assertFalse(lifecycle.backgrounded)
        assertEquals(12_000L, lifecycle.positionMs(null, 12_000L))
    }
}
