package blue.mariner.mariner.discovery

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.Genre
import blue.mariner.mariner.core.api.Trailer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class DiscoveryContentMapperTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val mapper = DiscoveryContentMapper(context)

    @Test
    fun `fallback genre labels match web rules for open provider names and casing`() {
        val labels = GenreLabels(context)
        assertEquals(
            "Raw Server Name",
            labels.label(Genre(id = "g", key = "space_opera", name = "raw server name"))
        )
        assertEquals(
            "Dark Fantasy",
            labels.label(Genre(id = "g", key = "dark-fantasy", name = ""))
        )
        assertEquals("Open Format", labels.label(key = null, name = "open_format"))
        assertEquals(
            "Shoegaze",
            labels.label(Genre(id = "g", key = "open_shoegaze", name = "Shoegaze"))
        )
        assertEquals(
            "Neo-noir",
            labels.label(Genre(id = "g", key = "open_neo_noir", name = "neo-noir"))
        )
        assertEquals(
            "حركة",
            labels.label(Genre(id = "g", key = "open_1a2b3c4d5e6f7788", name = "حركة"))
        )
        assertEquals(
            "HBO",
            labels.label(Genre(id = "g", key = "open_hbo", name = "HBO"))
        )
        assertEquals(
            "TV Movie",
            labels.label(Genre(id = "g", key = "open_tv_movie", name = "tv movie"))
        )
        assertEquals(
            "Science Fiction",
            labels.label(Genre(id = "g", key = "open_scifi", name = "Science Fiction"))
        )
        assertEquals(
            context.getString(R.string.genres_unknown),
            labels.label(key = " ", name = null)
        )
        assertEquals(
            context.getString(R.string.genres_unknown),
            labels.label(key = "open_1a2b3c4d5e6f7788", name = null)
        )
    }

    @Test
    @Config(qualifiers = "de")
    fun `german locale maps genre labels language country and score formatting`() {
        val detail = mapper.itemDetail(sampleItemDetail())
        assertEquals(listOf("Science-Fiction", "Drama"), detail.genres)
        val metadata = detail.metadata.associate { it.label to it.value }
        assertEquals("Englisch", metadata[context.getString(R.string.detail_language)])
        assertEquals("Vereinigte Staaten", metadata[context.getString(R.string.detail_country)])
        assertEquals("7,6", metadata[context.getString(R.string.detail_voteAverage)])
        assertEquals("8", metadata[context.getString(R.string.detail_marinerScore)])
        assertTrue(detail.hasArtwork)
    }

    @Test
    @Config(qualifiers = "fr")
    fun `french locale maps canonical genre keys to localized labels`() {
        val detail = mapper.itemDetail(sampleItemDetail())
        assertEquals(listOf("Science-fiction", "Drame"), detail.genres)
    }

    @Test
    fun `trailer mapping retains urls and hides non-actionable url only rows`() {
        val detail = mapper.itemDetail(
            sampleItemDetail().copy(
                trailers = listOf(
                    Trailer(
                        name = null,
                        url = "https://example.com/valid.mp4",
                        site = null,
                        kind = null
                    ),
                    Trailer(
                        name = "Named FTP",
                        url = "ftp://example.com/invalid.mp4",
                        site = null,
                        kind = null
                    ),
                    Trailer(
                        name = null,
                        url = "ftp://example.com/only-url.mp4",
                        site = null,
                        kind = null
                    ),
                    Trailer(
                        name = "No URL",
                        url = null,
                        site = "YouTube",
                        kind = "Trailer"
                    )
                )
            )
        )

        assertEquals(listOf("Trailer", "Named FTP", "No URL"), detail.trailers.map { it.name })
        assertEquals("https://example.com/valid.mp4", detail.trailers[0].url)
        assertEquals("https://example.com/valid.mp4", detail.trailers[0].actionableUrl)
        assertEquals("ftp://example.com/invalid.mp4", detail.trailers[1].url)
        assertNull(detail.trailers[1].actionableUrl)
        assertNull(detail.trailers[2].url)
        assertEquals("Trailer, YouTube", detail.trailers[2].details)
    }

    @Test
    fun `unexpected language and country values fall back safely`() {
        val detail = mapper.itemDetail(
            sampleItemDetail().copy(
                originalLanguage = "en_US",
                originalCountry = "United States"
            )
        )
        val metadata = detail.metadata.associate { it.label to it.value }
        assertEquals("English", metadata[context.getString(R.string.detail_language)])
        assertEquals("United States", metadata[context.getString(R.string.detail_country)])
    }

    @Test
    fun `detail artwork presence reflects poster or backdrop urls`() {
        val withArt = mapper.itemDetail(sampleItemDetail())
        assertTrue(withArt.hasArtwork)
        val withoutArt = mapper.itemDetail(
            sampleItemDetail().copy(posterUrl = null, backdropUrl = null)
        )
        assertFalse(withoutArt.hasArtwork)
        val show = mapper.showDetail(sampleShowDetail())
        assertTrue(show.hasArtwork)
        val showWithoutArt = mapper.showDetail(
            sampleShowDetail().copy(
                show = sampleShowDetail().show.copy(posterUrl = null, backdropUrl = null)
            )
        )
        assertFalse(showWithoutArt.hasArtwork)
        val season = mapper.seasonDetail(
            sampleSeasonDetail().let { detail ->
                detail.copy(
                    season = detail.season.copy(posterUrl = "https://media.example.com/season.jpg")
                )
            }
        )
        assertTrue(season.hasArtwork)
    }
}
