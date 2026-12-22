package blue.mariner.mariner.favorites

import blue.mariner.mariner.core.api.PaginatedMediaItems
import blue.mariner.mariner.discovery.DiscoveryEntryUi
import blue.mariner.mariner.discovery.appendDistinctEntries
import blue.mariner.mariner.discovery.firstDistinctEntries

internal data class FavoritesPageState(
    val offset: Long,
    val nextOffset: Int,
    val nextCursor: String?,
    val hasMore: Boolean
)

internal fun favoritesPageState(
    page: PaginatedMediaItems,
    requestedOffset: Int
): FavoritesPageState {
    val returnedOffset = if (page.offset != 0L || requestedOffset == 0) {
        page.offset
    } else {
        requestedOffset.toLong()
    }
    val nextOffsetLong = returnedOffset + page.items.size.toLong()
    val nextOffset = nextOffsetLong.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
    val nextCursor = page.nextCursor?.trim()?.takeIf(String::isNotEmpty)
    val hasMore = page.items.isNotEmpty() &&
        (nextCursor != null || nextOffsetLong < page.total)
    return FavoritesPageState(
        offset = returnedOffset,
        nextOffset = nextOffset,
        nextCursor = nextCursor,
        hasMore = hasMore
    )
}

internal fun List<DiscoveryEntryUi>.firstDistinctBreadth(): List<DiscoveryEntryUi> =
    firstDistinctEntries()

internal fun List<DiscoveryEntryUi>.appendDistinctBreadth(
    incoming: List<DiscoveryEntryUi>
): List<DiscoveryEntryUi> = appendDistinctEntries(incoming)
