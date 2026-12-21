package blue.mariner.mariner.core.playback

import android.net.Uri
import androidx.media3.datasource.DataSpec
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.test.core.app.ApplicationProvider
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaybackMedia3BoundaryTest {
    private val headers = mapOf(
        "Authorization" to "Bearer session-token",
        "X-Mariner-Device" to "device-token"
    )

    @Test
    fun `direct source uses progressive media source`() {
        val request = PlaybackMediaRequest(
            PlaybackSource("https://media.example.com/api/v1/items/i/stream", PlaybackMode.Direct),
            headers
        )

        val source = PlaybackMedia3Boundary.createMediaSource(request)

        assertTrue(source is ProgressiveMediaSource)
    }

    @Test
    fun `hls source uses HLS media source`() {
        val request = PlaybackMediaRequest(
            PlaybackSource(
                "https://media.example.com/api/v1/hls/session-1/master.m3u8",
                PlaybackMode.Hls
            ),
            headers
        )

        val source = PlaybackMedia3Boundary.createMediaSource(request)

        assertTrue(source is HlsMediaSource)
    }

    @Test
    fun `data source sends only caller supplied scoped headers`() {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "video/mp4")
                    .body("media-bytes")
                    .build()
            )
            server.start()
            val url = server.url("/api/v1/items/i/stream").toString()
            val request = PlaybackMediaRequest(
                PlaybackSource(url, PlaybackMode.Direct),
                headers
            )
            val dataSource = PlaybackMedia3Boundary.createDataSourceFactory(request)
                .createDataSource()

            try {
                dataSource.open(DataSpec(Uri.parse(url)))
                val buffer = ByteArray(11)
                var read = 0
                while (read < buffer.size) {
                    val next = dataSource.read(buffer, read, buffer.size - read)
                    if (next < 0) break
                    read += next
                }
                assertEquals("media-bytes", buffer.copyOf(read).decodeToString())
            } finally {
                dataSource.close()
            }

            val recorded = server.takeRequest()
            assertEquals("Bearer session-token", recorded.headers["Authorization"])
            assertEquals("device-token", recorded.headers["X-Mariner-Device"])
        }
    }

    @Test
    fun `header free request sends no credentials`() {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "video/mp4")
                    .body("ok")
                    .build()
            )
            server.start()
            val url = server.url("/api/v1/items/i/stream").toString()
            val request = PlaybackMediaRequest(PlaybackSource(url, PlaybackMode.Direct))
            val dataSource = PlaybackMedia3Boundary.createDataSourceFactory(request)
                .createDataSource()

            try {
                dataSource.open(DataSpec(Uri.parse(url)))
            } finally {
                dataSource.close()
            }

            val recorded = server.takeRequest()
            assertNull(recorded.headers["Authorization"])
            assertNull(recorded.headers["X-Mariner-Device"])
        }
    }

    @Test
    fun `creates a prepared exoplayer with the request source`() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val request = PlaybackMediaRequest(
            PlaybackSource("https://media.example.com/api/v1/items/i/stream", PlaybackMode.Direct),
            headers
        )
        val player = PlaybackMedia3Boundary.createPlayer(
            context = context,
            request = request,
            startPositionMs = 1_500L,
            playWhenReady = false
        )

        try {
            assertEquals(1_500L, player.currentPosition)
            assertEquals(false, player.playWhenReady)
        } finally {
            player.release()
        }
    }
}
