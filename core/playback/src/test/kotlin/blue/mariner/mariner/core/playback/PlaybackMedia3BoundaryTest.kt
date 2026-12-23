package blue.mariner.mariner.core.playback

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.media3.datasource.DataSpec
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.test.core.app.ApplicationProvider
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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

    @Test
    fun `request with subtitle configurations attaches media3 subtitle configurations`() {
        val subtitle = PlaybackSubtitleConfiguration(
            id = "sub-1",
            uri = "https://media.example.com/api/v1/items/i/subtitles/sub-1",
            language = "en",
            label = "English",
            selectionFlags = PlaybackSubtitleConfiguration.SELECTION_FLAG_DEFAULT or
                PlaybackSubtitleConfiguration.SELECTION_FLAG_FORCED,
            roleFlags = PlaybackSubtitleConfiguration.ROLE_FLAG_SUBTITLE or
                PlaybackSubtitleConfiguration.ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND
        )
        val request = PlaybackMediaRequest(
            source = PlaybackSource(
                "https://media.example.com/api/v1/items/i/stream",
                PlaybackMode.Direct
            ),
            subtitleConfigurations = listOf(subtitle)
        )

        val mediaItem = PlaybackMedia3Boundary.createMediaItem(request)
        val configurations = mediaItem.localConfiguration?.subtitleConfigurations
        assertNotNull(configurations)
        assertEquals(1, configurations?.size)
        val mediaSubtitle = configurations?.single() ?: error("expected subtitle config")
        assertEquals(subtitle.uri, mediaSubtitle.uri.toString())
        assertEquals("sub-1", mediaSubtitle.id)
        assertEquals("text/vtt", mediaSubtitle.mimeType)
        assertEquals("en", mediaSubtitle.language)
        assertEquals("English", mediaSubtitle.label)
        assertEquals(subtitle.effectiveSelectionFlags, mediaSubtitle.selectionFlags)
        assertEquals(subtitle.roleFlags, mediaSubtitle.roleFlags)
        assertTrue((mediaSubtitle.selectionFlags and C.SELECTION_FLAG_DEFAULT) != 0)
        assertTrue((mediaSubtitle.selectionFlags and C.SELECTION_FLAG_AUTOSELECT) != 0)
        assertTrue((mediaSubtitle.selectionFlags and C.SELECTION_FLAG_FORCED) != 0)
    }

    @Test
    fun `hearing impaired default subtitle keeps media3 flags through boundary`() {
        val track = PlaybackSubtitleTrack(
            id = "en-sdh",
            mediaItemId = "item-1",
            format = "vtt",
            servable = true,
            isDefault = true,
            hearingImpaired = true,
            language = "en",
            title = "English SDH"
        )
        val sideLoad = PlaybackSubtitleSelection.planSideLoad(
            track,
            itemId = "item-1",
            subtitleUrl = "https://media.example.com/api/v1/items/item-1/subtitles/en-sdh"
        ) as PlaybackSubtitlePlan.SideLoad
        val request = PlaybackMediaRequest(
            source = PlaybackSource(
                "https://media.example.com/api/v1/items/item-1/stream",
                PlaybackMode.Direct
            ),
            subtitleConfigurations = listOf(sideLoad.configuration)
        )

        val mediaItem = PlaybackMedia3Boundary.createMediaItem(request)
        val subtitle = mediaItem.localConfiguration?.subtitleConfigurations?.single()
            ?: error("expected media3 subtitle configuration")
        assertEquals(
            C.ROLE_FLAG_SUBTITLE or C.ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND,
            subtitle.roleFlags
        )
        assertTrue((subtitle.roleFlags and C.ROLE_FLAG_SUBTITLE) != 0)
        assertTrue((subtitle.roleFlags and C.ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND) != 0)
        assertTrue((subtitle.selectionFlags and C.SELECTION_FLAG_DEFAULT) != 0)
        assertTrue((subtitle.selectionFlags and C.SELECTION_FLAG_AUTOSELECT) != 0)
        assertTrue((subtitle.selectionFlags and C.SELECTION_FLAG_FORCED) == 0)

        val source = PlaybackMedia3Boundary.createMediaSource(request)
        assertTrue(source is MergingMediaSource)
        val sourceSubtitle = source.mediaItem.localConfiguration
            ?.subtitleConfigurations
            ?.single()
            ?: error("expected merged media3 subtitle configuration")
        assertEquals(subtitle.roleFlags, sourceSubtitle.roleFlags)
        assertEquals(subtitle.selectionFlags, sourceSubtitle.selectionFlags)
    }

    @Test
    fun `default subtitle keeps subtitle role without hearing impaired flag through boundary`() {
        val track = PlaybackSubtitleTrack(
            id = "en-default",
            mediaItemId = "item-1",
            format = "vtt",
            servable = true,
            isDefault = true,
            hearingImpaired = false,
            language = "en",
            title = "English"
        )
        val sideLoad = PlaybackSubtitleSelection.planSideLoad(
            track,
            itemId = "item-1",
            subtitleUrl = "https://media.example.com/api/v1/items/item-1/subtitles/en-default"
        ) as PlaybackSubtitlePlan.SideLoad
        val request = PlaybackMediaRequest(
            source = PlaybackSource(
                "https://media.example.com/api/v1/items/item-1/stream",
                PlaybackMode.Direct
            ),
            subtitleConfigurations = listOf(sideLoad.configuration)
        )

        val subtitle = PlaybackMedia3Boundary.createMediaItem(request)
            .localConfiguration
            ?.subtitleConfigurations
            ?.single()
            ?: error("expected media3 subtitle configuration")
        assertEquals(C.ROLE_FLAG_SUBTITLE, subtitle.roleFlags)
        assertTrue((subtitle.roleFlags and C.ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND) == 0)
        assertTrue((subtitle.selectionFlags and C.SELECTION_FLAG_DEFAULT) != 0)
        assertTrue((subtitle.selectionFlags and C.SELECTION_FLAG_AUTOSELECT) != 0)
    }

    @Test
    fun `request with subtitle configurations wraps direct and hls sources with merging source`() {
        val subtitle = PlaybackSubtitleConfiguration(
            id = "sub-1",
            uri = "https://media.example.com/api/v1/items/i/subtitles/sub-1",
            language = "en",
            label = "English"
        )
        for (mode in listOf(PlaybackMode.Direct, PlaybackMode.Hls)) {
            val url = if (mode == PlaybackMode.Hls) {
                "https://media.example.com/api/v1/hls/session-1/master.m3u8"
            } else {
                "https://media.example.com/api/v1/items/i/stream"
            }
            val request = PlaybackMediaRequest(
                source = PlaybackSource(url, mode),
                subtitleConfigurations = listOf(subtitle)
            )

            val source = PlaybackMedia3Boundary.createMediaSource(request)

            assertTrue(source is MergingMediaSource)
            assertEquals(
                1,
                source.mediaItem.localConfiguration?.subtitleConfigurations?.size
            )
        }
    }

    @Test
    fun `side loaded subtitle requests use the scoped OkHttp client transport`() {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "text/vtt")
                    .body("WEBVTT\n\n00:00:01.000 --> 00:00:02.000\nHello\n")
                    .build()
            )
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
            val dataSource = PlaybackMedia3Boundary.createDataSourceFactory(request)
                .createDataSource()

            try {
                dataSource.open(DataSpec(Uri.parse(subtitleUrl)))
                val buffer = ByteArray(64)
                val read = dataSource.read(buffer, 0, buffer.size)
                assertEquals(
                    "WEBVTT\n\n00:00:01.000 --> 00:00:02.000\nHello\n",
                    buffer.copyOf(read).decodeToString()
                )
            } finally {
                dataSource.close()
            }

            val recorded = server.takeRequest()
            assertEquals("Bearer session-token", recorded.headers["Authorization"])
            assertEquals("device-token", recorded.headers["X-Mariner-Device"])
            assertEquals("en-US", recorded.headers["Accept-Language"])
        }
    }

    @Test
    fun `out of scope side loaded subtitle URL receives no credentials`() {
        MockWebServer().use { allowed ->
            MockWebServer().use { other ->
                allowed.start()
                other.start()
                allowed.enqueue(
                    MockResponse.Builder()
                        .code(200)
                        .addHeader("Content-Type", "text/vtt")
                        .body("WEBVTT")
                        .build()
                )
                other.enqueue(
                    MockResponse.Builder()
                        .code(200)
                        .addHeader("Content-Type", "text/vtt")
                        .body("WEBVTT")
                        .build()
                )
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

                val inScope = factory.createDataSource()
                try {
                    inScope.open(DataSpec(Uri.parse(allowedSubtitle)))
                } finally {
                    inScope.close()
                }
                val outOfScope = factory.createDataSource()
                try {
                    outOfScope.open(DataSpec(Uri.parse(outsideSubtitle)))
                } finally {
                    outOfScope.close()
                }

                val allowedRequest = allowed.takeRequest()
                assertEquals("Bearer session-token", allowedRequest.headers["Authorization"])
                assertEquals("device-token", allowedRequest.headers["X-Mariner-Device"])
                val otherRequest = other.takeRequest()
                assertNull(otherRequest.headers["Authorization"])
                assertNull(otherRequest.headers["X-Mariner-Device"])
                assertNull(otherRequest.headers["Accept-Language"])
            }
        }
    }

    @Test
    fun `resolves track selection override for matching side loaded subtitle track`() {
        val embeddedFormat = Format.Builder()
            .setId("embedded")
            .setSampleMimeType("text/vtt")
            .build()
        val selectedFormat = Format.Builder()
            .setId("sub-1")
            .setSampleMimeType("text/vtt")
            .setSelectionFlags(
                PlaybackSubtitleConfiguration.SELECTION_FLAG_DEFAULT or
                    PlaybackSubtitleConfiguration.SELECTION_FLAG_AUTOSELECT
            )
            .build()
        val embeddedGroup = TrackGroup(embeddedFormat)
        val selectedGroup = TrackGroup(selectedFormat)
        val tracks = Tracks(
            listOf(
                Tracks.Group(
                    embeddedGroup,
                    false,
                    intArrayOf(C.FORMAT_HANDLED),
                    booleanArrayOf(true)
                ),
                Tracks.Group(
                    selectedGroup,
                    false,
                    intArrayOf(C.FORMAT_HANDLED),
                    booleanArrayOf(false)
                )
            )
        )

        val override = PlaybackMedia3Boundary.subtitleSelectionOverride(tracks, "sub-1")

        assertNotNull(override)
        assertEquals(selectedGroup, override?.mediaTrackGroup)
        assertEquals(listOf(0), override?.trackIndices)
        assertEquals(C.TRACK_TYPE_TEXT, override?.type)
        assertNull(PlaybackMedia3Boundary.subtitleSelectionOverride(tracks, "missing"))
    }

    @Test
    fun `creates prepared exoplayer with explicitly selected side loaded subtitle and offset`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val request = PlaybackMediaRequest(
            source = PlaybackSource(
                "https://media.example.com/api/v1/hls/session-1/master.m3u8",
                PlaybackMode.Hls
            ),
            subtitleConfigurations = listOf(
                PlaybackSubtitleConfiguration(
                    id = "sub-1",
                    uri = "https://media.example.com/api/v1/items/i/subtitles/sub-1",
                    language = "en",
                    label = "English",
                    selectionFlags = 0,
                    explicitlySelected = true
                )
            ),
            subtitleContentOffsetSeconds = 120.0
        )

        val player = PlaybackMedia3Boundary.createPlayer(
            context = context,
            request = request,
            startPositionMs = 0L,
            playWhenReady = false
        )

        try {
            assertEquals(0L, player.currentPosition)
            assertEquals(false, player.playWhenReady)
        } finally {
            player.release()
        }
    }
}
