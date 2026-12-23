package blue.mariner.mariner.tv.home

/** A shelf rendered as one keyed item in the vertical home feed. */
internal data class TvHomeShelf(
    val key: String,
    val row: TvHomeRowUi,
    val cards: List<TvHomeShelfCard>
)

/** One keyed card inside a shelf, disambiguated when a row repeats an item id. */
internal data class TvHomeShelfCard(val key: String, val card: TvHomeCardUi)

/** Stable shelf and item identity used to remember and restore D-pad focus. */
internal data class TvHomeFocusTarget(val shelfKey: String, val cardKey: String)

/** A pending focus move with a monotonically increasing sequence for retries. */
internal data class TvHomeFocusRequest(
    val target: TvHomeFocusTarget,
    val sequence: Long,
    val keepVerticalPosition: Boolean
)

/** Resolved position of a focus target in the current feed. */
internal data class TvHomeTargetLocation(
    val shelfIndex: Int,
    val cardIndex: Int,
    val shelf: TvHomeShelf
)

/** Physical D-pad directions handled inside the home feed. */
internal enum class TvHomeDirection {
    Left,
    Right,
    Up,
    Down
}

internal fun buildTvHomeShelves(rows: List<TvHomeRowUi>): List<TvHomeShelf> {
    val visibleRows = rows.filter { it.cards.isNotEmpty() }
    val shelfKeys = uniqueKeys(visibleRows.map { it.key })
    return visibleRows.mapIndexed { index, row ->
        val cardKeys = uniqueKeys(row.cards.map { it.id })
        TvHomeShelf(
            key = shelfKeys[index],
            row = row,
            cards = row.cards.mapIndexed { cardIndex, card ->
                TvHomeShelfCard(key = cardKeys[cardIndex], card = card)
            }
        )
    }
}

/**
 * Assigns stable unique keys while keeping every real key unchanged. Real keys
 * are reserved up front so a duplicate's suffix can never rename a later real id.
 */
private fun uniqueKeys(keys: List<String>): List<String> {
    if (keys.isEmpty()) return emptyList()
    val reserved = keys.toHashSet()
    val used = HashSet<String>(keys.size * 2)
    val nextSuffix = HashMap<String, Int>()
    return keys.map { base ->
        if (used.add(base)) {
            base
        } else {
            var suffix = nextSuffix[base] ?: 2
            var candidate = "$base#$suffix"
            while (candidate in used || candidate in reserved) {
                suffix += 1
                candidate = "$base#$suffix"
            }
            nextSuffix[base] = suffix + 1
            used.add(candidate)
            candidate
        }
    }
}

internal fun locateTvHomeTarget(
    shelves: List<TvHomeShelf>,
    target: TvHomeFocusTarget
): TvHomeTargetLocation? {
    val shelfIndex = shelves.indexOfFirst { it.key == target.shelfKey }
    if (shelfIndex < 0) return null
    val shelf = shelves[shelfIndex]
    val cardIndex = shelf.cards.indexOfFirst { it.key == target.cardKey }
    if (cardIndex < 0) return null
    return TvHomeTargetLocation(
        shelfIndex = shelfIndex,
        cardIndex = cardIndex,
        shelf = shelf
    )
}

/**
 * Chooses where focus lands when the remembered target is gone: first the same
 * shelf, then the same card identity in another shelf, then the first card.
 */
internal fun fallbackTvHomeTarget(
    shelves: List<TvHomeShelf>,
    previous: TvHomeFocusTarget?
): TvHomeFocusTarget? {
    if (shelves.isEmpty()) return null
    if (previous != null) {
        shelves.firstOrNull { it.key == previous.shelfKey }?.let { shelf ->
            val card = shelf.cards.firstOrNull { it.key == previous.cardKey }
                ?: shelf.cards.first()
            return TvHomeFocusTarget(shelf.key, card.key)
        }
        shelves.forEach { shelf ->
            val card = shelf.cards.firstOrNull { it.key == previous.cardKey }
            if (card != null) return TvHomeFocusTarget(shelf.key, card.key)
        }
    }
    val firstShelf = shelves.first()
    return TvHomeFocusTarget(firstShelf.key, firstShelf.cards.first().key)
}

internal fun tvHomeDirectionTarget(
    shelves: List<TvHomeShelf>,
    current: TvHomeFocusTarget,
    direction: TvHomeDirection,
    isRtl: Boolean
): TvHomeFocusTarget? {
    val location = locateTvHomeTarget(shelves, current) ?: return null
    val cardDelta = when (direction) {
        TvHomeDirection.Left -> if (isRtl) 1 else -1
        TvHomeDirection.Right -> if (isRtl) -1 else 1
        else -> 0
    }
    if (cardDelta != 0) {
        val nextIndex = location.cardIndex + cardDelta
        val nextCard = location.shelf.cards.getOrNull(nextIndex) ?: return null
        return TvHomeFocusTarget(location.shelf.key, nextCard.key)
    }
    val nextShelfIndex = when (direction) {
        TvHomeDirection.Up -> location.shelfIndex - 1
        TvHomeDirection.Down -> location.shelfIndex + 1
        else -> return null
    }
    val nextShelf = shelves.getOrNull(nextShelfIndex) ?: return null
    val nextCard = nextShelf.cards[location.cardIndex.coerceAtMost(nextShelf.cards.lastIndex)]
    return TvHomeFocusTarget(nextShelf.key, nextCard.key)
}
