package blue.mariner.mariner.core.playback

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackSubtitleSelectionTest {
    private fun track(
        id: String,
        language: String? = "en",
        format: String = "vtt",
        servable: Boolean = true,
        forced: Boolean = false,
        isDefault: Boolean = false,
        hearingImpaired: Boolean = false,
        burnable: Boolean = false,
        title: String? = null,
        mediaItemId: String = "m1",
        source: String = "embedded"
    ) = PlaybackSubtitleTrack(
        id = id,
        mediaItemId = mediaItemId,
        format = format,
        servable = servable,
        source = source,
        burnable = burnable,
        forced = forced,
        isDefault = isDefault,
        hearingImpaired = hearingImpaired,
        language = language,
        title = title
    )

    @Test
    fun `off returns no automatic track while a forced track still shows when off`() {
        val forced = track(id = "forced", language = "fr", forced = true)
        val plain = track(id = "plain", language = "en", isDefault = true)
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

        val image = track(
            id = "image",
            language = "en",
            format = "hdmv_pgs_subtitle",
            servable = false,
            forced = true,
            burnable = true
        )
        assertNull(PlaybackSubtitleSelection.effectiveTrack("image", listOf(image, plain)))
        assertNull(PlaybackSubtitleSelection.effectiveTrack(null, listOf(image)))
        assertEquals(
            "forced",
            PlaybackSubtitleSelection.effectiveTrack(null, listOf(image, forced, plain))?.id
        )
    }

    @Test
    fun `preferred language wins with exact code and optional forced priority`() {
        val en = track(id = "en", language = "en")
        val frDefault = track(id = "fr", language = "fr", isDefault = true)
        assertEquals(
            "en",
            PlaybackSubtitleSelection.selectTrack(
                listOf(en, frDefault),
                PlaybackSubtitleSelectionPreference(preferredLanguage = "en")
            )?.id
        )
        assertEquals(
            "fr",
            PlaybackSubtitleSelection.selectTrack(
                listOf(en, frDefault),
                PlaybackSubtitleSelectionPreference(preferredLanguage = "de")
            )?.id
        )
        assertEquals(
            "eng",
            PlaybackSubtitleSelection.selectTrack(
                listOf(track(id = "eng", language = "eng"), frDefault),
                PlaybackSubtitleSelectionPreference(preferredLanguage = "en")
            )?.id
        )
        assertEquals(
            "fra",
            PlaybackSubtitleSelection.selectTrack(
                listOf(track(id = "fra", language = "fra"), frDefault),
                PlaybackSubtitleSelectionPreference(preferredLanguage = "fr")
            )?.id
        )
        assertEquals(
            "fre",
            PlaybackSubtitleSelection.selectTrack(
                listOf(track(id = "fre", language = "fre"), frDefault),
                PlaybackSubtitleSelectionPreference(preferredLanguage = "fr")
            )?.id
        )
        assertEquals(
            "fr",
            PlaybackSubtitleSelection.selectTrack(
                listOf(track(id = "fr", language = "fr"), frDefault),
                PlaybackSubtitleSelectionPreference(preferredLanguage = "fr")
            )?.id
        )

        val enPlain = track(id = "en-plain", language = "en")
        val enForced = track(id = "en-forced", language = "en", forced = true)
        assertEquals(
            "en-forced",
            PlaybackSubtitleSelection.selectTrack(
                listOf(enPlain, enForced),
                PlaybackSubtitleSelectionPreference(
                    preferredLanguage = "en",
                    preferForced = true
                )
            )?.id
        )
        val frForced = track(id = "fr-forced", language = "fr", forced = true)
        assertEquals(
            "fr-forced",
            PlaybackSubtitleSelection.selectTrack(
                listOf(frDefault, frForced),
                PlaybackSubtitleSelectionPreference(
                    preferredLanguage = "de",
                    preferForced = true
                )
            )?.id
        )
        assertEquals(
            "fr",
            PlaybackSubtitleSelection.selectTrack(
                listOf(frDefault, frForced),
                PlaybackSubtitleSelectionPreference(preferredLanguage = "de")
            )?.id
        )
    }

    @Test
    fun `optional device locale compatibility field supplies a secondary preference`() {
        val en = track(id = "en", language = "en")
        val frDefault = track(id = "fr", language = "fr", isDefault = true)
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
        val defaultFr = track(id = "fr", language = "fr", isDefault = true)
        val en = track(id = "en", language = "en")
        val eng = track(id = "eng", language = "eng")
        assertEquals(
            "eng",
            PlaybackSubtitleSelection.selectTrack(
                listOf(defaultFr, eng),
                PlaybackSubtitleSelectionPreference(preferredLanguage = "en")
            )?.id
        )
        assertEquals(
            "en",
            PlaybackSubtitleSelection.selectTrack(
                listOf(defaultFr, en),
                PlaybackSubtitleSelectionPreference(preferredLanguage = "ENG")
            )?.id
        )
        assertEquals(
            "fr",
            PlaybackSubtitleSelection.selectTrack(
                listOf(track(id = "zz", language = "zz"), defaultFr),
                PlaybackSubtitleSelectionPreference(preferredLanguage = "fr-CA")
            )?.id
        )
        assertEquals(
            "fr",
            PlaybackSubtitleSelection.selectTrack(
                listOf(track(id = "zz", language = "zz"), defaultFr),
                PlaybackSubtitleSelectionPreference(preferredLanguage = "zz")
            )?.id
        )
    }

    @Test
    fun `empty preferences fall back to the container default and ignore non-servable tracks`() {
        val defaultTrack = track(id = "default", language = "fr", isDefault = true)
        assertEquals(
            "default",
            PlaybackSubtitleSelection.selectTrack(
                listOf(track(id = "plain", language = "en"), defaultTrack),
                PlaybackSubtitleSelectionPreference()
            )?.id
        )
        assertNull(
            PlaybackSubtitleSelection.selectTrack(
                listOf(track(id = "plain", language = "en")),
                PlaybackSubtitleSelectionPreference()
            )
        )
        val pgs = track(
            id = "pgs",
            language = "en",
            format = "hdmv_pgs_subtitle",
            servable = false,
            isDefault = true,
            burnable = true
        )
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
        val en = track(id = "en", language = "en")
        val defaultTrack = track(id = "default", language = "fr", isDefault = true)
        val tracks = listOf(en, defaultTrack)
        val enDefault = track(id = "en-default", language = "en", isDefault = true)

        assertEquals(
            "default",
            PlaybackSubtitleSelection.selectTrack(
                listOf(defaultTrack, en),
                PlaybackSubtitleSelectionPreference(
                    mode = PlaybackSubtitlePreferenceMode.ForeignAudio,
                    preferredLanguage = "fr",
                    audioLanguage = "fra"
                )
            )?.id
        )
        assertEquals(
            "fr-bib",
            PlaybackSubtitleSelection.selectTrack(
                listOf(track(id = "fr-bib", language = "fr", isDefault = true), en),
                PlaybackSubtitleSelectionPreference(
                    mode = PlaybackSubtitlePreferenceMode.ForeignAudio,
                    preferredLanguage = "fr",
                    audioLanguage = "fre"
                )
            )?.id
        )
        assertEquals(
            "en",
            PlaybackSubtitleSelection.selectTrack(
                listOf(defaultTrack, en),
                PlaybackSubtitleSelectionPreference(
                    mode = PlaybackSubtitlePreferenceMode.ForeignAudio,
                    preferredLanguage = "en",
                    audioLanguage = "fra"
                )
            )?.id
        )
        assertEquals(
            "default",
            PlaybackSubtitleSelection.selectTrack(
                listOf(defaultTrack, en),
                PlaybackSubtitleSelectionPreference(
                    mode = PlaybackSubtitlePreferenceMode.ForeignAudio,
                    preferredLanguage = "en",
                    audioLanguage = "eng"
                )
            )?.id
        )
        assertEquals(
            "en-default",
            PlaybackSubtitleSelection.selectTrack(
                listOf(track(id = "br", language = "br", isDefault = true), enDefault),
                PlaybackSubtitleSelectionPreference(
                    mode = PlaybackSubtitlePreferenceMode.ForeignAudio,
                    preferredLanguage = "en",
                    audioLanguage = "und"
                )
            )?.id
        )

        assertEquals(
            "default",
            PlaybackSubtitleSelection.selectTrack(
                tracks,
                PlaybackSubtitleSelectionPreference(
                    mode = PlaybackSubtitlePreferenceMode.ForeignAudio,
                    preferredLanguage = "en",
                    audioLanguage = "en"
                )
            )?.id
        )
        assertEquals(
            "en",
            PlaybackSubtitleSelection.selectTrack(
                tracks,
                PlaybackSubtitleSelectionPreference(
                    mode = PlaybackSubtitlePreferenceMode.ForeignAudio,
                    preferredLanguage = "en",
                    audioLanguage = "ja"
                )
            )?.id
        )
        assertEquals(
            "default",
            PlaybackSubtitleSelection.selectTrack(
                tracks,
                PlaybackSubtitleSelectionPreference(
                    mode = PlaybackSubtitlePreferenceMode.ForeignAudio,
                    preferredLanguage = "",
                    audioLanguage = "ja"
                )
            )?.id
        )
        assertEquals(
            "en",
            PlaybackSubtitleSelection.selectTrack(
                listOf(en),
                PlaybackSubtitleSelectionPreference(
                    mode = PlaybackSubtitlePreferenceMode.ForeignAudio,
                    preferredLanguage = "en",
                    audioLanguage = null
                )
            )?.id
        )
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
            track(id = "s1", language = "en", title = " English SDH ").label
        )
        assertEquals("FR", track(id = "s2", language = "fr", title = "   ").label)
        assertEquals("VTT", track(id = "s3", language = null, format = "vtt").label)

        assertEquals(PlaybackSubtitleKind.Text, track(id = "text").kind)
        assertEquals(
            PlaybackSubtitleKind.Image,
            track(
                id = "pgs",
                format = "hdmv_pgs_subtitle",
                servable = false,
                burnable = true
            ).kind
        )
        assertEquals(
            PlaybackSubtitleKind.Image,
            track(
                id = "pgs-external",
                format = "HDMV_PGS_SUBTITLE",
                servable = false,
                burnable = false
            ).kind
        )
        assertEquals(
            PlaybackSubtitleKind.Image,
            track(id = "dvd", format = "dvd_subtitle", servable = false).kind
        )
        assertEquals(
            PlaybackSubtitleKind.Unsupported,
            track(id = "dvb", format = "dvb_subtitle", servable = false).kind
        )
        assertEquals(
            PlaybackSubtitleKind.Unsupported,
            track(id = "unknown", format = "unknown", servable = false).kind
        )
        assertThrows(IllegalArgumentException::class.java) {
            track(id = " ")
        }
        assertThrows(IllegalArgumentException::class.java) {
            track(id = "bad-format", format = " ")
        }
    }

    @Test
    fun `burn in verification requires a matching item and burnable image track`() {
        val image = track(
            id = "pgs",
            format = "hdmv_pgs_subtitle",
            servable = false,
            burnable = true,
            isDefault = true,
            mediaItemId = "m1"
        )
        val textBurnable = track(id = "text", burnable = true, mediaItemId = "m1")
        val nonBurnableImage = track(
            id = "dvd",
            format = "dvd_subtitle",
            servable = false,
            burnable = false,
            mediaItemId = "m1"
        )
        val otherItem = track(
            id = "other",
            format = "hdmv_pgs_subtitle",
            servable = false,
            burnable = true,
            mediaItemId = "m2"
        )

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
        assertTrue(PlaybackSubtitleSelection.canSelectTrack(track(id = "text"), "m1", false))
    }

    @Test
    fun `side load plan distinguishes servable burn in only and unsupported tracks`() {
        val text = track(
            id = "en",
            language = "en",
            forced = true,
            isDefault = true,
            hearingImpaired = true
        )
        val image = track(
            id = "pgs",
            format = "hdmv_pgs_subtitle",
            servable = false,
            burnable = true,
            mediaItemId = "m1"
        )
        val otherImage = image.copy(id = "other", mediaItemId = "m2")
        val unsupported = track(
            id = "dvb",
            format = "dvb_subtitle",
            servable = false,
            burnable = false
        )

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
