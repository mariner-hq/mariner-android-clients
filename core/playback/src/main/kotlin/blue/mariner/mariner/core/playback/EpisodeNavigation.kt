package blue.mariner.mariner.core.playback

import blue.mariner.mariner.core.api.ItemDetail
import blue.mariner.mariner.core.api.MarinerError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * One online solo item. Use the player's main scope and dispose on item or session change.
 * Only [awaitNext] may be called off the player thread, including from the finish timer.
 */
class EpisodeNavigation(
    scope: CoroutineScope,
    private val gateway: EpisodeNavigationGateway,
    private val itemId: String,
    private val isCurrent: () -> Boolean,
    private val onUnauthorized: () -> Unit
) {
    private val owner = CoroutineScope(scope.coroutineContext + Job(scope.coroutineContext[Job]))
    private val mutable = MutableStateFlow(EpisodeNavigationState(itemId))
    val state = mutable.asStateFlow()
    private val drawer = EpisodeDrawer(gateway, mutable, ::checkCurrent, ::failure)
    private var previousItem: ItemDetail? = null
    private var nextItem: ItemDetail? = null
    private var forward: Deferred<Result<ItemDetail?>>? = null
    private var selected = false

    init {
        if (itemId.isNotBlank()) lookup()
    }

    fun dispose() {
        owner.cancel()
        mutable.value = EpisodeNavigationState()
    }

    fun retryLookup() {
        if (state.value.lookupFailed && active()) lookup()
    }

    fun previous(): String? {
        if (!active()) return null
        if (state.value.previous == EpisodeAction.Retry) {
            loadPrevious()
            return null
        }
        return navigate(previousItem?.id)
    }

    fun next(): String? {
        if (!active()) return null
        if (state.value.next == EpisodeAction.Retry) {
            loadNext()
            return null
        }
        return navigate(nextItem?.id)
    }

    /** A timer timeout cancels only its wait. Manual retry replaces a failed request. */
    suspend fun awaitNext(itemId: String): ItemDetail? =
        withContext(owner.coroutineContext.minusKey(Job)) {
            checkCurrent()
            if (itemId != this@EpisodeNavigation.itemId || itemId.isBlank()) return@withContext null
            val result = (forward ?: loadNext()).await()
            checkCurrent()
            result.getOrThrow()
        }

    fun open() {
        if (active() && state.value.episode && !state.value.open) drawer.open(owner)
    }

    fun close() = drawer.close()

    fun selectSeason(id: String) {
        if (active() && state.value.open) drawer.selectSeason(owner, id)
    }

    fun loadMore() {
        if (active() && state.value.open && state.value.hasMore && !state.value.failed) {
            drawer.load()
        }
    }

    fun retry() {
        if (active() && state.value.open && state.value.failed) drawer.load()
    }

    fun loadProgress(id: String) {
        if (active() && state.value.open) drawer.progress(id, retry = false)
    }

    fun retryProgress(id: String) {
        if (active() && state.value.open) drawer.progress(id, retry = true)
    }

    fun select(id: String): String? {
        val snapshot = state.value
        if (!active() || !snapshot.open || snapshot.episodes.none { it.id == id }) return null
        close()
        return navigate(id)
    }

    private fun navigate(id: String?): String? {
        if (id == null || id == itemId || !state.value.episode || selected) return null
        selected = true
        close()
        return id
    }

    private fun lookup() {
        mutable.value = state.value.copy(lookupFailed = false)
        owner.launch {
            try {
                checkCurrent()
                val item = gateway.item(itemId)
                checkCurrent()
                if (item.id != itemId || !item.playableEpisode()) return@launch
                mutable.value = state.value.copy(episode = true, seasonId = item.seasonId)
                loadPrevious()
                if (forward == null) loadNext()
            } catch (error: MarinerError) {
                checkCurrent()
                failure(error)
                mutable.value = state.value.copy(lookupFailed = !error.unavailable())
            }
        }
    }

    private fun loadPrevious() {
        mutable.value = state.value.copy(previous = EpisodeAction.Loading)
        owner.launch {
            val result = neighbour { gateway.previousEpisode(itemId) }
            previousItem = result.getOrNull()
            mutable.value = state.value.copy(previous = result.action())
        }
    }

    private fun loadNext(): Deferred<Result<ItemDetail?>> {
        mutable.value = state.value.copy(next = EpisodeAction.Loading)
        val request = owner.async(start = CoroutineStart.LAZY) {
            val result = neighbour { gateway.nextUp(itemId) }
            nextItem = result.getOrNull()
            mutable.value = state.value.copy(next = result.action())
            result
        }
        forward = request
        request.start()
        return request
    }

    private suspend fun neighbour(fetch: suspend () -> ItemDetail?): Result<ItemDetail?> = try {
        checkCurrent()
        val item = fetch()
        checkCurrent()
        // Older adjacent responses may omit season metadata. Keep Next Up's eligibility.
        Result.success(item?.takeIf { it.id != itemId && it.candidate() })
    } catch (error: MarinerError) {
        checkCurrent()
        failure(error)
        if (error.unavailable()) Result.success(null) else Result.failure(error)
    }

    private fun active() = owner.isActive && !selected && isCurrent()

    private suspend fun checkCurrent() {
        currentCoroutineContext().ensureActive()
        if (!active()) {
            dispose()
            throw CancellationException("Inactive playback session")
        }
    }

    private fun failure(error: MarinerError) {
        if (error is MarinerError.Unauthorized) {
            dispose()
            onUnauthorized()
            throw CancellationException("Expired playback session")
        }
    }
}

private fun Result<ItemDetail?>.action() = when {
    isFailure -> EpisodeAction.Retry
    getOrNull() == null -> EpisodeAction.Unavailable
    else -> EpisodeAction.Ready
}

private fun ItemDetail.candidate() =
    PlaybackNextUpItem(id, title, albumId, missingSince).isPlayableCandidate

private fun ItemDetail.playableEpisode() = candidate() &&
    !seasonId.isNullOrBlank() &&
    episodeNumber != null

private fun MarinerError.unavailable() =
    this is MarinerError.Server && statusCode in setOf(403, 404, 405, 410, 501)
