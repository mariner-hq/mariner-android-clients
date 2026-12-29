package blue.mariner.mariner.core.playback

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackSubtitleSelectionTest {
    private val textTrack = PlaybackSubtitleTrack(
        id = "text",
        mediaItemId = "m1",
        format = "vtt",
        servable = true,
        language = "en"
    )
    private val imageTrack = textTrack.copy(
        id = "pgs",
        format = "hdmv_pgs_subtitle",
        servable = false,
        burnable = true
    )
    private val en = textTrack.copy(id = "en")
    private val frDefault = textTrack.copy(id = "fr", language = "fr", isDefault = true)

    private fun selectedId(
        tracks: List<PlaybackSubtitleTrack>,
        preferred: String,
        preferForced: Boolean = false
    ) = PlaybackSubtitleSelection.selectTrack(
        tracks,
        PlaybackSubtitleSelectionPreference(
            preferredLanguage = preferred,
            preferForced = preferForced
        )
    )?.id

    private fun foreignAudioId(
        tracks: List<PlaybackSubtitleTrack>,
        preferred: String,
        audio: String?
    ) = PlaybackSubtitleSelection.selectTrack(
        tracks,
        PlaybackSubtitleSelectionPreference(
            mode = PlaybackSubtitlePreferenceMode.ForeignAudio,
            preferredLanguage = preferred,
            audioLanguage = audio
        )
    )?.id

    @Test
    fun `off returns no automatic track while a forced track still shows when off`() {
        val forced = textTrack.copy(id = "forced", language = "fr", forced = true)
        val plain = textTrack.copy(id = "plain", isDefault = true)
        val preference = PlaybackSubtitleSelectionPreference(
            mode = PlaybackSubtitlePreferenceMode.Off,
            preferredLanguage = "en"
        )

        assertNull(PlaybackSubtitleSelection.selectTrack(listOf(forced, plain), preference))
        assertEquals(
            "forced",
            PlaybackSubtitleSelection.effectiveTrack(null, listOf(forced, plain))?.id
        )
        assertEquals(
            "plain",
            PlaybackSubtitleSelection.effectiveTrack("plain", listOf(forced, plain))?.id
        )
        assertNull(
            PlaybackSubtitleSelection.effectiveTrack("missing", listOf(forced, plain))
        )

        val image = imageTrack.copy(id = "image", forced = true)
        assertNull(PlaybackSubtitleSelection.effectiveTrack("image", listOf(image, plain)))
        assertNull(PlaybackSubtitleSelection.effectiveTrack(null, listOf(image)))
        assertEquals(
            "forced",
            PlaybackSubtitleSelection.effectiveTrack(null, listOf(image, forced, plain))?.id
        )
    }

    @Test
    fun `preferred language wins with exact code and optional forced priority`() {
        assertEquals("en", selectedId(listOf(en, frDefault), "en"))
        assertEquals("fr", selectedId(listOf(en, frDefault), "de"))
        assertEquals(
            "eng",
            selectedId(listOf(textTrack.copy(id = "eng", language = "eng"), frDefault), "en")
        )
        assertEquals(
            "fra",
            selectedId(listOf(textTrack.copy(id = "fra", language = "fra"), frDefault), "fr")
        )
        assertEquals(
            "fre",
            selectedId(listOf(textTrack.copy(id = "fre", language = "fre"), frDefault), "fr")
        )
        assertEquals(
            "fr",
            selectedId(listOf(textTrack.copy(id = "fr", language = "fr"), frDefault), "fr")
        )

        val enPlain = textTrack.copy(id = "en-plain")
        val enForced = textTrack.copy(id = "en-forced", forced = true)
        assertEquals("en-forced", selectedId(listOf(enPlain, enForced), "en", preferForced = true))
        val frForced = textTrack.copy(id = "fr-forced", language = "fr", forced = true)
        assertEquals(
            "fr-forced",
            selectedId(listOf(frDefault, frForced), "de", preferForced = true)
        )
        assertEquals("fr", selectedId(listOf(frDefault, frForced), "de"))
    }

    @Test
    fun `optional device locale compatibility field supplies a secondary preference`() {
        val fromLocale = PlaybackSubtitleSelectionPreference(
            deviceLanguages = PlaybackSubtitleSelectionPreference.deviceLanguages(Locale.US)
        )
        assertEquals(
            "en",
            PlaybackSubtitleSelection.selectTrack(listOf(en, frDefault), fromLocale)?.id
        )

        val profileMisses = PlaybackSubtitleSelectionPreference(
            preferredLanguage = "de",
            deviceLanguages = listOf("fr")
        )
        assertEquals(
            "fr",
            PlaybackSubtitleSelection.selectTrack(listOf(en, frDefault), profileMisses)?.id
        )

        assertEquals(
            listOf("pt", "por"),
            PlaybackSubtitleSelectionPreference.deviceLanguages(
                Locale.Builder().setLanguage("pt").setRegion("BR").build()
            )
        )
        val deviceCodes = PlaybackSubtitleSelectionPreference.deviceLanguages(Locale.FRANCE)
        assertEquals("fr", deviceCodes.first())
    }

    @Test
    fun `canonical language matching handles iso 639 prefixes and bibliographic aliases`() {
        val eng = textTrack.copy(id = "eng", language = "eng")
        assertEquals("eng", selectedId(listOf(frDefault, eng), "en"))
        assertEquals("en", selectedId(listOf(frDefault, en), "ENG"))
        assertEquals(
            "fr",
            selectedId(listOf(textTrack.copy(id = "zz", language = "zz"), frDefault), "fr-CA")
        )
        assertEquals(
            "fr",
            selectedId(listOf(textTrack.copy(id = "zz", language = "zz"), frDefault), "zz")
        )
    }

    @Test
    fun `empty preferences fall back to the container default and ignore non-servable tracks`() {
        val defaultTrack = textTrack.copy(id = "default", language = "fr", isDefault = true)
        assertEquals(
            "default",
            PlaybackSubtitleSelection.selectTrack(
                listOf(textTrack.copy(id = "plain"), defaultTrack),
                PlaybackSubtitleSelectionPreference()
            )?.id
        )
        assertNull(
            PlaybackSubtitleSelection.selectTrack(
                listOf(textTrack.copy(id = "plain")),
                PlaybackSubtitleSelectionPreference()
            )
        )
        val pgs = imageTrack.copy(isDefault = true)
        assertNull(
            PlaybackSubtitleSelection.selectTrack(
                listOf(pgs),
                PlaybackSubtitleSelectionPreference()
            )
        )
        assertEquals(
            "default",
            PlaybackSubtitleSelection.selectTrack(
                listOf(pgs, defaultTrack),
                PlaybackSubtitleSelectionPreference()
            )?.id
        )
    }

    @Test
    fun `foreign audio requires subtitles only when preferred language differs from audio`() {
        val defaultTrack = textTrack.copy(id = "default", language = "fr", isDefault = true)
        val tracks = listOf(en, defaultTrack)
        val enDefault = textTrack.copy(id = "en-default", isDefault = true)

        assertEquals(
            "default",
            foreignAudioId(listOf(defaultTrack, en), preferred = "fr", audio = "fra")
        )
        assertEquals(
            "fr-bib",
            foreignAudioId(
                listOf(textTrack.copy(id = "fr-bib", language = "fr", isDefault = true), en),
                preferred = "fr",
                audio = "fre"
            )
        )
        assertEquals(
            "en",
            foreignAudioId(listOf(defaultTrack, en), preferred = "en", audio = "fra")
        )
        assertEquals(
            "default",
            foreignAudioId(listOf(defaultTrack, en), preferred = "en", audio = "eng")
        )
        assertEquals(
            "en-default",
            foreignAudioId(
                listOf(textTrack.copy(id = "br", language = "br", isDefault = true), enDefault),
                preferred = "en",
                audio = "und"
            )
        )

        assertEquals("default", foreignAudioId(tracks, preferred = "en", audio = "en"))
        assertEquals("en", foreignAudioId(tracks, preferred = "en", audio = "ja"))
        assertEquals("default", foreignAudioId(tracks, preferred = "", audio = "ja"))
        assertEquals("en", foreignAudioId(listOf(en), preferred = "en", audio = null))
        assertEquals(
            "en",
            PlaybackSubtitleSelection.selectTrack(
                tracks,
                PlaybackSubtitleSelectionPreference(
                    mode = PlaybackSubtitlePreferenceMode.Always,
                    preferredLanguage = "en",
                    audioLanguage = "en"
                )
            )?.id
        )
    }

    @Test
    fun `preference mode maps wire values and falls back to always`() {
        assertEquals(
            PlaybackSubtitlePreferenceMode.Off,
            PlaybackSubtitlePreferenceMode.fromWire(" OFF ")
        )
        assertEquals(
            PlaybackSubtitlePreferenceMode.ForeignAudio,
            PlaybackSubtitlePreferenceMode.fromWire("foreign_audio")
        )
        assertEquals(
            PlaybackSubtitlePreferenceMode.Always,
            PlaybackSubtitlePreferenceMode.fromWire("unknown")
        )
        assertEquals(
            PlaybackSubtitlePreferenceMode.Always,
            PlaybackSubtitlePreferenceMode.fromWire(null)
        )
    }

    @Test
    fun `subtitle labels and kinds separate text image and unsupported formats`() {
        assertEquals(
            "English SDH",
            textTrack.copy(id = "s1", title = " English SDH ").label
        )
        assertEquals("FR", textTrack.copy(id = "s2", language = "fr", title = "   ").label)
        assertEquals("VTT", textTrack.copy(id = "s3", language = null).label)

        assertEquals(PlaybackSubtitleKind.Text, textTrack.kind)
        assertEquals(
            PlaybackSubtitleKind.Image,
            imageTrack.kind
        )
        assertEquals(
            PlaybackSubtitleKind.Image,
            textTrack.copy(id = "pgs-external", format = "HDMV_PGS_SUBTITLE", servable = false).kind
        )
        assertEquals(
            PlaybackSubtitleKind.Image,
            textTrack.copy(id = "dvd", format = "dvd_subtitle", servable = false).kind
        )
        assertEquals(
            PlaybackSubtitleKind.Unsupported,
            textTrack.copy(id = "dvb", format = "dvb_subtitle", servable = false).kind
        )
        assertEquals(
            PlaybackSubtitleKind.Unsupported,
            textTrack.copy(id = "unknown", format = "unknown", servable = false).kind
        )
        assertThrows(IllegalArgumentException::class.java) {
            textTrack.copy(id = " ")
        }
        assertThrows(IllegalArgumentException::class.java) {
            textTrack.copy(id = "bad-format", format = " ")
        }
    }

    @Test
    fun `burn in verification requires a matching item and burnable image track`() {
        val image = imageTrack.copy(isDefault = true)
        val textBurnable = textTrack.copy(burnable = true)
        val nonBurnableImage = textTrack.copy(id = "dvd", format = "dvd_subtitle", servable = false)
        val otherItem = imageTrack.copy(id = "other", mediaItemId = "m2")

        assertTrue(PlaybackSubtitleSelection.isVerifiedBurnableImageTrack(image, "m1"))
        assertTrue(image.requiresBurnIn("m1"))
        assertFalse(PlaybackSubtitleSelection.isVerifiedBurnableImageTrack(image, "m2"))
        assertFalse(PlaybackSubtitleSelection.isVerifiedBurnableImageTrack(image, " "))
        assertFalse(PlaybackSubtitleSelection.isVerifiedBurnableImageTrack(textBurnable, "m1"))
        assertFalse(PlaybackSubtitleSelection.isVerifiedBurnableImageTrack(nonBurnableImage, "m1"))
        assertFalse(PlaybackSubtitleSelection.isVerifiedBurnableImageTrack(otherItem, "m1"))

        assertEquals(
            "pgs",
            PlaybackSubtitleSelection.verifiedBurnTrackId("pgs", listOf(image), "m1")
        )
        assertNull(PlaybackSubtitleSelection.verifiedBurnTrackId(null, listOf(image), "m1"))
        assertNull(
            PlaybackSubtitleSelection.verifiedBurnTrackId("text", listOf(textBurnable), "m1")
        )
        assertNull(PlaybackSubtitleSelection.verifiedBurnTrackId("pgs", listOf(image), "m2"))
        assertNull(
            PlaybackSubtitleSelection.selectTrack(
                listOf(image),
                PlaybackSubtitleSelectionPreference()
            )
        )
        assertTrue(PlaybackSubtitleSelection.canSelectTrack(image, "m1", allowImageBurnIn = true))
        assertFalse(PlaybackSubtitleSelection.canSelectTrack(image, "m1", allowImageBurnIn = false))
        assertFalse(PlaybackSubtitleSelection.canSelectTrack(nonBurnableImage, "m1", true))
        assertTrue(PlaybackSubtitleSelection.canSelectTrack(textTrack, "m1", false))
    }

    @Test
    fun `side load plan distinguishes servable burn in only and unsupported tracks`() {
        val text = textTrack.copy(
            id = "en",
            forced = true,
            isDefault = true,
            hearingImpaired = true
        )
        val image = imageTrack
        val otherImage = image.copy(id = "other", mediaItemId = "m2")
        val unsupported = textTrack.copy(id = "dvb", format = "dvb_subtitle", servable = false)

        val sideLoad = PlaybackSubtitleSelection.planSideLoad(
            text,
            itemId = "m1",
            subtitleUrl = "https://media.example.com/api/v1/items/m1/subtitles/en"
        ) as PlaybackSubtitlePlan.SideLoad
        assertEquals("en", sideLoad.configuration.id)
        assertEquals(text.label, sideLoad.configuration.label)
        assertEquals(text.language, sideLoad.configuration.language)
        assertEquals(
            PlaybackSubtitleConfiguration.SELECTION_FLAG_DEFAULT or
                PlaybackSubtitleConfiguration.SELECTION_FLAG_FORCED,
            sideLoad.configuration.selectionFlags
        )
        assertEquals(
            PlaybackSubtitleConfiguration.ROLE_FLAG_SUBTITLE or
                PlaybackSubtitleConfiguration.ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND,
            sideLoad.configuration.roleFlags
        )

        val missingUrl = PlaybackSubtitleSelection.planSideLoad(
            text,
            "m1",
            subtitleUrl = " "
        ) as PlaybackSubtitlePlan.Unsupported
        assertEquals(PlaybackSubtitleRejection.MissingSubtitleUrl, missingUrl.reason)

        val burnIn = PlaybackSubtitleSelection.planSideLoad(image, "m1", subtitleUrl = null)
        assertEquals(PlaybackSubtitlePlan.BurnInOnly("pgs"), burnIn)
        assertNull(
            PlaybackSubtitleConfiguration.fromTrack(
                image,
                "https://media.example.com/api/v1/items/m1/subtitles/pgs"
            )
        )
        assertNull(PlaybackSubtitleConfiguration.fromTrack(text, " "))

        val mismatch = PlaybackSubtitleSelection.planSideLoad(
            otherImage,
            "m1",
            subtitleUrl = null
        ) as PlaybackSubtitlePlan.Unsupported
        assertEquals(PlaybackSubtitleRejection.NotForCurrentItem, mismatch.reason)

        val rejected = PlaybackSubtitleSelection.planSideLoad(
            unsupported,
            "m1",
            subtitleUrl = null
        ) as PlaybackSubtitlePlan.Unsupported
        assertEquals(PlaybackSubtitleRejection.NotServable, rejected.reason)

        assertEquals(
            PlaybackSubtitlePlan.Off,
            PlaybackSubtitleSelection.planSideLoad(null, "m1", subtitleUrl = null)
        )
    }
}
