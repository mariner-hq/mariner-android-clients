package blue.mariner.mariner.core.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MusicQueueTest {
    private val track = MusicTrack("1", "First")

    @Test
    fun `snapshots duplicate occurrences and never wraps`() {
        val tracks = mutableListOf(track, track, MusicTrack("2", "Last"))
        val queue = requireNotNull(MusicQueue.start(tracks, 1))
        tracks.clear()
        assertEquals(1, queue.index)
        assertEquals(track, queue.current)
        assertEquals(0, queue.previous()?.index)
        assertNull(queue.previous()?.previous())
        assertEquals("2", queue.next()?.current?.id)
        assertNull(queue.next()?.next())
        assertNull(queue.select(1))
        assertNull(queue.select(-1))
    }

    @Test
    fun `rejects invalid starts`() {
        assertNull(MusicQueue.start(emptyList(), 0))
        assertNull(MusicQueue.start(listOf(track), 1))
        assertNull(MusicQueue.start(listOf(track.copy(id = " ")), 0))
    }
}
