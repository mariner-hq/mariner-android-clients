package blue.mariner.mariner.collections

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.offsetPage
import blue.mariner.mariner.discovery.DiscoveryBreadthGateway
import blue.mariner.mariner.discovery.DiscoveryBreadthMapper
import blue.mariner.mariner.discovery.DiscoveryEntryUi
import blue.mariner.mariner.discovery.appendDistinctEntries
import blue.mariner.mariner.discovery.firstDistinctEntries
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.session.SessionGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Owns collection metadata, paged members, per-entry removal and collection mutations. */
@HiltViewModel
class CollectionDetailViewModel @Inject constructor(
    private val breadthGateway: DiscoveryBreadthGateway,
    sessionGateway: SessionGateway,
    private val mapper: DiscoveryBreadthMapper,
    private val errorMessages: MarinerErrorMessages,
    @ApplicationContext private val context: Context
) : ViewModel() {
    private val mutableState = MutableStateFlow(CollectionDetailUiState())
    val uiState: StateFlow<CollectionDetailUiState> = mutableState.asStateFlow()

    private val requests = CollectionRequests(viewModelScope, sessionGateway) {
        mutableState.value = CollectionDetailUiState()
    }

    private val currentId: String?
        get() = mutableState.value.collectionId.takeIf { it.isNotBlank() }

    fun load(collectionId: String, name: String) {
        if (collectionId.isBlank()) return
        if (collectionId != currentId) {
            requests.cancelAll()
            mutableState.value = CollectionDetailUiState(
                collectionId = collectionId,
                collectionName = name
            )
        } else if (mutableState.value.state is CollectionDetailState.Loaded) {
            return
        }
        startFirstPage(resetContent = true)
    }

    /** Loads the route once, or refreshes a retained loaded collection on return. */
    fun onRouteEntered(collectionId: String, name: String) {
        if (collectionId.isBlank()) return
        if (collectionId != currentId) {
            load(collectionId, name)
            return
        }
        when (val state = mutableState.value.state) {
            is CollectionDetailState.Loaded -> if (!state.isRefreshing) {
                startFirstPage(resetContent = false)
            }
            is CollectionDetailState.Error -> startFirstPage(resetContent = true)
            CollectionDetailState.Loading -> Unit
        }
    }

    fun retry() {
        if (currentId == null) return
        startFirstPage(resetContent = true)
    }

    fun refresh() {
        if (currentId == null) return
        startFirstPage(resetContent = false)
    }

    /** Refreshes a loaded collection when the screen returns to the foreground. */
    fun onForeground() {
        val loaded = mutableState.value.state as? CollectionDetailState.Loaded ?: return
        if (currentId != null && !loaded.isRefreshing) {
            startFirstPage(resetContent = false)
        }
    }

    fun loadMore() {
        val collectionId = currentId ?: return
        val state = mutableState.value
        val loaded = state.state as? CollectionDetailState.Loaded ?: return
        if (state.hasPendingWrites || state.deleted) return
        if (!loaded.hasMore || loaded.isLoadingMore || loaded.isRefreshing) return
        val offset = loaded.nextOffset
        mutableState.update {
            it.copy(state = loaded.copy(isLoadingMore = true, loadMoreError = null))
        }
        requests.read(
            request = { breadthGateway.collectionItems(collectionId, offset.toLong(), PAGE_SIZE) },
            success = { page ->
                val result = page.offsetPage(offset)
                val entries = loaded.entries.appendDistinctEntries(
                    page.items.mapNotNull(mapper::libraryEntry)
                )
                mutableState.update {
                    it.copy(
                        state = loaded.copy(
                            entries = entries,
                            total = page.total,
                            nextOffset = result.nextOffsetInt,
                            hasMore = result.hasMore,
                            loadMoreError = null
                        )
                    )
                }
            },
            failure = { error ->
                val content = if (error is MarinerError.Unauthorized) {
                    CollectionDetailState.Loading
                } else {
                    loaded.copy(
                        loadMoreError = context.getString(R.string.collections_detailLoadMoreFailed)
                    )
                }
                mutableState.update { it.copy(state = content) }
            }
        )
    }

    fun removeEntry(entry: DiscoveryEntryUi) {
        val collectionId = currentId ?: return
        val state = mutableState.value
        val loaded = state.state as? CollectionDetailState.Loaded ?: return
        if (state.isMutating || entry.id in state.removingEntryIds || state.deleted) return
        if (loaded.entries.none { it.id == entry.id && it.kind == entry.kind }) return
        cancelPageRead()
        mutableState.update {
            it.copy(
                removingEntryIds = it.removingEntryIds + entry.id,
                removeErrors = it.removeErrors - entry.id
            )
        }
        requests.launch(
            request = { breadthGateway.removeCollectionItem(collectionId, entry.id) },
            success = {
                mutableState.update { latest ->
                    val page = latest.state as? CollectionDetailState.Loaded
                    latest.copy(
                        state = page?.without(entry) ?: latest.state,
                        removingEntryIds = latest.removingEntryIds - entry.id
                    )
                }
            },
            failure = { error ->
                mutableState.update { latest ->
                    val errors = if (error is MarinerError.Unauthorized) {
                        latest.removeErrors
                    } else {
                        val message = context.getString(R.string.collections_removeItemFailed)
                        latest.removeErrors + (entry.id to message)
                    }
                    latest.copy(
                        removingEntryIds = latest.removingEntryIds - entry.id,
                        removeErrors = errors
                    )
                }
            }
        )
    }

    fun rename(name: String) {
        val id = currentId ?: return
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        mutate(
            R.string.collections_renameFailed,
            { breadthGateway.updateCollection(id, trimmed) }
        ) { state, updated -> state.copy(collectionName = mapper.collection(updated).name) }
    }

    fun delete() {
        val id = currentId ?: return
        mutate(
            R.string.collections_deleteFailed,
            { breadthGateway.deleteCollection(id) }
        ) { state, _ -> state.copy(deleted = true) }
    }

    private fun <T> mutate(
        failureRes: Int,
        request: suspend () -> T,
        apply: (CollectionDetailUiState, T) -> CollectionDetailUiState
    ) {
        if (mutableState.value.isMutating || mutableState.value.deleted) return
        cancelPageRead()
        mutableState.update { it.copy(isMutating = true, mutationError = null) }
        requests.launch(
            request = request,
            success = { result ->
                mutableState.update { apply(it, result).copy(isMutating = false) }
            },
            failure = { error ->
                val message = if (error is MarinerError.Unauthorized) {
                    null
                } else {
                    context.getString(failureRes)
                }
                mutableState.update { it.copy(isMutating = false, mutationError = message) }
            }
        )
    }

    private fun cancelPageRead() {
        requests.cancelRead()
        mutableState.update {
            val page = it.state as? CollectionDetailState.Loaded ?: return@update it
            it.copy(state = page.copy(isRefreshing = false, isLoadingMore = false))
        }
    }

    private fun startFirstPage(resetContent: Boolean) {
        val collectionId = currentId ?: return
        if (mutableState.value.hasPendingWrites) return
        val previous = (mutableState.value.state as? CollectionDetailState.Loaded)
            ?.takeUnless { resetContent }
        mutableState.update {
            it.copy(
                state = previous?.copy(
                    isRefreshing = true,
                    refreshError = null,
                    isLoadingMore = false,
                    loadMoreError = null
                ) ?: CollectionDetailState.Loading,
                removeErrors = emptyMap(),
                mutationError = null,
                deleted = false
            )
        }
        requests.read(
            request = {
                val collection = breadthGateway.collection(collectionId)
                requests.ensureCurrent()
                collection to breadthGateway.collectionItems(collectionId, 0L, PAGE_SIZE)
            },
            success = { (collection, page) ->
                val result = page.offsetPage(requestedOffset = 0)
                mutableState.update {
                    it.copy(
                        collectionName = mapper.collection(collection).name,
                        state = CollectionDetailState.Loaded(
                            entries = page.items.mapNotNull(mapper::libraryEntry)
                                .firstDistinctEntries(),
                            total = page.total,
                            nextOffset = result.nextOffsetInt,
                            hasMore = result.hasMore
                        )
                    )
                }
            },
            failure = { error ->
                val content = when {
                    error is MarinerError.Unauthorized -> CollectionDetailState.Loading
                    previous != null -> previous.copy(
                        isRefreshing = false,
                        refreshError = context.getString(R.string.collections_detailRefreshFailed),
                        isLoadingMore = false,
                        loadMoreError = null
                    )
                    else -> CollectionDetailState.Error(errorMessages.discoveryMessage(error))
                }
                mutableState.update { it.copy(state = content) }
            }
        )
    }

    private companion object {
        const val PAGE_SIZE = 20L
    }
}

private val CollectionDetailUiState.hasPendingWrites: Boolean
    get() = isMutating || removingEntryIds.isNotEmpty()

private fun CollectionDetailState.Loaded.without(
    entry: DiscoveryEntryUi
): CollectionDetailState.Loaded {
    val remaining = entries.filterNot { it.id == entry.id && it.kind == entry.kind }
    if (remaining.size == entries.size) return this
    val newTotal = (total - 1).coerceAtLeast(0)
    val offset = (nextOffset - 1).coerceAtLeast(0)
    return copy(
        entries = remaining,
        total = newTotal,
        nextOffset = offset,
        hasMore = offset < newTotal
    )
}
