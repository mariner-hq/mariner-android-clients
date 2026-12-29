package blue.mariner.mariner.discovery

import org.junit.Assert.assertEquals
import org.junit.Test

class StableDetailKeysTest {
    @Test
    fun `keys follow identity across insertions instead of absolute position`() {
        val before = stableKeyedItems(prefix = "episode", items = listOf("b", "a")) { it }
        val after = stableKeyedItems(
            prefix = "episode",
            items = listOf("new", "b", "a")
        ) { it }

        assertEquals(listOf("episode-b#1", "episode-a#1"), before.map { it.key })
        assertEquals("episode-new#1", after[0].key)
        assertEquals(before[0].key, after[1].key)
        assertEquals(before[1].key, after[2].key)
    }

    @Test
    fun `reordered insertion keeps existing keys when the list shifts`() {
        val before = stableKeyedItems(
            prefix = "episode",
            items = listOf("a", "b", "a", "c")
        ) { it }
        val inserted = stableKeyedItems(
            prefix = "episode",
            items = listOf("new", "a", "b", "a", "c")
        ) { it }
        val reordered = stableKeyedItems(
            prefix = "episode",
            items = listOf("c", "a", "b", "a")
        ) { it }

        assertEquals(
            listOf("episode-a#1", "episode-b#1", "episode-a#2", "episode-c#1"),
            before.map { it.key }
        )
        assertEquals("episode-new#1", inserted[0].key)
        assertEquals(before.map { it.key }, inserted.drop(1).map { it.key })
        assertEquals(
            listOf("episode-c#1", "episode-a#1", "episode-b#1", "episode-a#2"),
            reordered.map { it.key }
        )
        assertEquals(reordered.size, reordered.map { it.key }.toSet().size)
    }

    @Test
    fun `every occurrence receives an explicit suffix including the first`() {
        val keyed = stableKeyedItems(
            prefix = "season",
            items = listOf("a", "b", "a", "a", "b")
        ) { it }

        assertEquals(
            listOf(
                "season-a#1",
                "season-b#1",
                "season-a#2",
                "season-a#3",
                "season-b#2"
            ),
            keyed.map { it.key }
        )
        assertEquals(keyed.size, keyed.map { it.key }.toSet().size)
    }

    @Test
    fun `delimiter-bearing ids never collide`() {
        val ids = listOf("a", "a", "a#2", "a#2#1", "a#", "a-2")
        val keyed = stableKeyedItems(prefix = "season", items = ids) { it }

        assertEquals(
            listOf(
                "season-a#1",
                "season-a#2",
                "season-a#2#1",
                "season-a#2#1#1",
                "season-a##1",
                "season-a-2#1"
            ),
            keyed.map { it.key }
        )
        assertEquals(ids.size, keyed.map { it.key }.toSet().size)
    }

    @Test
    fun `season rows group stable keys and keep duplicates unique in one pass`() {
        val seasons = listOf(
            SeasonUi(id = "season-1", title = "First"),
            SeasonUi(id = "season-2", title = "Second"),
            SeasonUi(id = "season-1", title = "Duplicate")
        )

        val singleColumn = seasonRows(seasons, columns = 1)
        val twoColumns = seasonRows(seasons, columns = 2)

        assertEquals(3, singleColumn.size)
        assertEquals(
            listOf("season-season-1#1", "season-season-2#1", "season-season-1#2"),
            singleColumn.flatMap { row -> row.items.map { it.key } }
        )
        assertEquals(
            listOf("season-season-1#1", "season-season-2#1"),
            twoColumns.flatMap { row -> row.items.map { it.key } }.take(2)
        )
        assertEquals(2, twoColumns.size)
        assertEquals(2, twoColumns.first().items.size)
        assertEquals(twoColumns.size, twoColumns.map { it.key }.toSet().size)

        val large = List(2_000) { index ->
            SeasonUi(id = "season-${index % 40}", title = "Season $index")
        }
        val largeRows = seasonRows(large, columns = 2)
        assertEquals(1_000, largeRows.size)
        assertEquals(
            large.size,
            largeRows.flatMap { row -> row.items.map { it.key } }.toSet().size
        )
    }
}
