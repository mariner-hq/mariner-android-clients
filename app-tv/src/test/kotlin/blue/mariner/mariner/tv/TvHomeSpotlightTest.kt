package blue.mariner.mariner.tv

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.HomeResponse
import blue.mariner.mariner.core.api.LibraryEntry
import blue.mariner.mariner.core.api.MediaItem
import blue.mariner.mariner.tv.discovery.TvDiscoveryMapper
import blue.mariner.mariner.tv.discovery.TvEntryKind
import blue.mariner.mariner.tv.home.TvHomeMapper
import blue.mariner.mariner.tv.home.TvHomeSpotlightSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TvHomeSpotlightTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val mapper = TvHomeMapper(context, TvDiscoveryMapper(context))

    private fun item(
        id: String,
        title: String,
        position: Double? = null,
        duration: Double? = null,
        missing: Boolean = false,
        album: String? = null
    ) = MediaItem(
        id = id,
        title = title,
        positionSeconds = position,
        durationSeconds = duration,
        missingSince = if (missing) 1_700_000_000L else null,
        albumId = album
    )

    @Test
    fun `selects playable continue watching with progress and removes promoted card`() {
        val response = HomeResponse(
            featured = listOf(sampleTvShowEntry()),
            continueWatching = listOf(
                item("no-progress", "No Progress"),
                item("missing", "Missing", position = 20.0, duration = 100.0, missing = true),
                item("album", "Album Track", position = 20.0, duration = 100.0, album = "album-1"),
                item(
                    id = "resume",
                    title = "Continue Movie",
                    position = 30.0,
                    duration = 100.0
                ).copy(backdropUrl = "/backdrop.webp")
            ),
            upNext = listOf(item("next", "Next Episode"))
        )

        val content = mapper.map(response)
        val spotlight = content.spotlight
        assertEquals("resume", spotlight?.id)
        assertEquals("Continue Movie", spotlight?.title)
        assertEquals(TvHomeSpotlightSource.ContinueWatching, spotlight?.source)
        assertEquals(TvEntryKind.Item, spotlight?.kind)
        assertEquals(0.3f, spotlight?.progress ?: 0f, 0.0001f)
        assertEquals(2, spotlight?.remainingMinutes)
        assertEquals("/backdrop.webp", spotlight?.artworkPath)
        assertTrue(spotlight?.playable == true)
        assertTrue(content.rows.none { row -> row.cards.any { it.id == "resume" } })
        assertTrue(content.rows.first { it.key == "up-next" }.cards.any { it.id == "next" })
        assertTrue(content.rows.first { it.key == "featured" }.cards.any { it.id == "show-1" })
    }

    @Test
    fun `uses double position seconds for remaining minutes around exact boundaries`() {
        val exact = mapper.map(
            HomeResponse(
                continueWatching = listOf(
                    item("exact", "Exact", position = 420.0, duration = 600.0)
                )
            )
        ).spotlight
        assertEquals(0.7f, exact?.progress ?: 0f, 0.0001f)
        assertEquals(3, exact?.remainingMinutes)

        val below = mapper.map(
            HomeResponse(
                continueWatching = listOf(
                    item("below", "Below", position = 420.001, duration = 600.0)
                )
            )
        ).spotlight
        assertEquals(3, below?.remainingMinutes)

        val above = mapper.map(
            HomeResponse(
                continueWatching = listOf(
                    item("above", "Above", position = 419.999, duration = 600.0)
                )
            )
        ).spotlight
        assertEquals(4, above?.remainingMinutes)

        val featured = mapper.map(
            HomeResponse(
                featured = listOf(
                    LibraryEntry(
                        kind = "movie",
                        item = MediaItem(
                            id = "featured-exact",
                            title = "Featured Exact",
                            positionSeconds = 420.0,
                            durationSeconds = 600.0
                        )
                    )
                )
            )
        ).spotlight
        assertEquals("featured-exact", featured?.id)
        assertEquals(3, featured?.remainingMinutes)
    }

    @Test
    fun `zero complete unknown and invalid positions are not resumed`() {
        val cases = listOf(
            item("zero", "Zero", position = 0.0, duration = 600.0),
            item("complete", "Complete", position = 600.0, duration = 600.0),
            item("over", "Over", position = 700.0, duration = 600.0),
            item("no-position", "No Position", duration = 600.0),
            item("negative", "Negative", position = -5.0, duration = 600.0),
            item("nan", "NaN", position = Double.NaN, duration = 600.0),
            item("infinite", "Infinite", position = Double.POSITIVE_INFINITY, duration = 600.0),
            item("zero-duration", "Zero Duration", position = 10.0, duration = 0.0),
            item("nan-duration", "NaN Duration", position = 10.0, duration = Double.NaN)
        )
        cases.forEach { bad ->
            val mapped = mapper.map(
                HomeResponse(
                    continueWatching = listOf(bad),
                    upNext = listOf(item("next", "Next"))
                )
            )
            val spotlight = mapped.spotlight
            assertEquals("next", spotlight?.id)
            assertEquals(TvHomeSpotlightSource.UpNext, spotlight?.source)
            assertNull(spotlight?.progress)
            assertNull(spotlight?.remainingMinutes)
        }
        cases.forEach { bad ->
            val onlyBad = mapper.map(HomeResponse(continueWatching = listOf(bad)))
            assertNull(onlyBad.spotlight)
        }
    }

    @Test
    fun `mapper clamps complete progress and preserves unknown progress`() {
        val mapped = mapper.map(
            HomeResponse(
                continueWatching = listOf(
                    item("zero", "Zero", position = 0.0, duration = 600.0),
                    item("complete", "Complete", position = 600.0, duration = 600.0),
                    item("over", "Over", position = 700.0, duration = 600.0),
                    item("no-position", "No Position", duration = 600.0),
                    item("negative", "Negative", position = -5.0, duration = 600.0),
                    item("zero-duration", "Zero Duration", position = 10.0, duration = 0.0)
                )
            )
        )
        assertNull(mapped.spotlight)
        val cards = mapped.rows
            .first { it.key == "continue" }
            .cards
            .associateBy { it.id }
        assertEquals(0f, cards.getValue("zero").progress)
        assertEquals(1f, cards.getValue("complete").progress)
        assertEquals(1f, cards.getValue("over").progress)
        assertNull(cards.getValue("no-position").progress)
        assertNull(cards.getValue("negative").progress)
        assertNull(cards.getValue("zero-duration").progress)
    }

    @Test
    fun `falls back to up next then eligible featured show or movie`() {
        val upNext = mapper.map(
            HomeResponse(
                upNext = listOf(
                    item("missing-next", "Missing", missing = true),
                    item("next", "Next")
                ),
                featured = listOf(sampleTvShowEntry())
            )
        )
        assertEquals("next", upNext.spotlight?.id)
        assertEquals(TvHomeSpotlightSource.UpNext, upNext.spotlight?.source)
        assertTrue(upNext.spotlight?.playable == true)
        assertTrue(upNext.rows.none { row -> row.cards.any { it.id == "next" } })

        val showOnly = mapper.map(
            HomeResponse(featured = listOf(sampleTvShowEntry()))
        )
        val show = showOnly.spotlight
        assertEquals("show-1", show?.id)
        assertEquals(TvEntryKind.Show, show?.kind)
        assertEquals(TvHomeSpotlightSource.Featured, show?.source)
        assertFalse(show?.playable == true)
        assertEquals("2020, Episodes: 8", show?.metadata)
        assertTrue(showOnly.rows.none { row -> row.cards.any { it.id == "show-1" } })

        val arrivalEntry = LibraryEntry(
            kind = "movie",
            item = MediaItem(
                id = "movie-1",
                title = "Arrival",
                year = 2016,
                backdropUrl = "/arrival-backdrop.webp"
            )
        )
        val mixedFeatured = mapper.map(
            HomeResponse(featured = listOf(sampleTvShowEntry(), arrivalEntry))
        )
        assertEquals("show-1", mixedFeatured.spotlight?.id)

        val movie = mapper.map(
            HomeResponse(
                featured = listOf(
                    LibraryEntry(
                        kind = "movie",
                        item = MediaItem(id = "missing-movie", title = "Missing", missingSince = 1L)
                    ),
                    arrivalEntry
                )
            )
        )
        assertEquals("movie-1", movie.spotlight?.id)
        assertEquals(TvEntryKind.Item, movie.spotlight?.kind)
        assertEquals("2016", movie.spotlight?.metadata)
        assertTrue(movie.spotlight?.playable == true)
        assertTrue(movie.rows.none { row -> row.cards.any { it.id == "movie-1" } })
    }

    @Test
    fun `spotlight only content is not empty and missing eligibility omits hero`() {
        val onlyHero = mapper.map(
            HomeResponse(
                continueWatching = listOf(
                    item("resume", "Resume", position = 30.0, duration = 100.0)
                )
            )
        )
        assertNull(onlyHero.rows.firstOrNull())
        assertFalse(onlyHero.isEmpty)
        assertTrue(onlyHero.rows.isEmpty())

        val none = mapper.map(
            HomeResponse(
                favorites = listOf(MediaItem(id = "fav", title = "Favorite")),
                featured = listOf(
                    LibraryEntry(
                        kind = "movie",
                        item = MediaItem(id = "bad", title = "Missing", missingSince = 1L)
                    )
                )
            )
        )
        assertNull(none.spotlight)
        assertTrue(none.rows.isNotEmpty())
    }
}
