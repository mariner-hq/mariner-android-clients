package blue.mariner.mariner.core.playback

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NativePlaybackSettingsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val player = ExoPlayer.Builder(context).build()
    private val settings = NativePlaybackSettings()
    private val audio = Format.Builder().setSampleMimeType(
        "audio/mp4a-latm"
    ).setLanguage("en").build()
    private val captions = Format.Builder().setSampleMimeType("text/vtt").build()
    private val video = Format.Builder().setSampleMimeType("video/avc").setHeight(720).build()
    private var tracks = Tracks(
        listOf(
            group("audio", audio, audio.buildUpon().setLanguage("fr").build()),
            group("captions", captions),
            group("video", video, video.buildUpon().setHeight(1080).build())
        )
    )
    private val source = object : ForwardingPlayer(player) {
        override fun getCurrentTracks() = tracks
    }

    @After
    fun release() {
        settings.attach(null)
        player.release()
    }

    @Test
    fun `audio and text overrides coexist and off only disables captions`() {
        settings.attach(source)
        settings.select(settings.options.value.single { it.language == "fr" })
        val audioGroup = tracks.groups.first().mediaTrackGroup
        assertEquals(listOf(1), player.trackSelectionParameters.overrides[audioGroup]?.trackIndices)
        assertTrue(settings.options.value.single { it.language == "en" }.selected)
        settings.select(
            settings.options.value.single {
                it.setting == NativeSetting.Captions &&
                    it.ordinal == 0
            }
        )
        assertTrue(C.TRACK_TYPE_TEXT in player.trackSelectionParameters.disabledTrackTypes)
        assertTrue(audioGroup in player.trackSelectionParameters.overrides)
        settings.select(
            settings.options.value.single {
                it.setting == NativeSetting.Captions &&
                    it.ordinal == 1
            }
        )
        assertFalse(C.TRACK_TYPE_TEXT in player.trackSelectionParameters.disabledTrackTypes)
        assertEquals(2, player.trackSelectionParameters.overrides.size)
    }

    @Test
    fun `unsupported and stale options cannot retarget another stream`() {
        settings.attach(source)
        val old = settings.options.value.single { it.language == "fr" }
        settings.attach(null)
        assertTrue(settings.options.value.isEmpty())
        settings.attach(source)
        settings.select(old)
        assertTrue(player.trackSelectionParameters.overrides.isEmpty())
        val current = settings.options.value.single { it.language == "fr" }
        val group = tracks.groups.first()
        tracks = Tracks(
            listOf(
                Tracks.Group(
                    group.mediaTrackGroup,
                    false,
                    intArrayOf(C.FORMAT_HANDLED, C.FORMAT_UNSUPPORTED_TYPE),
                    booleanArrayOf(true, false)
                )
            )
        )
        settings.select(current)
        assertTrue(player.trackSelectionParameters.overrides.isEmpty())
        settings.refresh(source)
        assertTrue(settings.options.value.all { it.setting == NativeSetting.Speed })
    }

    @Test
    fun `speed and adaptive cap leave pause and progress untouched and reset per item`() {
        player.seekTo(5000L)
        settings.attach(source)
        settings.select(settings.options.value.single { it.speed == 1.5f })
        settings.select(settings.options.value.single { it.height == 720 })
        assertEquals(720, player.trackSelectionParameters.maxVideoHeight)
        assertEquals(1.5f, player.playbackParameters.speed)
        assertEquals(5000L, player.currentPosition)
        assertFalse(player.playWhenReady)
        val replacement = ExoPlayer.Builder(context).build()
        try {
            settings.attach(replacement)
            assertEquals(720, replacement.trackSelectionParameters.maxVideoHeight)
            assertEquals(1.5f, replacement.playbackParameters.speed)
            settings.resetForItem()
            settings.attach(null)
            assertTrue(settings.options.value.isEmpty())
        } finally {
            replacement.release()
        }
    }

    private fun group(id: String, vararg formats: Format) = Tracks.Group(
        TrackGroup(id, *formats),
        false,
        IntArray(formats.size) { C.FORMAT_HANDLED },
        BooleanArray(formats.size) { it == 0 }
    )
}
