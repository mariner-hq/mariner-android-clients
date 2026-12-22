package blue.mariner.mariner.discovery

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.GenreResponse
import blue.mariner.mariner.core.api.PersonResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DiscoveryBreadthMapperTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val contentMapper = DiscoveryContentMapper(context)
    private val genreLabels = GenreLabels(context)
    private val mapper = DiscoveryBreadthMapper(context, contentMapper, genreLabels)

    @Test
    fun `maps collection and genre into localized UI models`() {
        val collection = mapper.collection(
            sampleCollection(name = "Weekend", itemCount = 3, containsTarget = true)
        )
        assertEquals("Weekend", collection.name)
        assertEquals(3, collection.itemCount)
        assertEquals(true, collection.containsTarget)
        assertEquals(context.getString(R.string.common_itemCount, 3L), collection.itemCountLabel)

        val genre = mapper.genre(
            sampleGenre(key = "science_fiction", name = "Sci-Fi", itemCount = 4)
        )
        assertEquals(context.getString(R.string.genres_scienceFiction), genre.label)
        assertEquals(4, genre.itemCount)
        assertEquals(context.getString(R.string.genres_itemCount, 4L), genre.itemCountLabel)
        assertFalse(genre.hasArtwork)

        val unknown = mapper.genre(
            GenreResponse(
                id = "g2",
                key = "open_holiday_movies",
                name = "Holiday Movies",
                itemCount = 1,
                imageUrl = "https://example.com/genre.jpg",
                createdAt = 1,
                updatedAt = 2
            )
        )
        assertEquals("Open Holiday Movies", unknown.label)
        assertTrue(unknown.hasArtwork)
    }

    @Test
    fun `maps people with initials and localized credit counts`() {
        val person = mapper.person(samplePerson(name = "Jane Doe", creditCount = 5))
        assertEquals("Jane Doe", person.name)
        assertEquals("JD", person.initials)
        assertEquals(5, person.creditCount)
        assertEquals(context.getString(R.string.people_creditCount, 5L), person.creditCountLabel)

        val single = mapper.person(PersonResponse(id = "p2", name = "Cher", creditCount = 0))
        assertEquals("C", single.initials)
        assertEquals(context.getString(R.string.people_creditCount, 0L), single.creditCountLabel)

        val blank = mapper.person(PersonResponse(id = "p3", name = "   ", creditCount = 1))
        assertEquals(context.getString(R.string.detail_unknownPerson), blank.name)
        assertTrue(blank.initials.isNotBlank())
    }

    @Test
    fun `maps structured library entries and item favorited flag`() {
        val item = mapper.libraryEntry(sampleMediaEntry(id = "movie-1", title = "Arrival"))
        assertNotNull(item)
        assertEquals(DiscoveryEntryKind.Item, item?.kind)
        assertEquals("movie-1", item?.id)
        assertTrue(item?.hasArtwork == true)

        val show = mapper.libraryEntry(sampleShowEntry(id = "show-1", title = "Show"))
        assertEquals(DiscoveryEntryKind.Show, show?.kind)
        assertEquals("show-1", show?.id)

        assertNull(mapper.libraryEntry(blue.mariner.mariner.core.api.LibraryEntry(kind = "movie")))

        val detail = contentMapper.itemDetail(sampleItemDetail().copy(favorited = true))
        assertTrue(detail.favorited)
        assertFalse(contentMapper.itemDetail(sampleItemDetail()).favorited)
    }
}
