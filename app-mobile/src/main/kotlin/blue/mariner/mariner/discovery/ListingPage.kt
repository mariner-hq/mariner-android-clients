package blue.mariner.mariner.discovery

import blue.mariner.mariner.core.api.PaginatedLibraryEntries
import blue.mariner.mariner.core.api.PaginatedMediaItems

/** Advance by the wire count, before duplicate cards are removed for display. */
internal class ListingPage(
    requestedOffset: Long,
    returnedOffset: Long,
    count: Int,
    total: Long,
    cursor: String? = null
) {
    val offset = if (returnedOffset == 0L) requestedOffset else returnedOffset
    val nextOffset = offset + count
    val nextOffsetInt = nextOffset.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
    val nextCursor = cursor?.trim()?.takeIf(String::isNotEmpty)
    val hasMore = count > 0 && (nextCursor != null || nextOffset < total)
}

internal fun PaginatedLibraryEntries.browsePage(requestedOffset: Long) =
    ListingPage(requestedOffset, offset, items.size, total, nextCursor)

internal fun PaginatedMediaItems.browsePage(requestedOffset: Long) =
    ListingPage(requestedOffset, offset, items.size, total, nextCursor)

/** Collection, genre and playlist requests only accept offsets. */
internal fun PaginatedLibraryEntries.offsetPage(requestedOffset: Int) =
    ListingPage(requestedOffset.toLong(), offset, items.size, total)
