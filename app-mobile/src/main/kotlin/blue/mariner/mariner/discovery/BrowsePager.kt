package blue.mariner.mariner.discovery

import blue.mariner.mariner.core.api.ListingPage
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.session.AccountIdentity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal data class BrowsePage(
    val entries: List<DiscoveryEntryUi>,
    val total: Long,
    val progress: ListingPage
)

/** One replaceable request. A refresh supersedes an append but retains its retry cursor. */
internal class BrowsePager(
    private val scope: CoroutineScope,
    private val state: () -> BrowseState,
    private val publish: (BrowseState) -> Unit,
    private val account: () -> AccountIdentity?,
    private val onUnauthorized: () -> Unit,
    private val errors: MarinerErrorMessages,
    private val appendFailure: String,
    private val refreshFailure: String? = null,
    private val fetch: suspend (cursor: String?, offset: Long) -> BrowsePage
) {
    private var request: Job? = null

    fun cancel() {
        request?.cancel()
        request = null
    }

    fun load() = start(null, append = false)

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
        val owner = account()
        val previous = current?.takeIf { append }
        val pending = current?.copy(
            isRefreshing = !append,
            refreshError = previous?.refreshError,
            isLoadingMore = append,
            loadMoreError = null
        )
        publish(pending ?: BrowseState.Loading)
        request = scope.launch {
            try {
                val page = fetch(previous?.nextCursor, previous?.nextOffset ?: 0L)
                if (!isActive || owner != account()) return@launch
                publish(
                    BrowseState.Loaded(
                        entries = previous?.entries?.appendDistinctEntries(page.entries)
                            ?: page.entries.firstDistinctEntries(),
                        total = page.total,
                        nextOffset = page.progress.nextOffset,
                        hasMore = page.progress.hasMore,
                        offset = page.progress.offset,
                        nextCursor = page.progress.nextCursor,
                        refreshError = previous?.refreshError
                    )
                )
            } catch (error: MarinerError) {
                if (!isActive || owner != account()) return@launch
                if (error is MarinerError.Unauthorized) {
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
