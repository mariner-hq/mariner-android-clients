package blue.mariner.mariner.tv.home

/** A shelf rendered as one keyed item in the vertical home feed. */
internal data class TvHomeShelf(
    val key: String,
    val row: TvHomeRowUi,
    val cards: List<TvHomeShelfCard>
)

/** One keyed card inside a shelf, disambiguated when a row repeats an item id. */
internal data class TvHomeShelfCard(val key: String, val card: TvHomeCardUi)

/** Stable hero or shelf identity used to remember and restore D-pad focus. */
internal sealed interface TvHomeFocusTarget {
    data object SpotlightPrimary : TvHomeFocusTarget
    data object SpotlightDetails : TvHomeFocusTarget
    data class Card(val shelfKey: String, val cardKey: String) : TvHomeFocusTarget
}

/** A pending focus move with a monotonically increasing sequence for retries. */
internal data class TvHomeFocusRequest(
    val target: TvHomeFocusTarget,
    val sequence: Long,
    val keepVerticalPosition: Boolean
)

/** Resolved position of a focus target in the current feed. */
internal sealed interface TvHomeTargetLocation {
    data object Spotlight : TvHomeTargetLocation

    data class Card(val shelfIndex: Int, val cardIndex: Int, val shelf: TvHomeShelf) :
        TvHomeTargetLocation
}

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

internal fun tvHomeSpotlightTargets(spotlight: TvHomeSpotlightUi?): List<TvHomeFocusTarget> {
    if (spotlight == null) return emptyList()
    return buildList {
        if (spotlight.playable) add(TvHomeFocusTarget.SpotlightPrimary)
        add(TvHomeFocusTarget.SpotlightDetails)
    }
}

internal fun defaultTvHomeFocusTarget(
    shelves: List<TvHomeShelf>,
    spotlight: TvHomeSpotlightUi?
): TvHomeFocusTarget? {
    tvHomeSpotlightTargets(spotlight).firstOrNull()?.let { return it }
    val firstShelf = shelves.firstOrNull() ?: return null
    val firstCard = firstShelf.cards.firstOrNull() ?: return null
    return TvHomeFocusTarget.Card(firstShelf.key, firstCard.key)
}

internal fun locateTvHomeTarget(
    shelves: List<TvHomeShelf>,
    spotlight: TvHomeSpotlightUi?,
    target: TvHomeFocusTarget
): TvHomeTargetLocation? = when (target) {
    TvHomeFocusTarget.SpotlightPrimary ->
        if (spotlight?.playable == true) TvHomeTargetLocation.Spotlight else null
    TvHomeFocusTarget.SpotlightDetails ->
        if (spotlight != null) TvHomeTargetLocation.Spotlight else null
    is TvHomeFocusTarget.Card -> {
        val shelfIndex = shelves.indexOfFirst { it.key == target.shelfKey }
        if (shelfIndex < 0) {
            null
        } else {
            val shelf = shelves[shelfIndex]
            val cardIndex = shelf.cards.indexOfFirst { it.key == target.cardKey }
            if (cardIndex < 0) {
                null
            } else {
                TvHomeTargetLocation.Card(
                    shelfIndex = shelfIndex,
                    cardIndex = cardIndex,
                    shelf = shelf
                )
            }
        }
    }
}

/**
 * Chooses where focus lands when the remembered target is gone: the remaining
 * hero action, the same shelf card, the same card identity in another shelf,
 * or the first available feed target.
 */
internal fun fallbackTvHomeFocusTarget(
    shelves: List<TvHomeShelf>,
    spotlight: TvHomeSpotlightUi?,
    previous: TvHomeFocusTarget?
): TvHomeFocusTarget? {
    if (previous != null) {
        if (locateTvHomeTarget(shelves, spotlight, previous) != null) return previous
        if (previous is TvHomeFocusTarget.Card) {
            shelves.firstOrNull { it.key == previous.shelfKey }?.let { shelf ->
                val card = shelf.cards.firstOrNull { it.key == previous.cardKey }
                    ?: shelf.cards.first()
                return TvHomeFocusTarget.Card(shelf.key, card.key)
            }
            shelves.forEach { shelf ->
                val card = shelf.cards.firstOrNull { it.key == previous.cardKey }
                if (card != null) return TvHomeFocusTarget.Card(shelf.key, card.key)
            }
        } else {
            tvHomeSpotlightTargets(spotlight).firstOrNull()?.let { return it }
        }
    }
    return defaultTvHomeFocusTarget(shelves, spotlight)
}

internal fun tvHomeDirectionTarget(
    shelves: List<TvHomeShelf>,
    spotlight: TvHomeSpotlightUi?,
    current: TvHomeFocusTarget,
    direction: TvHomeDirection,
    isRtl: Boolean
): TvHomeFocusTarget? {
    if (locateTvHomeTarget(shelves, spotlight, current) == null) return null
    if (current is TvHomeFocusTarget.Card) {
        val location = locateTvHomeTarget(shelves, spotlight, current)
            as? TvHomeTargetLocation.Card ?: return null
        val cardDelta = when (direction) {
            TvHomeDirection.Left -> if (isRtl) 1 else -1
            TvHomeDirection.Right -> if (isRtl) -1 else 1
            else -> 0
        }
        if (cardDelta != 0) {
            val nextIndex = location.cardIndex + cardDelta
            val nextCard = location.shelf.cards.getOrNull(nextIndex) ?: return null
            return TvHomeFocusTarget.Card(location.shelf.key, nextCard.key)
        }
        return when (direction) {
            TvHomeDirection.Up -> if (location.shelfIndex == 0) {
                tvHomeSpotlightTargets(spotlight).firstOrNull()
            } else {
                val nextShelf = shelves.getOrNull(location.shelfIndex - 1) ?: return null
                val nextCard = nextShelf.cards[
                    location.cardIndex.coerceAtMost(nextShelf.cards.lastIndex)
                ]
                TvHomeFocusTarget.Card(nextShelf.key, nextCard.key)
            }
            TvHomeDirection.Down -> {
                val nextShelf = shelves.getOrNull(location.shelfIndex + 1) ?: return null
                val nextCard = nextShelf.cards[
                    location.cardIndex.coerceAtMost(nextShelf.cards.lastIndex)
                ]
                TvHomeFocusTarget.Card(nextShelf.key, nextCard.key)
            }
            else -> null
        }
    }
    val heroTargets = tvHomeSpotlightTargets(spotlight)
    val heroIndex = heroTargets.indexOf(current)
    if (heroIndex < 0) return null
    return when (direction) {
        TvHomeDirection.Left,
        TvHomeDirection.Right -> {
            val towardEnd = if (isRtl) {
                direction == TvHomeDirection.Left
            } else {
                direction == TvHomeDirection.Right
            }
            val nextIndex = if (towardEnd) heroIndex + 1 else heroIndex - 1
            heroTargets.getOrNull(nextIndex)
        }
        TvHomeDirection.Down -> shelves.firstOrNull()?.let { shelf ->
            shelf.cards.firstOrNull()?.let { card ->
                TvHomeFocusTarget.Card(shelf.key, card.key)
            }
        }
        TvHomeDirection.Up -> null
    }
}
