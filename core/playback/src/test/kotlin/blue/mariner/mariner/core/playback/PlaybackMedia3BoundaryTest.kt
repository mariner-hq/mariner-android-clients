package blue.mariner.mariner.core.playback

import android.content.Context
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
    fun `scoped OkHttp client path scopes credentials per URL and ignores static headers`() {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "video/mp4")
                    .body("media-bytes")
                    .build()
            )
            server.start()
            val base = server.url("/api/")
            val url = server.url("/api/v1/items/i/stream").toString()
            val request = PlaybackMediaRequest(
                source = PlaybackSource(url, PlaybackMode.Direct),
                headers = mapOf(
                    "Authorization" to "Bearer static-token",
                    "X-Leak" to "should-not-send"
                ),
                httpClient = ScopedTestHttpClient.create(base)
            )
            val dataSource = PlaybackMedia3Boundary.createDataSourceFactory(request)
                .createDataSource()

            try {
                dataSource.open(DataSpec(Uri.parse(url)))
            } finally {
                dataSource.close()
            }

            val recorded = server.takeRequest()
            assertEquals("Bearer session-token", recorded.headers["Authorization"])
            assertEquals("device-token", recorded.headers["X-Mariner-Device"])
            assertEquals("en-US", recorded.headers["Accept-Language"])
            assertNull(recorded.headers["X-Leak"])
        }
    }

    @Test
    fun `same protocol cross origin redirect drops scoped credentials`() {
        MockWebServer().use { allowed ->
            MockWebServer().use { other ->
                allowed.start()
                other.start()
                allowed.enqueue(
                    MockResponse.Builder()
                        .code(302)
                        .addHeader("Location", other.url("/redirected.mp4").toString())
                        .build()
                )
                other.enqueue(
                    MockResponse.Builder()
                        .code(200)
                        .addHeader("Content-Type", "video/mp4")
                        .body("redirected")
                        .build()
                )
                val base = allowed.url("/")
                val sourceUrl = allowed.url("/api/v1/items/i/stream").toString()
                val request = PlaybackMediaRequest(
                    source = PlaybackSource(sourceUrl, PlaybackMode.Direct),
                    httpClient = ScopedTestHttpClient.create(base)
                )
                val dataSource = PlaybackMedia3Boundary.createDataSourceFactory(request)
                    .createDataSource()

                try {
                    dataSource.open(DataSpec(Uri.parse(sourceUrl)))
                    val buffer = ByteArray(10)
                    var read = 0
                    while (read < buffer.size) {
                        val next = dataSource.read(buffer, read, buffer.size - read)
                        if (next < 0) break
                        read += next
                    }
                    assertEquals("redirected", buffer.copyOf(read).decodeToString())
                } finally {
                    dataSource.close()
                }

                val first = allowed.takeRequest()
                assertEquals("Bearer session-token", first.headers["Authorization"])
                assertEquals("device-token", first.headers["X-Mariner-Device"])
                assertEquals("en-US", first.headers["Accept-Language"])

                val redirected = other.takeRequest()
                assertNull(redirected.headers["Authorization"])
                assertNull(redirected.headers["X-Mariner-Device"])
                assertNull(redirected.headers["Accept-Language"])
            }
        }
    }

    @Test
    fun `out of scope absolute HLS segment URL gets no credentials`() {
        MockWebServer().use { allowed ->
            MockWebServer().use { other ->
                allowed.start()
                other.start()
                allowed.enqueue(
                    MockResponse.Builder()
                        .code(200)
                        .addHeader("Content-Type", "application/vnd.apple.mpegurl")
                        .body("#EXTM3U\n")
                        .build()
                )
                other.enqueue(
                    MockResponse.Builder()
                        .code(200)
                        .addHeader("Content-Type", "video/mp2t")
                        .body("segment-bytes")
                        .build()
                )
                val base = allowed.url("/")
                val playlistUrl = allowed.url("/api/v1/hls/session-1/master.m3u8").toString()
                val segmentUrl = other.url("/api/v1/hls/session-1/1080p/segment_000.ts").toString()
                val request = PlaybackMediaRequest(
                    source = PlaybackSource(playlistUrl, PlaybackMode.Hls),
                    httpClient = ScopedTestHttpClient.create(base)
                )
                val factory = PlaybackMedia3Boundary.createDataSourceFactory(request)

                val playlistSource = factory.createDataSource()
                try {
                    playlistSource.open(DataSpec(Uri.parse(playlistUrl)))
                } finally {
                    playlistSource.close()
                }
                val segmentSource = factory.createDataSource()
                try {
                    segmentSource.open(DataSpec(Uri.parse(segmentUrl)))
                } finally {
                    segmentSource.close()
                }

                val playlistRequest = allowed.takeRequest()
                assertEquals("Bearer session-token", playlistRequest.headers["Authorization"])
                assertEquals("device-token", playlistRequest.headers["X-Mariner-Device"])
                assertEquals("en-US", playlistRequest.headers["Accept-Language"])

                val segmentRequest = other.takeRequest()
                assertNull(segmentRequest.headers["Authorization"])
                assertNull(segmentRequest.headers["X-Mariner-Device"])
                assertNull(segmentRequest.headers["Accept-Language"])
            }
        }
    }

    @Test
    fun `same origin out of mount HLS segment URL gets no credentials`() {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "application/vnd.apple.mpegurl")
                    .body("#EXTM3U\n")
                    .build()
            )
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "video/mp2t")
                    .body("segment-bytes")
                    .build()
            )
            server.start()
            val base = server.url("/api/")
            val playlistUrl = server.url("/api/v1/hls/session-1/master.m3u8").toString()
            val segmentUrl = server.url("/other/segment_000.ts").toString()
            val request = PlaybackMediaRequest(
                source = PlaybackSource(playlistUrl, PlaybackMode.Hls),
                httpClient = ScopedTestHttpClient.create(base)
            )
            val factory = PlaybackMedia3Boundary.createDataSourceFactory(request)

            val playlistSource = factory.createDataSource()
            try {
                playlistSource.open(DataSpec(Uri.parse(playlistUrl)))
            } finally {
                playlistSource.close()
            }
            val segmentSource = factory.createDataSource()
            try {
                segmentSource.open(DataSpec(Uri.parse(segmentUrl)))
            } finally {
                segmentSource.close()
            }

            val playlistRequest = server.takeRequest()
            assertEquals("Bearer session-token", playlistRequest.headers["Authorization"])
            val segmentRequest = server.takeRequest()
            assertNull(segmentRequest.headers["Authorization"])
            assertNull(segmentRequest.headers["X-Mariner-Device"])
            assertNull(segmentRequest.headers["Accept-Language"])
        }
    }

    @Test
    fun `creates a prepared exoplayer with the request source`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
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

    @Test
    fun `hls player seeks to explicit session anchor including zero before prepare`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        for (startPositionMs in listOf(0L, 2_500L)) {
            val request = PlaybackMediaRequest(
                PlaybackSource(
                    "https://media.example.com/api/v1/hls/session-1/master.m3u8",
                    PlaybackMode.Hls
                )
            )
            val player = PlaybackMedia3Boundary.createPlayer(
                context = context,
                request = request,
                startPositionMs = startPositionMs,
                playWhenReady = false
            )
            try {
                assertEquals(startPositionMs, player.currentPosition)
                assertEquals(false, player.playWhenReady)
            } finally {
                player.release()
            }
        }
    }
}
