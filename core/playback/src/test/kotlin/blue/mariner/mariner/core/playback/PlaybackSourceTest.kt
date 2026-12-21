package blue.mariner.mariner.core.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackSourceTest {
    @Test
    fun `source keeps selected mode and url`() {
        val source = PlaybackSource(
            url = "/api/v1/items/item-1/hls/master.m3u8",
            mode = PlaybackMode.Hls
        )

        assertEquals(PlaybackMode.Hls, source.mode)
        assertEquals("/api/v1/items/item-1/hls/master.m3u8", source.url)
    }
}
