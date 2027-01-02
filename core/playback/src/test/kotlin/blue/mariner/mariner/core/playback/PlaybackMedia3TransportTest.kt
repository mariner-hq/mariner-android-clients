package blue.mariner.mariner.core.playback

import android.net.Uri
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.test.core.app.ApplicationProvider
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaybackMedia3TransportTest {
    @Test
    fun `paused HLS starts at the session origin after the growing playlist loads`() {
        assertFirstSegment(0L, "/0.ts")
    }

    @Test
    fun `explicit HLS positions within a shared session still select the requested segment`() {
        assertFirstSegment(13_000L, "/2.ts")
    }

    private fun assertFirstSegment(startPositionMs: Long, expected: String) {
        MockWebServer().use { server ->
            val playlist = buildString {
                appendLine("#EXTM3U")
                appendLine("#EXT-X-TARGETDURATION:6")
                repeat(4) {
                    appendLine("#EXTINF:6,")
                    appendLine("$it.ts")
                }
            }
            val firstSegment = CompletableFuture<String>()
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    if (request.target == "/index.m3u8") {
                        return MockResponse.Builder().body(playlist).build()
                    }
                    firstSegment.complete(request.target)
                    return MockResponse.Builder().code(404).build()
                }
            }
            server.start()
            val source = PlaybackSource(server.url("/index.m3u8").toString(), PlaybackMode.Hls)
            val player = PlaybackMedia3Boundary.createPlayer(
                ApplicationProvider.getApplicationContext(),
                PlaybackMediaRequest(
                    source,
                    httpClient = ScopedTestHttpClient.create(server.url("/"))
                ),
                startPositionMs
            )
            try {
                assertEquals(expected, firstSegment.get(5, TimeUnit.SECONDS))
            } finally {
                player.release()
            }
        }
    }

    private fun MockWebServer.enqueueMedia(type: String, body: String) {
        enqueue(MockResponse.Builder().code(200).addHeader("Content-Type", type).body(body).build())
    }

    private fun RecordedRequest.assertCredentials() {
        assertEquals("Bearer session-token", headers["Authorization"])
        assertEquals("device-token", headers["X-Mariner-Device"])
    }

    private fun RecordedRequest.assertScopedHeaders() {
        assertCredentials()
        assertEquals("en-US", headers["Accept-Language"])
    }

    private fun RecordedRequest.assertNoScopedHeaders() {
        assertNull(headers["Authorization"])
        assertNull(headers["X-Mariner-Device"])
        assertNull(headers["Accept-Language"])
    }

    private fun DataSource.Factory.openSource(url: String, check: (DataSource) -> Unit = {}) {
        val source = createDataSource()
        try {
            source.open(DataSpec(Uri.parse(url)))
            check(source)
        } finally {
            source.close()
        }
    }

    @Test
    fun `data source sends only caller supplied scoped headers`() {
        MockWebServer().use { server ->
            server.enqueueMedia("video/mp4", "media-bytes")
            server.start()
            val url = server.url("/api/v1/items/i/stream").toString()
            val request = PlaybackMediaRequest(
                PlaybackSource(url, PlaybackMode.Direct),
                mediaHeaders
            )
            val factory = PlaybackMedia3Boundary.createDataSourceFactory(request)

            factory.openSource(url) { dataSource ->
                val buffer = ByteArray(11)
                val read = readFully(dataSource, buffer)
                assertEquals("media-bytes", buffer.copyOf(read).decodeToString())
            }

            server.takeRequest().assertCredentials()
        }
    }

    @Test
    fun `header free request sends no credentials`() {
        MockWebServer().use { server ->
            server.enqueueMedia("video/mp4", "ok")
            server.start()
            val url = server.url("/api/v1/items/i/stream").toString()
            val request = PlaybackMediaRequest(PlaybackSource(url, PlaybackMode.Direct))
            val factory = PlaybackMedia3Boundary.createDataSourceFactory(request)

            factory.openSource(url)

            val recorded = server.takeRequest()
            assertNull(recorded.headers["Authorization"])
            assertNull(recorded.headers["X-Mariner-Device"])
        }
    }

    @Test
    fun `scoped OkHttp client path scopes credentials per URL and ignores static headers`() {
        MockWebServer().use { server ->
            server.enqueueMedia("video/mp4", "media-bytes")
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
            val factory = PlaybackMedia3Boundary.createDataSourceFactory(request)

            factory.openSource(url)

            val recorded = server.takeRequest()
            recorded.assertScopedHeaders()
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
                other.enqueueMedia("video/mp4", "redirected")
                val base = allowed.url("/")
                val sourceUrl = allowed.url("/api/v1/items/i/stream").toString()
                val request = PlaybackMediaRequest(
                    source = PlaybackSource(sourceUrl, PlaybackMode.Direct),
                    httpClient = ScopedTestHttpClient.create(base)
                )
                val factory = PlaybackMedia3Boundary.createDataSourceFactory(request)

                factory.openSource(sourceUrl) { dataSource ->
                    val buffer = ByteArray(10)
                    val read = readFully(dataSource, buffer)
                    assertEquals("redirected", buffer.copyOf(read).decodeToString())
                }

                allowed.takeRequest().assertScopedHeaders()
                other.takeRequest().assertNoScopedHeaders()
            }
        }
    }

    @Test
    fun `out of scope absolute HLS segment URL gets no credentials`() {
        MockWebServer().use { allowed ->
            MockWebServer().use { other ->
                allowed.start()
                other.start()
                allowed.enqueueMedia("application/vnd.apple.mpegurl", "#EXTM3U\n")
                other.enqueueMedia("video/mp2t", "segment-bytes")
                val base = allowed.url("/")
                val playlistUrl = allowed.url("/api/v1/hls/session-1/master.m3u8").toString()
                val segmentUrl = other.url("/api/v1/hls/session-1/1080p/segment_000.ts").toString()
                val request = PlaybackMediaRequest(
                    source = PlaybackSource(playlistUrl, PlaybackMode.Hls),
                    httpClient = ScopedTestHttpClient.create(base)
                )
                val factory = PlaybackMedia3Boundary.createDataSourceFactory(request)

                factory.openSource(playlistUrl)
                factory.openSource(segmentUrl)

                allowed.takeRequest().assertScopedHeaders()
                other.takeRequest().assertNoScopedHeaders()
            }
        }
    }

    @Test
    fun `same origin out of mount HLS segment URL gets no credentials`() {
        MockWebServer().use { server ->
            server.enqueueMedia("application/vnd.apple.mpegurl", "#EXTM3U\n")
            server.enqueueMedia("video/mp2t", "segment-bytes")
            server.start()
            val base = server.url("/api/")
            val playlistUrl = server.url("/api/v1/hls/session-1/master.m3u8").toString()
            val segmentUrl = server.url("/other/segment_000.ts").toString()
            val request = PlaybackMediaRequest(
                source = PlaybackSource(playlistUrl, PlaybackMode.Hls),
                httpClient = ScopedTestHttpClient.create(base)
            )
            val factory = PlaybackMedia3Boundary.createDataSourceFactory(request)

            factory.openSource(playlistUrl)
            factory.openSource(segmentUrl)

            val playlistRequest = server.takeRequest()
            assertEquals("Bearer session-token", playlistRequest.headers["Authorization"])
            server.takeRequest().assertNoScopedHeaders()
        }
    }

    @Test
    fun `side loaded subtitle requests use the scoped OkHttp client transport`() {
        MockWebServer().use { server ->
            server.enqueueMedia("text/vtt", "WEBVTT\n\n00:00:01.000 --> 00:00:02.000\nHello\n")
            server.start()
            val base = server.url("/api/")
            val mediaUrl = server.url("/api/v1/items/i/stream").toString()
            val subtitleUrl = server.url("/api/v1/items/i/subtitles/sub-1").toString()
            val request = PlaybackMediaRequest(
                source = PlaybackSource(mediaUrl, PlaybackMode.Direct),
                headers = mapOf("Authorization" to "Bearer static-token"),
                httpClient = ScopedTestHttpClient.create(base),
                subtitleConfigurations = listOf(
                    PlaybackSubtitleConfiguration(
                        id = "sub-1",
                        uri = subtitleUrl,
                        language = "en",
                        label = "English"
                    )
                )
            )
            val factory = PlaybackMedia3Boundary.createDataSourceFactory(request)

            factory.openSource(subtitleUrl) { dataSource ->
                val buffer = ByteArray(64)
                val read = dataSource.read(buffer, 0, buffer.size)
                assertEquals(
                    "WEBVTT\n\n00:00:01.000 --> 00:00:02.000\nHello\n",
                    buffer.copyOf(read).decodeToString()
                )
            }

            server.takeRequest().assertScopedHeaders()
        }
    }

    @Test
    fun `out of scope side loaded subtitle URL receives no credentials`() {
        MockWebServer().use { allowed ->
            MockWebServer().use { other ->
                allowed.start()
                other.start()
                allowed.enqueueMedia("text/vtt", "WEBVTT")
                other.enqueueMedia("text/vtt", "WEBVTT")
                val base = allowed.url("/api/")
                val allowedSubtitle = allowed.url("/api/v1/items/i/subtitles/s1").toString()
                val outsideSubtitle = other.url("/api/v1/items/i/subtitles/s2").toString()
                val request = PlaybackMediaRequest(
                    source = PlaybackSource(
                        allowed.url("/api/v1/items/i/stream").toString(),
                        PlaybackMode.Direct
                    ),
                    httpClient = ScopedTestHttpClient.create(base)
                )
                val factory = PlaybackMedia3Boundary.createDataSourceFactory(request)

                factory.openSource(allowedSubtitle)
                factory.openSource(outsideSubtitle)

                allowed.takeRequest().assertCredentials()
                other.takeRequest().assertNoScopedHeaders()
            }
        }
    }
}
