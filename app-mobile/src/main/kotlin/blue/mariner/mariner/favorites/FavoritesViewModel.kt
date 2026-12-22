package blue.mariner.mariner.favorites

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PaginatedMediaItems
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.discovery.DiscoveryBreadthGateway
import blue.mariner.mariner.discovery.DiscoveryContentMapper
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

/** Paginated favorites listing with fenced removal and session-aware resets. */
@HiltViewModel
class FavoritesViewModel @Inject constructor(
    private val breadthGateway: DiscoveryBreadthGateway,
    private val sessionGateway: SessionGateway,
    private val contentMapper: DiscoveryContentMapper,
    private val errorMessages: MarinerErrorMessages,
    @ApplicationContext private val context: Context
) : ViewModel() {
    private val mutableState = MutableStateFlow(FavoritesUiState())
    val uiState: StateFlow<FavoritesUiState> = mutableState.asStateFlow()

    private var observedAccount: AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)
    private var generation: Long = 0L
    private var loadJob: Job? = null
    private var loadMoreJob: Job? = null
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

    fun load() {
        startFirstPage(resetContent = true)
    }

    fun retry() {
        startFirstPage(resetContent = true)
    }

    fun refresh() {
        startFirstPage(resetContent = false)
    }

    fun loadMore() {
        val loaded = mutableState.value.state as? FavoritesState.Loaded ?: return
        if (!loaded.hasMore || loaded.isLoadingMore || loaded.isRefreshing) return
        val operation = generation
        val requestedOffset = loaded.nextOffset
        loadMoreJob?.cancel()
        mutableState.update {
            it.copy(
                state = loaded.copy(isLoadingMore = true, loadMoreError = null)
            )
        }
        loadMoreJob = viewModelScope.launch {
            try {
                val page = breadthGateway.favorites(
                    offset = requestedOffset.toLong(),
                    limit = PAGE_SIZE
                )
                if (operation != generation) return@launch
                val current = mutableState.value.state as? FavoritesState.Loaded ?: return@launch
                val newEntries = page.items.map(contentMapper::mediaItemEntry)
                mutableState.update { state ->
                    val latest = state.state as? FavoritesState.Loaded ?: return@update state
                    state.copy(
                        state = latest.copy(
                            entries = latest.entries.appendDistinctBreadth(newEntries),
                            total = page.total,
                            nextOffset = pageState(page, requestedOffset).nextOffset,
                            hasMore = pageState(page, requestedOffset).hasMore,
                            isLoadingMore = false,
                            loadMoreError = null
                        )
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != generation) return@launch
                handleFailure(error) {
                    val latest = mutableState.value.state as? FavoritesState.Loaded
                        ?: return@handleFailure
                    mutableState.update { state ->
                        state.copy(
                            state = latest.copy(
                                isLoadingMore = false,
                                loadMoreError = context.getString(R.string.favorites_loadMoreFailed)
                            )
                        )
                    }
                }
            }
        }
    }

    fun removeFavorite(itemId: String) {
        if (itemId.isBlank()) return
        val loaded = mutableState.value.state as? FavoritesState.Loaded ?: return
        if (mutableState.value.busyItemIds.contains(itemId)) return
        val operation = generation
        val account = currentAccount()
        mutableState.update { state ->
            state.copy(
                busyItemIds = state.busyItemIds + itemId,
                itemErrors = state.itemErrors - itemId
            )
        }
        viewModelScope.launch {
            try {
                breadthGateway.removeFavorite(itemId)
                if (!isCurrent(operation, account)) return@launch
                mutableState.update { state ->
                    val latest = state.state as? FavoritesState.Loaded ?: return@update state
                    val remaining = latest.entries.filterNot { it.id == itemId }
                    val removed = latest.entries.size != remaining.size
                    val total = if (removed) {
                        (latest.total - 1).coerceAtLeast(0)
                    } else {
                        latest.total
                    }
                    val nextOffset = if (removed) {
                        (latest.nextOffset - 1).coerceAtLeast(0)
                    } else {
                        latest.nextOffset
                    }
                    state.copy(
                        state = latest.copy(
                            entries = remaining,
                            total = total,
                            nextOffset = nextOffset,
                            hasMore = if (removed) {
                                nextOffset.toLong() < total
                            } else {
                                latest.hasMore
                            }
                        ),
                        busyItemIds = state.busyItemIds - itemId,
                        itemErrors = state.itemErrors - itemId
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (!isCurrent(operation, account)) return@launch
                handleFailure(error) {
                    if (!isCurrent(operation, account)) return@handleFailure
                    mutableState.update { state ->
                        val message = if (error is MarinerError.Unauthorized) {
                            null
                        } else {
                            context.getString(R.string.favorites_removeFailed)
                        }
                        state.copy(
                            busyItemIds = state.busyItemIds - itemId,
                            itemErrors = if (message != null) {
                                state.itemErrors + (itemId to message)
                            } else {
                                state.itemErrors
                            }
                        )
                    }
                }
            }
        }
    }

    private fun startFirstPage(resetContent: Boolean) {
        val operation = ++generation
        loadJob?.cancel()
        loadMoreJob?.cancel()
        loadMoreJob = null
        val previous = if (resetContent) {
            null
        } else {
            mutableState.value.state as? FavoritesState.Loaded
        }
        if (previous != null) {
            mutableState.update {
                it.copy(
                    state = previous.copy(
                        isRefreshing = true,
                        refreshError = null,
                        isLoadingMore = false,
                        loadMoreError = null
                    )
                )
            }
        } else {
            mutableState.value = FavoritesUiState(state = FavoritesState.Loading)
        }
        loadJob = viewModelScope.launch {
            try {
                val page = breadthGateway.favorites(offset = 0L, limit = PAGE_SIZE)
                if (operation != generation) return@launch
                val pageResult = pageState(page, requestedOffset = 0)
                val entries = page.items.map(contentMapper::mediaItemEntry)
                    .firstDistinctBreadth()
                mutableState.update {
                    it.copy(
                        state = FavoritesState.Loaded(
                            entries = entries,
                            total = page.total,
                            nextOffset = pageResult.nextOffset,
                            hasMore = pageResult.hasMore
                        ),
                        busyItemIds = emptySet(),
                        itemErrors = emptyMap()
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != generation) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorizedOnce()
                    mutableState.value = FavoritesUiState(state = FavoritesState.Loading)
                } else if (previous != null) {
                    mutableState.update {
                        val latest = it.state as? FavoritesState.Loaded ?: previous
                        it.copy(
                            state = latest.copy(
                                isRefreshing = false,
                                refreshError = context.getString(R.string.favorites_refreshFailed),
                                isLoadingMore = false,
                                loadMoreError = null
                            )
                        )
                    }
                } else {
                    mutableState.value = FavoritesUiState(
                        state = FavoritesState.Error(errorMessages.discoveryMessage(error))
                    )
                }
            }
        }
    }

    private fun pageState(page: PaginatedMediaItems, requestedOffset: Int): PageState {
        val span = if (page.limit > 0) page.limit else page.items.size.toLong()
        val returnedOffset = if (page.offset != 0L || requestedOffset == 0) {
            page.offset
        } else {
            requestedOffset.toLong()
        }
        val nextOffsetLong = returnedOffset + span
        val nextOffset = nextOffsetLong.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
        val hasMore = page.items.isNotEmpty() && nextOffsetLong < page.total
        return PageState(nextOffset = nextOffset, hasMore = hasMore)
    }

    private suspend fun handleFailure(error: MarinerError, onOther: () -> Unit) {
        if (error is MarinerError.Unauthorized) {
            handleUnauthorizedOnce()
        } else {
            onOther()
        }
    }

    private fun currentAccount(): AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)

    private fun isCurrent(operation: Long, account: AccountIdentity?): Boolean =
        operation == generation && currentAccount() == account

    private fun resetForSessionChange() {
        generation += 1
        loadJob?.cancel()
        loadMoreJob?.cancel()
        loadJob = null
        loadMoreJob = null
        unauthorizedHandled = false
        mutableState.value = FavoritesUiState()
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

internal fun List<DiscoveryEntryUi>.firstDistinctBreadth(): List<DiscoveryEntryUi> =
    firstDistinctEntries()

internal fun List<DiscoveryEntryUi>.appendDistinctBreadth(
    incoming: List<DiscoveryEntryUi>
): List<DiscoveryEntryUi> = appendDistinctEntries(incoming)
