package blue.mariner.mariner.tv.home

import blue.mariner.mariner.tv.discovery.TvEntryKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvHomeFocusModelTest {
    private fun card(id: String) = TvHomeCardUi(
        id = id,
        title = id,
        kind = TvEntryKind.Item
    )

    private fun shelf(index: Int, count: Int = 3) = TvHomeRowUi(
        key = "shelf-$index",
        title = "Shelf $index",
        cards = (1..count).map { card("shelf-$index-$it") }
    )

    private fun spotlight(playable: Boolean = true) = TvHomeSpotlightUi(
        id = "hero",
        title = "Hero",
        kind = if (playable) TvEntryKind.Item else TvEntryKind.Show,
        source = TvHomeSpotlightSource.ContinueWatching,
        playable = playable
    )

    private fun cardTarget(shelf: Int, item: Int = 1) =
        TvHomeFocusTarget.Card("shelf-$shelf", "shelf-$shelf-$item")

    @Test
    fun `only live shelf focus subdues the spotlight and neighboring artwork`() {
        val first = cardTarget(1)
        val second = cardTarget(1, 2)
        val state = TvHomeFocusState(saved = first)
        assertFalse(state.cardFocused)
        state.gained(first)
        assertTrue(state.cardFocused)
        state.gained(second)
        state.lost(first)
        assertTrue(state.cardFocused)
        state.lost(second)
        assertFalse(state.cardFocused)
        state.gained(TvHomeFocusTarget.SpotlightPrimary)
        assertFalse(state.cardFocused)
    }

    @Test
    fun `only the live card finishing its image can refresh the stage`() {
        val state = TvHomeFocusState()
        val first = cardTarget(1)
        val second = cardTarget(1, 2)
        state.gained(first)
        state.gained(second)
        state.onPlaceholderRemoved(first)
        assertEquals(0, state.previewRevision)
        state.onPlaceholderRemoved(second)
        assertEquals(1, state.previewRevision)
        state.lost(second)
        state.onPlaceholderRemoved(second)
        assertEquals(1, state.previewRevision)
    }

    @Test
    fun `default focus prefers playable hero then details then first card`() {
        val shelves = buildTvHomeShelves(listOf(shelf(1), shelf(2)))
        assertEquals(
            TvHomeFocusTarget.SpotlightPrimary,
            defaultTvHomeFocusTarget(shelves, spotlight(playable = true))
        )
        assertEquals(
            TvHomeFocusTarget.SpotlightDetails,
            defaultTvHomeFocusTarget(shelves, spotlight(playable = false))
        )
        assertEquals(
            cardTarget(1),
            defaultTvHomeFocusTarget(shelves, spotlight = null)
        )
        assertEquals(
            TvHomeFocusTarget.SpotlightDetails,
            defaultTvHomeFocusTarget(emptyList(), spotlight(playable = false))
        )
        assertNull(defaultTvHomeFocusTarget(emptyList(), spotlight = null))
    }

    @Test
    fun `dpad mirrors hero actions and crosses between hero and shelf`() {
        val shelves = buildTvHomeShelves(listOf(shelf(1), shelf(2)))
        val playable = spotlight(playable = true)

        assertEquals(
            TvHomeFocusTarget.SpotlightDetails,
            tvHomeDirectionTarget(
                shelves,
                playable,
                TvHomeFocusTarget.SpotlightPrimary,
                TvHomeDirection.Right,
                isRtl = false
            )
        )
        assertEquals(
            TvHomeFocusTarget.SpotlightPrimary,
            tvHomeDirectionTarget(
                shelves,
                playable,
                TvHomeFocusTarget.SpotlightDetails,
                TvHomeDirection.Right,
                isRtl = true
            )
        )
        assertNull(
            tvHomeDirectionTarget(
                shelves,
                playable,
                TvHomeFocusTarget.SpotlightPrimary,
                TvHomeDirection.Left,
                isRtl = false
            )
        )
        assertEquals(
            cardTarget(1),
            tvHomeDirectionTarget(
                shelves,
                playable,
                TvHomeFocusTarget.SpotlightPrimary,
                TvHomeDirection.Down,
                isRtl = false
            )
        )
        assertEquals(
            TvHomeFocusTarget.SpotlightPrimary,
            tvHomeDirectionTarget(
                shelves,
                playable,
                cardTarget(1),
                TvHomeDirection.Up,
                isRtl = false
            )
        )
        assertEquals(
            cardTarget(2),
            tvHomeDirectionTarget(
                shelves,
                playable,
                cardTarget(1),
                TvHomeDirection.Down,
                isRtl = false
            )
        )
        assertNull(
            tvHomeDirectionTarget(
                shelves,
                spotlight = null,
                current = cardTarget(1),
                direction = TvHomeDirection.Up,
                isRtl = false
            )
        )
    }

    @Test
    fun `dpad mirrors shelf traversal and respects spotlight details only`() {
        val shelves = buildTvHomeShelves(listOf(shelf(1), shelf(2)))
        val detailsOnly = spotlight(playable = false)
        assertEquals(
            cardTarget(1, 2),
            tvHomeDirectionTarget(
                shelves,
                detailsOnly,
                cardTarget(1, 1),
                TvHomeDirection.Right,
                isRtl = false
            )
        )
        assertNull(
            tvHomeDirectionTarget(
                shelves,
                detailsOnly,
                cardTarget(1, 1),
                TvHomeDirection.Right,
                isRtl = true
            )
        )
        assertEquals(
            TvHomeFocusTarget.SpotlightDetails,
            tvHomeDirectionTarget(
                shelves,
                detailsOnly,
                cardTarget(1, 2),
                TvHomeDirection.Up,
                isRtl = false
            )
        )
        assertEquals(
            cardTarget(2, 3),
            tvHomeDirectionTarget(
                shelves,
                detailsOnly,
                cardTarget(1, 3),
                TvHomeDirection.Down,
                isRtl = false
            )
        )
    }

    @Test
    fun `fallback restores identity after hero or card removal`() {
        val shelves = buildTvHomeShelves(listOf(shelf(1), shelf(2)))
        assertEquals(
            TvHomeFocusTarget.SpotlightPrimary,
            fallbackTvHomeFocusTarget(
                shelves,
                spotlight(playable = true),
                TvHomeFocusTarget.SpotlightPrimary
            )
        )
        assertEquals(
            TvHomeFocusTarget.SpotlightDetails,
            fallbackTvHomeFocusTarget(
                shelves,
                spotlight(playable = false),
                TvHomeFocusTarget.SpotlightPrimary
            )
        )
        assertEquals(
            cardTarget(1, 1),
            fallbackTvHomeFocusTarget(
                shelves,
                spotlight = null,
                previous = cardTarget(1, 3).copy(cardKey = "gone")
            )
        )
        val moved = buildTvHomeShelves(
            listOf(
                TvHomeRowUi("shelf-1", "Shelf 1", listOf(card("other"))),
                TvHomeRowUi("shelf-2", "Shelf 2", listOf(card("shelf-1-2")))
            )
        )
        assertEquals(
            TvHomeFocusTarget.Card("shelf-2", "shelf-1-2"),
            fallbackTvHomeFocusTarget(
                moved,
                spotlight = null,
                previous = TvHomeFocusTarget.Card("shelf-gone", "shelf-1-2")
            )
        )
        assertEquals(
            TvHomeFocusTarget.SpotlightDetails,
            fallbackTvHomeFocusTarget(
                emptyList(),
                spotlight(playable = false),
                cardTarget(1)
            )
        )
    }

    @Test
    fun `duplicate shelf and card keys are disambiguated for focus identity`() {
        val shelves = buildTvHomeShelves(
            listOf(
                TvHomeRowUi(
                    key = "row",
                    title = "Row",
                    cards = listOf(card("dup"), card("dup"), card("dup#2"))
                ),
                TvHomeRowUi(key = "row", title = "Second", cards = listOf(card("other")))
            )
        )
        assertEquals(listOf("row", "row#2"), shelves.map { it.key })
        assertEquals(listOf("dup", "dup#3", "dup#2"), shelves.first().cards.map { it.key })
    }
}
