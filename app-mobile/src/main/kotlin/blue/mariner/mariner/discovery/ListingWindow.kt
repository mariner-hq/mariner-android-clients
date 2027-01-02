package blue.mariner.mariner.discovery

import android.os.SystemClock
import blue.mariner.mariner.core.api.ListingPage
import blue.mariner.mariner.core.api.MarinerError

/** Core already substitutes the requested offset when the server omits it. */
internal fun ListingPage.requireOffset(expected: Long) {
    if (offset != expected) {
        throw MarinerError.Decoding(IllegalArgumentException("Unexpected offset"))
    }
}

/** Rebuild exactly the loaded prefix from fresh boundaries, committing only after success. */
internal class ListingWindow<T : Any>(
    private val hasMore: (T) -> Boolean,
    private val now: () -> Long = SystemClock::elapsedRealtime
) {
    private var depth = 0
    private var updatedAt = 0L

    val stale: Boolean get() = now() - updatedAt >= 60_000L

    suspend fun read(
        requests: DiscoveryBreadthRequests,
        previous: T?,
        refreshing: Boolean,
        fetch: suspend (T?) -> T
    ): T = read(requests::ensureCurrent, previous, refreshing, fetch)

    suspend fun read(
        ensureCurrent: suspend () -> Unit,
        previous: T?,
        refreshing: Boolean,
        fetch: suspend (T?) -> T
    ): T {
        var count = if (previous == null) 1 else depth + 1
        var result = fetch(previous)
        ensureCurrent()
        while (refreshing && count < depth && hasMore(result)) {
            result = fetch(result)
            ensureCurrent()
            count++
        }
        depth = count
        updatedAt = now()
        return result
    }
}
