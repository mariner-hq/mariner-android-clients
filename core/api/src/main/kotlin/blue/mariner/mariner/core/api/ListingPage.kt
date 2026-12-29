package blue.mariner.mariner.core.api

/** Wire progress before filtering or deduplication. Only cursor-aware requests use nextCursor. */
class ListingPage internal constructor(
    requestedOffset: Long,
    returnedOffset: Long,
    count: Int,
    total: Long,
    cursor: String? = null,
    limit: Long = 0,
    hasResults: Boolean = count > 0
) {
    val offset = if (returnedOffset == 0L) requestedOffset else returnedOffset
    private val span = limit.takeIf { it > 0 } ?: count.toLong()
    val nextOffset = offset.coerceAtMost(Long.MAX_VALUE - span) + span
    val nextOffsetInt = nextOffset.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
    val nextCursor = cursor?.trim()?.takeIf(String::isNotEmpty)
    val hasMore = hasResults && (nextCursor != null || nextOffset < total)
}

fun PaginatedLibraryEntries.browsePage(requestedOffset: Long) =
    ListingPage(requestedOffset, offset, items.size, total, nextCursor)

fun PaginatedMediaItems.browsePage(requestedOffset: Long) =
    ListingPage(requestedOffset, offset, items.size, total, nextCursor)

fun PaginatedLibraryEntries.offsetPage(requestedOffset: Int) =
    ListingPage(requestedOffset.toLong(), offset, items.size, total)

/** Mobile episodes advance by returned count. TV uses the advertised page window. */
fun PaginatedMediaItems.offsetPage(requestedOffset: Int) =
    ListingPage(requestedOffset.toLong(), offset, items.size, total)

fun PaginatedMediaItems.windowPage(requestedOffset: Int) =
    ListingPage(requestedOffset.toLong(), offset, items.size, total, limit = limit)

fun PaginatedPeopleResponse.windowPage(requestedOffset: Int) =
    ListingPage(requestedOffset.toLong(), offset, people.size, total, limit = limit)

/** People can keep a search window active, but only media contributes to its fallback span. */
fun SearchResponse.searchPage(requestedOffset: Int): ListingPage = ListingPage(
    requestedOffset.toLong(),
    offset,
    items.size,
    total,
    limit = limit,
    hasResults = items.isNotEmpty() || people.isNotEmpty()
)

val SearchResponse.trimmedSuggestion: String?
    get() = suggestion?.trim()?.takeIf(String::isNotEmpty)
