package blue.mariner.mariner.home

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.HomeLibraryRow
import blue.mariner.mariner.core.api.HomeResponse
import blue.mariner.mariner.core.api.LibraryEntry
import blue.mariner.mariner.core.api.MediaItem
import blue.mariner.mariner.core.api.MediaLibrary
import blue.mariner.mariner.core.api.Show
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HomeContentMapperTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val mapper = HomeContentMapper(context)

    @Test
    fun `maps titled and untitled episodes without using raw item ids`() {
        val response = HomeResponse(
            continueWatching = listOf(
                MediaItem(
                    id = "ep-1",
                    title = "Pilot",
                    showTitle = "Mariner Show",
                    seasonNumber = 1,
                    episodeNumber = 2,
                    positionSeconds = 30.0,
                    durationSeconds = 60.0,
                    posterUrl = "https://media.example.com/poster.jpg"
                ),
                MediaItem(
                    id = "ep-2",
                    title = null,
                    showTitle = "Another Show",
                    seasonNumber = 2,
                    episodeNumber = 3,
                    backdropUrl = "https://media.example.com/backdrop.jpg"
                ),
                MediaItem(
                    id = "ep-3",
                    title = "  ",
                    showTitle = null,
                    seasonNumber = 3,
                    posterUrl = "   "
                )
            ),
            upNext = listOf(
                MediaItem(
                    id = "ep-4",
                    title = "Next Episode",
                    showTitle = "Up Next Show",
                    seasonNumber = 4,
                    episodeNumber = 5
                )
            )
        )

        val content = mapper.map(response)
        val (titled, untitled, missingTitle) = content.continueWatching
        assertEquals("Pilot", titled.title)
        assertEquals("Mariner Show", titled.subtitle)
        assertEquals(1, titled.seasonNumber)
        assertEquals(2, titled.episodeNumber)
        assertEquals(0.5f, titled.progress)
        assertTrue(titled.hasArtwork)

        assertEquals("Another Show", untitled.title)
        assertNull(untitled.subtitle)
        assertEquals(2, untitled.seasonNumber)
        assertEquals(3, untitled.episodeNumber)
        assertTrue(untitled.hasArtwork)

        assertEquals(context.getString(R.string.home_unknownTitle), missingTitle.title)
        assertFalse(missingTitle.title.contains("ep-3"))
        assertEquals(3, missingTitle.seasonNumber)
        assertNull(missingTitle.episodeNumber)
        assertFalse(missingTitle.hasArtwork)

        val next = content.upNext.single()
        assertEquals("Next Episode", next.title)
        assertEquals("Up Next Show", next.subtitle)
        assertEquals(4, next.seasonNumber)
        assertEquals(5, next.episodeNumber)
        assertFalse(next.hasArtwork)
    }

    @Test
    fun `party eligibility requires playable video item with id no missing source and no album`() {
        val response = HomeResponse(
            continueWatching = listOf(
                MediaItem(id = "eligible-episode", title = "Episode"),
                MediaItem(id = "missing", title = "Missing", missingSince = 123L),
                MediaItem(id = "music", title = "Song", albumId = "album-1"),
                MediaItem(id = "   ", title = "Blank id")
            ),
            upNext = listOf(MediaItem(id = "up-next", title = "Next")),
            featured = listOf(
                LibraryEntry(
                    kind = "movie",
                    item = MediaItem(id = "featured-movie", title = "Movie")
                ),
                LibraryEntry(
                    kind = "music",
                    item = MediaItem(id = "featured-music", title = "Album Track")
                ),
                LibraryEntry(
                    kind = "tv",
                    show = Show(id = "show-1", title = "Show")
                )
            ),
            recentlyAdded = listOf(
                HomeLibraryRow(
                    library = MediaLibrary(
                        id = "lib-1",
                        name = "Kids",
                        type = "movie",
                        itemCount = 1
                    ),
                    recentlyAdded = listOf(
                        LibraryEntry(
                            kind = "movie",
                            item = MediaItem(id = "recent", title = "Recent")
                        )
                    )
                )
            )
        )

        val content = mapper.map(response)
        assertEquals(
            listOf(true, false, false, false),
            content.continueWatching.map { it.canStartParty }
        )
        assertTrue(content.upNext.single().canStartParty)
        assertEquals(
            listOf(true, false, false),
            content.featured.map { it.canStartParty }
        )
        assertTrue(content.recentlyAdded.single().entries.single().canStartParty)
    }

    @Test
    fun `null and invalid progress and ineligible show or music cards stay explicit`() {
        val response = HomeResponse(
            continueWatching = listOf(
                MediaItem(id = "null-progress", title = "No Progress"),
                MediaItem(
                    id = "zero-duration",
                    title = "Zero Duration",
                    positionSeconds = 10.0,
                    durationSeconds = 0.0
                )
            ),
            upNext = listOf(MediaItem(id = "up-next", title = "Up Next")),
            featured = listOf(
                LibraryEntry(
                    kind = "tv",
                    show = Show(id = "show-1", title = "Show")
                ),
                LibraryEntry(
                    kind = "music",
                    item = MediaItem(id = "music-1", title = "Track")
                ),
                LibraryEntry(
                    kind = "movie",
                    item = MediaItem(id = "album-track", title = "Album", albumId = "album-1")
                )
            ),
            favorites = listOf(
                MediaItem(id = "missing", title = "Missing", missingSince = 10L)
            )
        )
        val content = mapper.map(response)
        assertEquals(listOf(null, null), content.continueWatching.map { it.progress })
        assertEquals(listOf(false, false, false), content.featured.map { it.canStartParty })
        assertEquals(HomeCardDestination.Show, content.featured.first().destination)
        assertTrue(content.upNext.single().canStartParty)
        assertFalse(content.favorites.single().canStartParty)
    }

    @Test
    fun `maps tv entries unknown kinds library types and episode counts`() {
        val response = HomeResponse(
            libraries = listOf(
                MediaLibrary(id = "lib-1", name = "Series", type = "tv", itemCount = 12),
                MediaLibrary(id = "lib-2", name = "Docs", type = "documentary", itemCount = 1)
            ),
            featured = listOf(
                LibraryEntry(
                    kind = "tv",
                    show = Show(
                        id = "show-1",
                        title = "Series Title",
                        year = 2020,
                        posterUrl = "https://media.example.com/show.jpg"
                    ),
                    episodeCount = 12
                ),
                LibraryEntry(
                    kind = "podcast",
                    item = MediaItem(id = "item-1", title = "Podcast Item", year = 2024)
                ),
                LibraryEntry(kind = "unknown", item = null, show = null)
            ),
            recentlyAdded = listOf(
                HomeLibraryRow(
                    library = MediaLibrary(id = "lib-3", name = "  ", type = "mystery"),
                    recentlyAdded = listOf(
                        LibraryEntry(
                            kind = "tv",
                            show = Show(id = "show-2", title = " "),
                            episodeCount = 3
                        )
                    )
                )
            )
        )

        val content = mapper.map(response)
        assertTrue(content.hasLibraries)
        assertEquals(listOf("Series", "Docs"), content.libraries.map { it.name })
        assertEquals(listOf("lib-1", "lib-2"), content.libraries.map { it.id })
        assertEquals(listOf("tv", "documentary"), content.libraries.map { it.type })
        assertEquals(listOf(12, 1), content.libraries.map { it.itemCount })
        assertEquals(
            listOf(
                context.getString(R.string.home_libraryTypeTv),
                context.getString(R.string.home_libraryTypeOther)
            ),
            content.libraries.map { it.typeLabel }
        )
        assertEquals(
            context.getString(R.string.browse_showCount, 12),
            content.libraries[0].itemCountLabel
        )
        assertEquals(
            context.getString(R.string.common_itemCount, 1),
            content.libraries[1].itemCountLabel
        )
        assertFalse(content.isEmpty)
        assertEquals(
            listOf("Series Title", "Podcast Item"),
            content.featured.map { it.title }
        )

        val series = content.featured[0]
        assertEquals("2020", series.subtitle)
        assertEquals(12, series.episodeCount)
        assertTrue(series.hasArtwork)
        assertEquals(HomeCardDestination.Show, series.destination)

        val podcast = content.featured[1]
        assertEquals("Podcast Item", podcast.title)
        assertEquals("2024", podcast.subtitle)
        assertNull(podcast.episodeCount)
        assertFalse(podcast.hasArtwork)
        assertEquals(HomeCardDestination.Item, podcast.destination)

        val row = content.recentlyAdded.single()
        assertEquals(context.getString(R.string.home_unknownTitle), row.title)
        assertFalse(row.title.contains("lib-3"))
        assertEquals(context.getString(R.string.home_libraryTypeOther), row.typeLabel)
        val rowCard = row.entries.single()
        assertEquals(context.getString(R.string.home_unknownTitle), rowCard.title)
        assertFalse(rowCard.title.contains("show-2"))
        assertEquals(3, rowCard.episodeCount)
        assertFalse(rowCard.hasArtwork)
    }

    @Test
    fun `library covers use the first usable artwork in the matching recent row`() {
        val series = MediaLibrary(id = "s", name = "Series", type = " SHOW ", itemCount = 3)
        val movies = MediaLibrary(id = "m", name = "Movies", type = "movie")
        val item = MediaItem(id = "item", posterUrl = "poster")
        val show = Show(id = "show", title = "Series", backdropUrl = "  backdrop  ")
        val mixed = LibraryEntry(kind = " Series ", item = item, show = show)
        val row = HomeLibraryRow(
            library = series,
            recentlyAdded = listOf(
                LibraryEntry(kind = "tv", item = MediaItem(id = "blank", posterUrl = " ")),
                mixed,
                mixed.copy(kind = "movie")
            )
        )
        val content = mapper.map(
            HomeResponse(libraries = listOf(movies, series), recentlyAdded = listOf(row))
        )
        val (movieLibrary, seriesLibrary) = content.libraries
        assertNull(movieLibrary.coverPath)
        assertEquals("backdrop", seriesLibrary.coverPath)
        assertEquals(context.getString(R.string.browse_showCount, 3), seriesLibrary.itemCountLabel)
        assertEquals(context.getString(R.string.home_libraryTypeTv), seriesLibrary.typeLabel)
        val entries = content.recentlyAdded.single().entries
        assertEquals(listOf("blank", "show", "item"), entries.map { it.id })
        assertEquals("poster", entries.last().posterPath)
    }

    @Test
    fun `progress uses only valid playback values and clamps overruns`() {
        val item = MediaItem(id = "one", positionSeconds = 12.0, durationSeconds = 10.0)
        val response = HomeResponse(
            continueWatching = listOf(
                item,
                item.copy(positionSeconds = Double.NaN),
                item.copy(durationSeconds = Double.POSITIVE_INFINITY),
                item.copy(positionSeconds = -1.0)
            )
        )
        val cards = mapper.map(response).continueWatching
        assertEquals(listOf(1f, null, null, null), cards.map { it.progress })
        assertEquals(listOf(12.0, null, 12.0, null), cards.map { it.positionSeconds })
        assertEquals(listOf(10.0, 10.0, null, 10.0), cards.map { it.durationSeconds })
    }

    @Test
    fun `libraries only response maps libraries with empty media content`() {
        val movies = MediaLibrary(
            id = "lib-movies",
            name = "Movies",
            type = "movie",
            itemCount = 28
        )
        val response = HomeResponse(
            libraries = listOf(
                movies,
                MediaLibrary(id = "lib-series", name = "Series", type = "tv", itemCount = 6)
            ),
            recentlyAdded = listOf(
                HomeLibraryRow(library = movies, recentlyAdded = emptyList())
            )
        )

        val content = mapper.map(response)
        assertTrue(content.hasLibraries)
        assertTrue(content.isEmpty)
        assertEquals(listOf("Movies", "Series"), content.libraries.map { it.name })
        assertEquals(listOf(28, 6), content.libraries.map { it.itemCount })
        assertTrue(content.recentlyAdded.isEmpty())
        assertTrue(content.featured.isEmpty())
    }
}
