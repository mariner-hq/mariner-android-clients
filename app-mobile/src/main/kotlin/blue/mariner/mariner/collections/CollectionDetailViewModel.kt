package blue.mariner.mariner.collections

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PaginatedLibraryEntries
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.discovery.DiscoveryBreadthGateway
import blue.mariner.mariner.discovery.DiscoveryBreadthMapper
import blue.mariner.mariner.discovery.DiscoveryEntryUi
import blue.mariner.mariner.discovery.appendDistinctEntries
import blue.mariner.mariner.discovery.firstDistinctEntries
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Owns collection metadata, paged members, per-entry removal and collection mutations. */
@HiltViewModel
class CollectionDetailViewModel @Inject constructor(
    private val breadthGateway: DiscoveryBreadthGateway,
    private val sessionGateway: SessionGateway,
    private val mapper: DiscoveryBreadthMapper,
    private val errorMessages: MarinerErrorMessages,
    @ApplicationContext private val context: Context
) : ViewModel() {
    private val mutableState = MutableStateFlow(CollectionDetailUiState())
    val uiState: StateFlow<CollectionDetailUiState> = mutableState.asStateFlow()

    private var observedAccount: AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)
    private var generation: Long = 0L
    private var currentId: String? = null
    private var currentTitle: String = ""
    private var loadJob: Job? = null
    private var loadMoreJob: Job? = null
    private var mutationJob: Job? = null
    private var unauthorizedHandled = false

    init {
        viewModelScope.launch {
            sessionGateway.session.collect { session ->
                val account = session?.let(AccountIdentity::from)
                if (account != observedAccount) {
                    observedAccount = account
                    resetForSessionChange()
                }
            }
        }
    }

    fun load(collectionId: String, name: String) {
        if (collectionId.isBlank()) return
        if (collectionId == currentId &&
            mutableState.value.state is CollectionDetailState.Loaded
        ) {
            return
        }
        currentId = collectionId
        currentTitle = name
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
        val loaded = mutableState.value.state as? CollectionDetailState.Loaded ?: return
        if (!loaded.hasMore || loaded.isLoadingMore || loaded.isRefreshing) return
        val operation = generation
        val requestedOffset = loaded.nextOffset
        loadMoreJob?.cancel()
        mutableState.update {
            it.copy(state = loaded.copy(isLoadingMore = true, loadMoreError = null))
        }
        loadMoreJob = viewModelScope.launch {
            try {
                val page = breadthGateway.collectionItems(
                    id = collectionId,
                    offset = requestedOffset.toLong(),
                    limit = PAGE_SIZE
                )
                if (operation != generation) return@launch
                val current =
                    mutableState.value.state as? CollectionDetailState.Loaded ?: return@launch
                val pageResult = pageState(page, requestedOffset)
                mutableState.update { state ->
                    val latest = state.state as? CollectionDetailState.Loaded ?: return@update state
                    state.copy(
                        state = latest.copy(
                            entries = current.entries.appendDistinctEntries(
                                page.items.mapNotNull(mapper::libraryEntry)
                            ),
                            total = page.total,
                            nextOffset = pageResult.nextOffset,
                            hasMore = pageResult.hasMore,
                            isLoadingMore = false,
                            loadMoreError = null
                        )
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != generation) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorizedOnce()
                    mutableState.update { it.copy(state = CollectionDetailState.Loading) }
                } else {
                    val latest =
                        mutableState.value.state as? CollectionDetailState.Loaded ?: return@launch
                    mutableState.update { state ->
                        state.copy(
                            state = latest.copy(
                                isLoadingMore = false,
                                loadMoreError = context.getString(
                                    R.string.collections_detailLoadMoreFailed
                                )
                            )
                        )
                    }
                }
            }
        }
    }

    fun removeEntry(entry: DiscoveryEntryUi) {
        val collectionId = currentId ?: return
        if (mutableState.value.removingEntryIds.contains(entry.id)) return
        val operation = generation
        val account = currentAccount()
        mutableState.update { state ->
            state.copy(
                removingEntryIds = state.removingEntryIds + entry.id,
                removeErrors = state.removeErrors - entry.id
            )
        }
        viewModelScope.launch {
            try {
                breadthGateway.removeCollectionItem(collectionId, entry.id)
                if (!isCurrent(operation, account)) return@launch
                mutableState.update { state ->
                    val loaded = state.state as? CollectionDetailState.Loaded ?: return@update state
                    val remaining = loaded.entries.filterNot {
                        it.id == entry.id && it.kind == entry.kind
                    }
                    val removed = loaded.entries.size != remaining.size
                    val total = if (removed) {
                        (loaded.total - 1).coerceAtLeast(0)
                    } else {
                        loaded.total
                    }
                    val nextOffset = if (removed) {
                        (loaded.nextOffset - 1).coerceAtLeast(0)
                    } else {
                        loaded.nextOffset
                    }
                    state.copy(
                        state = loaded.copy(
                            entries = remaining,
                            total = total,
                            nextOffset = nextOffset,
                            hasMore = if (removed) {
                                nextOffset.toLong() < total
                            } else {
                                loaded.hasMore
                            }
                        ),
                        removingEntryIds = state.removingEntryIds - entry.id,
                        removeErrors = state.removeErrors - entry.id
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (!isCurrent(operation, account)) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorizedOnce()
                    mutableState.update { state ->
                        state.copy(removingEntryIds = state.removingEntryIds - entry.id)
                    }
                } else {
                    mutableState.update { state ->
                        state.copy(
                            removingEntryIds = state.removingEntryIds - entry.id,
                            removeErrors = state.removeErrors + (
                                entry.id to context.getString(R.string.collections_removeItemFailed)
                                )
                        )
                    }
                }
            }
        }
    }

    fun rename(name: String) {
        val collectionId = currentId ?: return
        val trimmed = name.trim()
        if (trimmed.isEmpty() || mutableState.value.isMutating) return
        val operation = beginMutation()
        val account = currentAccount()
        mutationJob = viewModelScope.launch {
            try {
                val updated = breadthGateway.updateCollection(collectionId, trimmed)
                if (!isCurrent(operation, account)) return@launch
                val mapped = mapper.collection(updated)
                mutableState.update { state ->
                    state.copy(
                        collectionName = mapped.name,
                        isMutating = false,
                        mutationError = null
                    )
                }
                currentTitle = mapped.name
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (!isCurrent(operation, account)) return@launch
                finishMutationError(error, context.getString(R.string.collections_renameFailed))
            }
        }
    }

    fun delete() {
        val collectionId = currentId ?: return
        if (mutableState.value.isMutating) return
        val operation = beginMutation()
        val account = currentAccount()
        mutationJob = viewModelScope.launch {
            try {
                breadthGateway.deleteCollection(collectionId)
                if (!isCurrent(operation, account)) return@launch
                mutableState.update {
                    it.copy(isMutating = false, mutationError = null, deleted = true)
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (!isCurrent(operation, account)) return@launch
                finishMutationError(error, context.getString(R.string.collections_deleteFailed))
            }
        }
    }

    private fun startFirstPage(resetContent: Boolean) {
        val collectionId = currentId ?: return
        val operation = ++generation
        loadJob?.cancel()
        loadMoreJob?.cancel()
        loadMoreJob = null
        val previous = if (resetContent) {
            null
        } else {
            mutableState.value.state as? CollectionDetailState.Loaded
        }
        mutableState.update { state ->
            state.copy(
                collectionId = collectionId,
                collectionName = if (state.collectionName.isBlank()) {
                    currentTitle
                } else {
                    state.collectionName
                },
                state = if (previous != null) {
                    previous.copy(
                        isRefreshing = true,
                        refreshError = null,
                        isLoadingMore = false,
                        loadMoreError = null
                    )
                } else {
                    CollectionDetailState.Loading
                },
                removingEntryIds = emptySet(),
                removeErrors = emptyMap(),
                mutationError = null,
                deleted = false
            )
        }
        loadJob = viewModelScope.launch {
            try {
                val collection = breadthGateway.collection(collectionId)
                val page = breadthGateway.collectionItems(
                    id = collectionId,
                    offset = 0L,
                    limit = PAGE_SIZE
                )
                if (operation != generation) return@launch
                val mapped = mapper.collection(collection)
                val pageResult = pageState(page, requestedOffset = 0)
                mutableState.update { state ->
                    if (state.collectionId != collectionId) return@update state
                    state.copy(
                        collectionName = mapped.name,
                        state = CollectionDetailState.Loaded(
                            entries = page.items.mapNotNull(mapper::libraryEntry)
                                .firstDistinctEntries(),
                            total = page.total,
                            nextOffset = pageResult.nextOffset,
                            hasMore = pageResult.hasMore
                        )
                    )
                }
                currentTitle = mapped.name
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != generation) return@launch
                when {
                    error is MarinerError.Unauthorized -> {
                        handleUnauthorizedOnce()
                        mutableState.update { it.copy(state = CollectionDetailState.Loading) }
                    }
                    previous != null -> {
                        mutableState.update { state ->
                            val latest = state.state as? CollectionDetailState.Loaded
                                ?: previous
                            state.copy(
                                state = latest.copy(
                                    isRefreshing = false,
                                    refreshError = context.getString(
                                        R.string.collections_detailRefreshFailed
                                    ),
                                    isLoadingMore = false,
                                    loadMoreError = null
                                )
                            )
                        }
                    }
                    else -> {
                        mutableState.update { state ->
                            state.copy(
                                state = CollectionDetailState.Error(
                                    errorMessages.discoveryMessage(error)
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    private fun beginMutation(): Long {
        val operation = ++generation
        loadJob?.cancel()
        loadJob = null
        loadMoreJob?.cancel()
        loadMoreJob = null
        mutableState.update { it.copy(isMutating = true, mutationError = null) }
        return operation
    }

    private fun finishMutationError(error: MarinerError, fallback: String) {
        if (error is MarinerError.Unauthorized) {
            handleUnauthorizedOnce()
            mutableState.update { it.copy(isMutating = false) }
        } else {
            mutableState.update { it.copy(isMutating = false, mutationError = fallback) }
        }
    }

    private fun pageState(page: PaginatedLibraryEntries, requestedOffset: Int): PageState {
        val returnedOffset = if (page.offset != 0L || requestedOffset == 0) {
            page.offset
        } else {
            requestedOffset.toLong()
        }
        val nextOffsetLong = returnedOffset + page.items.size.toLong()
        val nextOffset = nextOffsetLong.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
        val hasMore = page.items.isNotEmpty() && nextOffsetLong < page.total
        return PageState(nextOffset = nextOffset, hasMore = hasMore)
    }

    private fun currentAccount(): AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)

    private fun isCurrent(operation: Long, account: AccountIdentity?): Boolean =
        operation == generation && currentAccount() == account

    private fun resetForSessionChange() {
        generation += 1
        loadJob?.cancel()
        loadMoreJob?.cancel()
        mutationJob?.cancel()
        loadJob = null
        loadMoreJob = null
        mutationJob = null
        currentId = null
        currentTitle = ""
        unauthorizedHandled = false
        mutableState.value = CollectionDetailUiState()
    }

    private fun handleUnauthorizedOnce() {
        if (unauthorizedHandled) return
        unauthorizedHandled = true
        viewModelScope.launch {
            try {
                sessionGateway.handleUnauthorized()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: SessionStorageException) {
                // The session gateway has already exposed the expiry notice.
            }
        }
    }

    private data class PageState(val nextOffset: Int, val hasMore: Boolean)

    private companion object {
        const val PAGE_SIZE = 20L
    }
}
