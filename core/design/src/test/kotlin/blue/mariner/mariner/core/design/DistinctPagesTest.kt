package blue.mariner.mariner.core.design

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

class DistinctPagesTest {
    @Test
    fun `overlapping pages index each incoming row once and retain the first version`() {
        var reads = 0
        val pages = DistinctPages<Pair<Int, String>> {
            reads++
            it.first.toString()
        }
        var rows = emptyList<Pair<Int, String>>()
        repeat(500) { page ->
            rows = pages.append(rows, (0..20).map { page * 20 + it to "page$page" })
        }
        assertEquals(10_500, reads)
        assertEquals(10_001, rows.size)
        assertEquals(20 to "page0", rows[20])
        assertEquals(10_000 to "page499", rows.last())
        assertSame(rows, pages.append(rows, listOf(20 to "new")))
    }

    @Test
    fun `published snapshots cannot see later additions and can branch after a retry`() {
        val pages = DistinctPages<String> { it }
        val first = pages.append(emptyList(), listOf("a", "a", "b"))
        val second = pages.append(first, listOf("b", "c"))
        assertThrows(IndexOutOfBoundsException::class.java) { first[2] }
        val retried = pages.append(first, listOf("d"))
        assertEquals(listOf("a", "b"), first)
        assertEquals(listOf("a", "b", "c"), second)
        assertEquals(listOf("a", "b", "d"), retried)
        assertEquals(listOf("a", "c", "b"), pages.append(second - "b", listOf("b")))
    }
}
