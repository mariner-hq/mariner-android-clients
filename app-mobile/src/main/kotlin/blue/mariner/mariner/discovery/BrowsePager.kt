package blue.mariner.mariner.discovery

import blue.mariner.mariner.core.api.ListingPage
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.MusicTrack
import blue.mariner.mariner.error.MarinerErrorMessages
import kotlinx.coroutines.Job

internal data class BrowsePage(
    val entries: List<DiscoveryEntryUi>,
    val total: Long,
    val progress: ListingPage,
    val musicTracks: List<MusicTrack> = emptyList()
)

/** One replaceable request. A refresh supersedes an append but retains its retry cursor. */
internal class BrowsePager(
    private val requests: DiscoveryBreadthRequests,
    private val state: () -> BrowseState,
    private val publish: (BrowseState) -> Unit,
    private val onUnauthorized: () -> Unit = {},
    private val errors: MarinerErrorMessages,
    private val appendFailure: String,
    private val refreshFailure: String? = null,
    private val fetch: suspend (cursor: String?, offset: Long) -> BrowsePage
) {
    private var request: Job? = null
    val isLoading: Boolean get() = request?.isActive == true
    private val window = ListingWindow(BrowseState.Loaded::hasMore)
    private var cursors = mutableSetOf<String>()

    fun cancel() {
        request?.cancel()
        request = null
    }

    fun reset() {
        cancel()
        cursors.clear()
    }

    fun load() {
        reset()
        start(null, append = false)
    }

    fun resume(invalidated: Boolean = false) {
        val current = state() as? BrowseState.Loaded ?: return
        if (invalidated) return start(current, append = false)
        if (current.isRefreshing || current.refreshError != null) return
        if (window.stale && !current.isLoadingMore && current.loadMoreError == null) refresh()
    }

    fun refresh() {
        val current = state() as? BrowseState.Loaded
        if (current?.isRefreshing != true) start(current, append = false)
    }

    fun append() {
        val current = state() as? BrowseState.Loaded ?: return
        if (!current.hasMore || current.isLoadingMore || current.isRefreshing) return
        start(current, append = true)
    }

    private fun start(current: BrowseState.Loaded?, append: Boolean) {
        cancel()
        val previous = current?.takeIf { append }
        val pending = current?.copy(
            isRefreshing = !append,
            refreshError = previous?.refreshError,
            isLoadingMore = append,
            loadMoreError = null
        )
        publish(pending ?: BrowseState.Loading)
        request = requests.launch { isCurrent ->
            try {
                val seen = if (append) cursors else mutableSetOf()
                val result = window.read(requests, previous, current != null && !append) { prefix ->
                    val offset = prefix?.nextOffset ?: 0L
                    val page = fetch(prefix?.nextCursor, offset)
                    requests.ensureCurrent()
                    val progress = page.progress
                    if (prefix?.nextCursor == null) progress.requireOffset(offset)
                    val cursor = progress.nextCursor?.takeIf { seen.add(it) }
                    BrowseState.Loaded(
                        entries = prefix?.entries?.appendDistinctEntries(page.entries)
                            ?: page.entries.firstDistinctEntries(),
                        musicTracks = prefix?.musicTracks.orEmpty() + page.musicTracks,
                        total = page.total,
                        nextOffset = progress.nextOffset,
                        hasMore = progress.hasMore &&
                            (cursor != null || progress.nextOffset < page.total),
                        offset = progress.offset,
                        nextCursor = cursor,
                        refreshError = previous?.refreshError
                    )
                }
                cursors = seen
                publish(result)
            } catch (error: MarinerError) {
                if (!isCurrent()) return@launch
                if (error is MarinerError.Unauthorized) {
                    requests.unauthorized()
                    onUnauthorized()
                    return@launch
                }
                val message = when {
                    pending == null || error is MarinerError.Server && error.statusCode == 422 ->
                        errors.discoveryListingMessage(error)
                    append -> appendFailure
                    else -> refreshFailure ?: errors.discoveryListingMessage(error)
                }
                publish(
                    when {
                        pending == null -> BrowseState.Error(message)
                        append -> pending.copy(isLoadingMore = false, loadMoreError = message)
                        else -> pending.copy(isRefreshing = false, refreshError = message)
                    }
                )
            }
        }
    }
}
