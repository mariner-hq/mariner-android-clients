package blue.mariner.mariner.core.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackSubtitleConfigurationTest {
    private val source = PlaybackSource(
        url = "https://media.example.com/api/v1/items/item-1/stream",
        mode = PlaybackMode.Direct
    )

    @Test
    fun `maps server track metadata to side-load flags and label`() {
        val track = PlaybackSubtitleTrack(
            id = "sub-1",
            mediaItemId = "item-1",
            format = "srt",
            servable = true,
            source = "external",
            forced = true,
            isDefault = true,
            hearingImpaired = true,
            language = " en ",
            title = "English SDH"
        )

        val configuration = PlaybackSubtitleConfiguration.fromTrack(
            track,
            " https://media.example.com/api/v1/items/item-1/subtitles/sub-1 "
        ) ?: error("expected side-load configuration")

        assertEquals("sub-1", configuration.id)
        assertEquals(
            "https://media.example.com/api/v1/items/item-1/subtitles/sub-1",
            configuration.uri
        )
        assertEquals("en", configuration.language)
        assertEquals("English SDH", configuration.label)
        assertEquals(PlaybackSubtitleConfiguration.MIME_TYPE_WEBVTT, configuration.mimeType)
        assertEquals(
            PlaybackSubtitleConfiguration.SELECTION_FLAG_DEFAULT or
                PlaybackSubtitleConfiguration.SELECTION_FLAG_FORCED,
            configuration.selectionFlags
        )
        assertEquals(
            PlaybackSubtitleConfiguration.ROLE_FLAG_SUBTITLE or
                PlaybackSubtitleConfiguration.ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND,
            configuration.roleFlags
        )
        assertTrue(configuration.isServerDefault)
        assertTrue(configuration.isServerForced)
        assertTrue(configuration.explicitlySelected)
        assertEquals(
            PlaybackSubtitleConfiguration.SELECTION_FLAG_DEFAULT or
                PlaybackSubtitleConfiguration.SELECTION_FLAG_FORCED or
                PlaybackSubtitleConfiguration.SELECTION_FLAG_AUTOSELECT,
            configuration.effectiveSelectionFlags
        )

        val plain = PlaybackSubtitleConfiguration.fromTrack(
            track.copy(
                forced = false,
                isDefault = false,
                hearingImpaired = false,
                title = null
            ),
            "https://media.example.com/api/v1/items/item-1/subtitles/sub-1"
        ) ?: error("expected side-load configuration")
        assertEquals(0, plain.selectionFlags)
        assertFalse(plain.isServerDefault)
        assertFalse(plain.isServerForced)
        assertEquals(
            PlaybackSubtitleConfiguration.SELECTION_FLAG_DEFAULT or
                PlaybackSubtitleConfiguration.SELECTION_FLAG_AUTOSELECT,
            plain.effectiveSelectionFlags
        )
        assertEquals(PlaybackSubtitleConfiguration.ROLE_FLAG_SUBTITLE, plain.roleFlags)
        assertEquals("EN", plain.label)

        val metadataOnly = PlaybackSubtitleConfiguration.fromTrack(
            track.copy(isDefault = true, forced = false, hearingImpaired = false),
            "https://media.example.com/api/v1/items/item-1/subtitles/sub-1",
            explicitlySelected = false
        ) ?: error("expected side-load configuration")
        assertEquals(
            PlaybackSubtitleConfiguration.SELECTION_FLAG_DEFAULT,
            metadataOnly.selectionFlags
        )
        assertEquals(metadataOnly.selectionFlags, metadataOnly.effectiveSelectionFlags)
        assertTrue(metadataOnly.isServerDefault)
        assertFalse(metadataOnly.explicitlySelected)

        val burnableImage = track.copy(
            id = "pgs",
            format = "hdmv_pgs_subtitle",
            servable = false,
            burnable = true
        )
        assertNull(
            PlaybackSubtitleConfiguration.fromTrack(
                burnableImage,
                "https://media.example.com/api/v1/items/item-1/subtitles/pgs"
            )
        )
        assertNull(PlaybackSubtitleConfiguration.fromTrack(track, " "))
    }

    @Test
    fun `rejects invalid configuration fields`() {
        assertThrows(IllegalArgumentException::class.java) {
            PlaybackSubtitleConfiguration(
                id = " ",
                uri = "https://media.example.com/sub.vtt"
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            PlaybackSubtitleConfiguration(
                id = "sub",
                uri = " "
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            PlaybackSubtitleConfiguration(
                id = "sub",
                uri = "https://media.example.com/sub.vtt\r\nInjected: yes"
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            PlaybackSubtitleConfiguration(
                id = "sub",
                uri = "https://media.example.com/sub.vtt",
                mimeType = " "
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            PlaybackSubtitleConfiguration(
                id = "sub",
                uri = "https://media.example.com/sub.vtt",
                selectionFlags = -1
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            PlaybackSubtitleConfiguration(
                id = "sub",
                uri = "https://media.example.com/sub.vtt",
                roleFlags = -1
            )
        }
    }

    @Test
    fun `request copies subtitle configurations and redacts urls from text`() {
        val configuration = PlaybackSubtitleConfiguration(
            id = "sub-1",
            uri = "https://media.example.com/private/secret-sub.vtt",
            language = "en",
            label = "English"
        )
        val mutable = mutableListOf(configuration)
        val request = PlaybackMediaRequest(
            source = source,
            headers = mapOf("Authorization" to "Bearer secret-token"),
            subtitleConfigurations = mutable
        )
        mutable.add(configuration.copy(id = "later"))

        assertEquals(listOf("sub-1"), request.subtitleConfigurations.map { it.id })
        val text = request.toString()
        assertEquals(
            "PlaybackMediaRequest(source=$source, headerCount=1, subtitleCount=1)",
            text
        )
        assertFalse(text.contains("secret-sub.vtt"))
        assertFalse(text.contains("secret-token"))
    }

    @Test
    fun `header free request keeps legacy text when no subtitles are attached`() {
        val request = PlaybackMediaRequest(source)
        assertTrue(request.subtitleConfigurations.isEmpty())
        assertEquals(
            "PlaybackMediaRequest(source=$source, headerCount=0)",
            request.toString()
        )
    }

    @Test
    fun `subtitle content offset is validated and retained for timing alignment`() {
        val configuration = PlaybackSubtitleConfiguration(
            id = "sub-1",
            uri = "https://media.example.com/sub.vtt"
        )
        val request = PlaybackMediaRequest(
            source = source,
            subtitleConfigurations = listOf(configuration),
            subtitleContentOffsetSeconds = 120.5
        )
        assertEquals(120.5, request.subtitleContentOffsetSeconds, 0.0)
        assertEquals(
            "PlaybackMediaRequest(source=$source, headerCount=0, subtitleCount=1)",
            request.toString()
        )
        assertThrows(IllegalArgumentException::class.java) {
            PlaybackMediaRequest(source, subtitleContentOffsetSeconds = -1.0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            PlaybackMediaRequest(source, subtitleContentOffsetSeconds = Double.NaN)
        }
        assertThrows(IllegalArgumentException::class.java) {
            PlaybackMediaRequest(source, subtitleContentOffsetSeconds = Double.POSITIVE_INFINITY)
        }
    }
}
