package blue.mariner.mariner.core.playback

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaybackMedia3BoundaryTest {
    private val direct = PlaybackSource(
        "https://media.example.com/api/v1/items/i/stream",
        PlaybackMode.Direct
    )
    private val hls = PlaybackSource(
        "https://media.example.com/api/v1/hls/session-1/master.m3u8",
        PlaybackMode.Hls
    )
    private val english = PlaybackSubtitleConfiguration(
        id = "sub-1",
        uri = "https://media.example.com/api/v1/items/i/subtitles/sub-1",
        language = "en",
        label = "English"
    )

    private fun assertPrepared(request: PlaybackMediaRequest, startPositionMs: Long) {
        val player = PlaybackMedia3Boundary.createPlayer(
            context = ApplicationProvider.getApplicationContext<Context>(),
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

    private fun defaultSubtitle(
        id: String,
        title: String,
        hearingImpaired: Boolean
    ): PlaybackMediaRequest {
        val track = PlaybackSubtitleTrack(
            id = id,
            mediaItemId = "item-1",
            format = "vtt",
            servable = true,
            isDefault = true,
            hearingImpaired = hearingImpaired,
            language = "en",
            title = title
        )
        val item = "https://media.example.com/api/v1/items/item-1"
        val sideLoad = PlaybackSubtitleSelection.planSideLoad(
            track,
            itemId = "item-1",
            subtitleUrl = "$item/subtitles/$id"
        ) as PlaybackSubtitlePlan.SideLoad
        return PlaybackMediaRequest(
            source = PlaybackSource("$item/stream", PlaybackMode.Direct),
            subtitleConfigurations = listOf(sideLoad.configuration)
        )
    }

    @Test
    fun `direct source uses progressive media source`() {
        val request = PlaybackMediaRequest(direct, mediaHeaders)

        val source = PlaybackMedia3Boundary.createMediaSource(request)

        assertTrue(source is ProgressiveMediaSource)
    }

    @Test
    fun `hls source uses HLS media source`() {
        val request = PlaybackMediaRequest(hls, mediaHeaders)

        val source = PlaybackMedia3Boundary.createMediaSource(request)

        assertTrue(source is HlsMediaSource)
    }

    @Test
    fun `creates a prepared exoplayer with the request source`() {
        assertPrepared(PlaybackMediaRequest(direct, mediaHeaders), 1_500L)
    }

    @Test
    fun `hls player seeks to explicit session anchor including zero before prepare`() {
        for (startPositionMs in listOf(0L, 2_500L)) {
            assertPrepared(PlaybackMediaRequest(hls), startPositionMs)
        }
    }

    @Test
    fun `request with subtitle configurations attaches media3 subtitle configurations`() {
        val subtitle = english.copy(
            selectionFlags = PlaybackSubtitleConfiguration.SELECTION_FLAG_DEFAULT or
                PlaybackSubtitleConfiguration.SELECTION_FLAG_FORCED,
            roleFlags = PlaybackSubtitleConfiguration.ROLE_FLAG_SUBTITLE or
                PlaybackSubtitleConfiguration.ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND
        )
        val request = PlaybackMediaRequest(
            source = direct,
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
        val request = defaultSubtitle("en-sdh", "English SDH", hearingImpaired = true)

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
        val request = defaultSubtitle("en-default", "English", hearingImpaired = false)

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
        for (media in listOf(direct, hls)) {
            val request = PlaybackMediaRequest(
                source = media,
                subtitleConfigurations = listOf(english)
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
        val request = PlaybackMediaRequest(
            source = hls,
            subtitleConfigurations = listOf(
                english.copy(
                    selectionFlags = 0,
                    explicitlySelected = true
                )
            ),
            subtitleContentOffsetSeconds = 120.0
        )

        assertPrepared(request, 0L)
    }
}
