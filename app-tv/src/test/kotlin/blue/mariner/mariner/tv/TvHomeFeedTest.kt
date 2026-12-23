package blue.mariner.mariner.tv

import blue.mariner.mariner.tv.discovery.TvEntryKind
import blue.mariner.mariner.tv.home.TvHomeCardUi
import blue.mariner.mariner.tv.home.TvHomeRowUi
import blue.mariner.mariner.tv.home.buildTvHomeShelves
import org.junit.Assert.assertEquals
import org.junit.Test

class TvHomeFeedTest {
    private fun card(id: String) = TvHomeCardUi(
        id = id,
        title = id,
        kind = TvEntryKind.Item
    )

    @Test
    fun `duplicate row and card keys never rename real suffixed ids`() {
        val shelves = buildTvHomeShelves(
            listOf(
                TvHomeRowUi(
                    key = "row",
                    title = "Row",
                    cards = listOf(
                        card("a"),
                        card("a"),
                        card("a#2"),
                        card("a")
                    )
                ),
                TvHomeRowUi(
                    key = "row",
                    title = "Duplicate row",
                    cards = listOf(card("b"))
                ),
                TvHomeRowUi(
                    key = "row#2",
                    title = "Real suffixed row",
                    cards = listOf(card("c"))
                ),
                TvHomeRowUi(key = "empty", title = "Empty", cards = emptyList())
            )
        )

        assertEquals(listOf("row", "row#3", "row#2"), shelves.map { it.key })
        assertEquals(
            listOf("a", "a#3", "a#2", "a#4"),
            shelves.first().cards.map { it.key }
        )
    }

    @Test
    fun `many duplicate keys stay unique without reusing suffixes`() {
        val rows = List(200) { index ->
            TvHomeRowUi(
                key = "dup",
                title = "Row $index",
                cards = listOf(card("card"), card("card"), card("card#2"))
            )
        }

        val shelves = buildTvHomeShelves(rows)
        val shelfKeys = shelves.map { it.key }
        assertEquals(200, shelfKeys.toSet().size)
        assertEquals("dup", shelfKeys.first())
        assertEquals("dup#200", shelfKeys.last())
        shelves.forEach { shelf ->
            assertEquals(listOf("card", "card#3", "card#2"), shelf.cards.map { it.key })
        }
    }
}
