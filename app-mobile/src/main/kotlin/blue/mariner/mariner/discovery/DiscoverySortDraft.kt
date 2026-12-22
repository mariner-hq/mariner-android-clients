package blue.mariner.mariner.discovery

import blue.mariner.mariner.smartplaylists.SmartPlaylistSortDirection
import blue.mariner.mariner.smartplaylists.SmartPlaylistSortField
import blue.mariner.mariner.smartplaylists.SmartPlaylistSortRow

/**
 * Immutable ordered multi-key sort draft over the verified server sort
 * vocabulary. Duplicate fields are rejected, unfamiliar future tokens stay
 * verbatim in their original position, and the default sort is always the
 * screen's reset target.
 */
data class DiscoverySortDraft(
    val rows: List<SmartPlaylistSortRow>,
    val defaultToken: String = TITLE_ASC
) {
    val tokens: List<String>
        get() = rows.map(SmartPlaylistSortRow::token).filter { it.isNotEmpty() }

    val primary: SmartPlaylistSortRow
        get() = rows.firstOrNull() ?: defaultRow(defaultToken)

    val canAddTiebreaker: Boolean
        get() = usedFields().size < SmartPlaylistSortField.entries.size

    fun canRemove(index: Int): Boolean = rows.size > 1 && rows.indices.contains(index)

    fun availableFields(index: Int): List<SmartPlaylistSortField> {
        if (!rows.indices.contains(index)) return SmartPlaylistSortField.entries
        val current = rows[index].field
        val usedElsewhere = rows.mapIndexedNotNull { otherIndex, row ->
            if (otherIndex == index) null else row.field
        }.toSet()
        return SmartPlaylistSortField.entries.filter { field ->
            field == current || !usedElsewhere.contains(field)
        }
    }

    fun setField(index: Int, field: SmartPlaylistSortField): DiscoverySortDraft {
        if (!rows.indices.contains(index)) return this
        val row = rows[index]
        if (row.isUnfamiliar || !availableFields(index).contains(field)) return this
        if (row.field == field) return this
        val updated = rows.toMutableList()
        updated[index] = row.copy(field = field, originalToken = null)
        return copy(rows = updated)
    }

    fun setDirection(index: Int, direction: SmartPlaylistSortDirection): DiscoverySortDraft {
        if (!rows.indices.contains(index)) return this
        val row = rows[index]
        if (row.isUnfamiliar || row.direction == direction) return this
        val updated = rows.toMutableList()
        updated[index] = row.copy(direction = direction, originalToken = null)
        return copy(rows = updated)
    }

    fun toggleDirection(index: Int): DiscoverySortDraft {
        if (!rows.indices.contains(index)) return this
        val row = rows[index]
        if (row.isUnfamiliar) return this
        return setDirection(index, row.direction.flipped)
    }

    fun addTiebreaker(): DiscoverySortDraft {
        if (!canAddTiebreaker) return this
        val used = usedFields()
        val field = if (!used.contains(SmartPlaylistSortField.Year)) {
            SmartPlaylistSortField.Year
        } else {
            SmartPlaylistSortField.entries.firstOrNull { !used.contains(it) } ?: return this
        }
        val row = SmartPlaylistSortRow(
            field = field,
            direction = SmartPlaylistSortDirection.Desc
        )
        return copy(rows = rows + row)
    }

    fun remove(index: Int): DiscoverySortDraft {
        if (!canRemove(index)) return this
        val updated = rows.toMutableList()
        updated.removeAt(index)
        return copy(rows = updated)
    }

    fun reset(): DiscoverySortDraft = fromTokens(emptyList(), defaultToken)

    /** Canonicalizes the draft while keeping every ordered token and default. */
    fun normalized(): DiscoverySortDraft {
        val parsed = rows.mapNotNull { row -> SmartPlaylistSortRow.parse(row.token) }
            .distinctBy { row -> row.field?.name ?: "opaque:${row.token}" }
        return copy(rows = parsed.ifEmpty { listOf(defaultRow(defaultToken)) })
    }

    private fun usedFields(): Set<SmartPlaylistSortField> = rows.mapNotNull { it.field }.toSet()

    companion object {
        const val TITLE_ASC = "title_asc"
        const val ADDED_DESC = "added_desc"

        fun titleAsc(): DiscoverySortDraft = fromTokens(emptyList(), TITLE_ASC)

        fun addedDesc(): DiscoverySortDraft = fromTokens(emptyList(), ADDED_DESC)

        fun fromTokens(tokens: List<String>, defaultToken: String = TITLE_ASC): DiscoverySortDraft {
            val parsed = tokens
                .mapNotNull(SmartPlaylistSortRow::parse)
                .distinctBy { row -> row.field?.name ?: "opaque:${row.token}" }
                .mapIndexed { index, row ->
                    if (row.field == null) {
                        row
                    } else {
                        row.copy(id = "sort-$index")
                    }
                }
            val rows = parsed.ifEmpty { listOf(defaultRow(defaultToken)) }
            return DiscoverySortDraft(rows = rows, defaultToken = defaultToken)
        }

        private fun defaultRow(token: String): SmartPlaylistSortRow {
            val parsed = SmartPlaylistSortRow.parse(token)
                ?: SmartPlaylistSortRow(
                    field = SmartPlaylistSortField.Title,
                    direction = SmartPlaylistSortDirection.Asc,
                    originalToken = token
                )
            return parsed.copy(id = "sort-default")
        }
    }
}
