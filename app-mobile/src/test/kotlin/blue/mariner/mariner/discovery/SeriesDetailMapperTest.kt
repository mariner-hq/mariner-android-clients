package blue.mariner.mariner.discovery

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.Season
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SeriesDetailMapperTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val mapper = DiscoveryContentMapper(context)

    @Test
    fun `episode detail shows its number once even without a title`() {
        val episode = sampleItemDetail().copy(episodeNumber = 3, title = "The Crossing")
        val label = context.getString(R.string.detail_episodeNumber, 3)
        assertEquals(label, mapper.itemDetail(episode).episodeLabel)
        assertNull(mapper.itemDetail(episode.copy(title = label)).episodeLabel)
        val unnamed = mapper.itemDetail(episode.copy(title = " "))
        assertEquals(label, unnamed.title)
        assertNull(unnamed.episodeLabel)
        assertNull(mapper.itemDetail(sampleItemDetail()).episodeLabel)
    }

    @Test
    fun `show detail maps sorted seasons with overview artwork and ratings capability`() {
        val detail = mapper.showDetail(
            sampleShowDetail().copy(
                seasons = listOf(
                    Season(
                        id = "season-2",
                        showId = "show-1",
                        seasonNumber = 2,
                        name = "Second Season",
                        overview = "The second arc.",
                        year = 2022,
                        posterUrl = " /season-2-poster.webp ",
                        backdropUrl = "/season-2-backdrop.webp"
                    ),
                    Season(
                        id = "season-1",
                        showId = "show-1",
                        seasonNumber = 1,
                        name = null,
                        overview = "The first arc.",
                        year = 2019
                    )
                )
            )
        )
        assertEquals(listOf("season-1", "season-2"), detail.seasons.map { it.id })
        val first = detail.seasons[0]
        assertEquals(context.getString(R.string.detail_seasonNumber, 1L), first.title)
        assertEquals("The first arc.", first.overview)
        assertNull(first.artworkPath)
        val second = detail.seasons[1]
        assertEquals("The second arc.", second.overview)
        assertEquals("/season-2-poster.webp", second.posterPath)
        assertEquals("/season-2-backdrop.webp", second.backdropPath)
        assertEquals("/season-2-poster.webp", second.artworkPath)

        val hiddenRating = mapper.showDetail(sampleShowDetail(), showRatingText = false)
        assertTrue(
            hiddenRating.metadata.none {
                it.label == context.getString(R.string.detail_contentRating)
            }
        )
        assertEquals(
            "2020, 45 min",
            DetailLayoutMetrics.heroMetadataLine(
                rows = hiddenRating.metadata,
                showRatingText = false,
                separator = context.getString(R.string.common_listSeparator)
            )
        )
    }

    @Test
    fun `season detail maps parent show identity season metadata and artwork`() {
        val mapped = mapper.seasonDetail(
            sampleSeasonDetail().let { detail ->
                detail.copy(
                    season = detail.season.copy(
                        overview = "The season arc.",
                        year = 2020,
                        posterUrl = " /season-poster.webp ",
                        backdropUrl = "/season-backdrop.webp"
                    )
                )
            }
        )
        assertEquals("The Show", mapped.showTitle)
        assertEquals(1L, mapped.seasonNumber)
        assertEquals(2020L, mapped.year)
        assertEquals("The season arc.", mapped.overview)
        assertEquals("/season-poster.webp", mapped.posterPath)
        assertEquals("/season-backdrop.webp", mapped.backdropPath)
        assertTrue(mapped.hasArtwork)
    }

    @Test
    fun `episode maps artwork metadata and overview without inventing unavailable fields`() {
        val episode = mapper.episode(
            sampleEpisode("ep-1", 1, "Pilot").copy(
                overview = "A first transmission.",
                year = 2021,
                posterUrl = " /episode-poster.webp ",
                backdropUrl = " /episode-backdrop.webp "
            )
        )
        assertEquals("Pilot", episode.title)
        assertEquals("A first transmission.", episode.subtitle)
        assertEquals(1L, episode.episodeNumber)
        assertEquals(listOf("2021"), episode.metadata)
        assertTrue(episode.hasArtwork)
        assertEquals("/episode-poster.webp", episode.posterPath)
        assertEquals("/episode-backdrop.webp", episode.backdropPath)
        assertEquals("/episode-backdrop.webp", episode.artworkPath)

        val bare = mapper.episode(
            sampleEpisode("ep-2", 2).copy(
                title = null,
                year = null,
                posterUrl = null,
                backdropUrl = null
            )
        )
        assertEquals(context.getString(R.string.detail_episodeNumber, 2L), bare.title)
        assertFalse(bare.hasArtwork)
        assertNull(bare.artworkPath)
        assertTrue(bare.metadata.isEmpty())
    }
}
