package blue.mariner.mariner.core.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ListingPageTest {
    @Test
    fun `only cursor-capable routes continue beyond total and empty pages always stop`() {
        val response = PaginatedLibraryEntries(
            items = listOf(LibraryEntry(kind = "item")),
            total = 21,
            nextCursor = " next "
        )
        val browse = response.browsePage(20)
        assertEquals(21L, browse.nextOffset)
        assertEquals("next", browse.nextCursor)
        assertTrue(browse.hasMore)
        assertFalse(response.offsetPage(20).hasMore)
        assertFalse(response.copy(items = emptyList()).browsePage(20).hasMore)
        assertFalse(response.copy(nextCursor = " ").browsePage(20).hasMore)
    }

    @Test
    fun `wire offset and duplicate rows advance paging without overflowing narrow UI offsets`() {
        val entry = LibraryEntry(kind = "item")
        val page = PaginatedLibraryEntries(
            items = listOf(entry, entry),
            offset = Int.MAX_VALUE.toLong(),
            total = Int.MAX_VALUE + 2L
        ).browsePage(10)
        assertEquals(Int.MAX_VALUE + 2L, page.nextOffset)
        assertEquals(Int.MAX_VALUE, page.nextOffsetInt)
        assertFalse(page.hasMore)
    }

    @Test
    fun `episode count and server window are distinct and never use browse cursors`() {
        val page = PaginatedMediaItems(
            items = listOf(MediaItem(id = "episode")),
            total = 40,
            limit = 20,
            nextCursor = "ignored"
        )
        assertEquals(21, page.offsetPage(20).nextOffsetInt)
        assertTrue(page.offsetPage(20).hasMore)
        assertEquals(40, page.windowPage(20).nextOffsetInt)
        assertFalse(page.windowPage(20).hasMore)
        assertEquals(21, page.copy(limit = 0).windowPage(20).nextOffsetInt)
        assertFalse(page.copy(limit = Long.MAX_VALUE).windowPage(20).hasMore)
    }

    @Test
    fun `a people-only search page uses the window but never counts people as media`() {
        val people = listOf(PersonResponse(id = "p", name = "Alex"))
        val result = SearchResponse(people = people, total = 100, limit = 20)
        assertTrue(result.searchPage(20).hasMore)
        assertEquals(40, result.searchPage(20).nextOffsetInt)
        assertEquals(20, result.copy(limit = 0).searchPage(20).nextOffsetInt)
        assertFalse(result.copy(people = emptyList()).searchPage(20).hasMore)
        assertEquals(21, PaginatedPeopleResponse(people = people).windowPage(20).nextOffsetInt)
    }
}
