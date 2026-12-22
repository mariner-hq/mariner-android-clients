package blue.mariner.mariner.genres

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PaginatedLibraryEntries
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.discovery.DiscoveryBreadthGateway
import blue.mariner.mariner.discovery.DiscoveryBreadthMapper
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

/** Loads one genre's metadata and paginated titles with route-title fallback. */
@HiltViewModel
class GenreDetailViewModel @Inject constructor(
    private val breadthGateway: DiscoveryBreadthGateway,
    private val sessionGateway: SessionGateway,
    private val mapper: DiscoveryBreadthMapper,
    private val errorMessages: MarinerErrorMessages,
    @ApplicationContext private val context: Context
) : ViewModel() {
    private val mutableState = MutableStateFlow(GenreDetailUiState())
    val uiState: StateFlow<GenreDetailUiState> = mutableState.asStateFlow()

    private var observedAccount: AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)
    private var generation: Long = 0L
    private var currentId: String? = null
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

    fun load(genreId: String, name: String) {
        if (genreId.isBlank()) return
        if (genreId == currentId && mutableState.value.state is GenreDetailState.Loaded) return
        currentId = genreId
        startFirstPage(genreId, name, resetContent = true)
    }

    fun retry() {
        val genreId = currentId ?: return
        startFirstPage(genreId, mutableState.value.title, resetContent = true)
    }

    fun refresh() {
        val genreId = currentId ?: return
        startFirstPage(genreId, mutableState.value.title, resetContent = false)
    }

    fun loadMore() {
        val genreId = currentId ?: return
        val loaded = mutableState.value.state as? GenreDetailState.Loaded ?: return
        if (!loaded.hasMore || loaded.isLoadingMore || loaded.isRefreshing) return
        val operation = generation
        val requestedOffset = loaded.nextOffset
        loadMoreJob?.cancel()
        mutableState.update {
            it.copy(state = loaded.copy(isLoadingMore = true, loadMoreError = null))
        }
        loadMoreJob = viewModelScope.launch {
            try {
                val page = breadthGateway.genreItems(
                    id = genreId,
                    offset = requestedOffset.toLong(),
                    limit = PAGE_SIZE
                )
                if (operation != generation) return@launch
                val current = mutableState.value.state as? GenreDetailState.Loaded ?: return@launch
                val pageResult = pageState(page, requestedOffset)
                mutableState.update { state ->
                    val latest = state.state as? GenreDetailState.Loaded ?: return@update state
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
                    mutableState.update { it.copy(state = GenreDetailState.Loading) }
                } else {
                    val latest =
                        mutableState.value.state as? GenreDetailState.Loaded ?: return@launch
                    mutableState.update { state ->
                        state.copy(
                            state = latest.copy(
                                isLoadingMore = false,
                                loadMoreError = context.getString(
                                    R.string.genres_detailLoadMoreFailed
                                )
                            )
                        )
                    }
                }
            }
        }
    }

    private fun startFirstPage(genreId: String, name: String, resetContent: Boolean) {
        val operation = ++generation
        loadJob?.cancel()
        loadMoreJob?.cancel()
        loadMoreJob = null
        val previous = if (resetContent) {
            null
        } else {
            mutableState.value.state as? GenreDetailState.Loaded
        }
        mutableState.value = GenreDetailUiState(
            genreId = genreId,
            title = mutableState.value.title.ifBlank { name },
            state = if (previous != null) {
                previous.copy(
                    isRefreshing = true,
                    refreshError = null,
                    isLoadingMore = false,
                    loadMoreError = null
                )
            } else {
                GenreDetailState.Loading
            }
        )
        loadJob = viewModelScope.launch {
            try {
                val genre = breadthGateway.genre(genreId)
                val page = breadthGateway.genreItems(
                    id = genreId,
                    offset = 0L,
                    limit = PAGE_SIZE
                )
                if (operation != generation) return@launch
                val mapped = mapper.genre(genre)
                val pageResult = pageState(page, requestedOffset = 0)
                mutableState.update { state ->
                    if (state.genreId != genreId) return@update state
                    state.copy(
                        title = mapped.label,
                        state = GenreDetailState.Loaded(
                            genre = mapped,
                            entries = page.items.mapNotNull(mapper::libraryEntry)
                                .firstDistinctEntries(),
                            total = page.total,
                            nextOffset = pageResult.nextOffset,
                            hasMore = pageResult.hasMore
                        )
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != generation) return@launch
                when {
                    error is MarinerError.Unauthorized -> {
                        handleUnauthorizedOnce()
                        mutableState.update { it.copy(state = GenreDetailState.Loading) }
                    }
                    previous != null -> {
                        mutableState.update { state ->
                            val latest = state.state as? GenreDetailState.Loaded ?: previous
                            state.copy(
                                state = latest.copy(
                                    isRefreshing = false,
                                    refreshError = context.getString(
                                        R.string.genres_detailRefreshFailed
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
                                state = GenreDetailState.Error(
                                    errorMessages.discoveryMessage(error)
                                )
                            )
                        }
                    }
                }
            }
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

    private fun resetForSessionChange() {
        generation += 1
        loadJob?.cancel()
        loadMoreJob?.cancel()
        loadJob = null
        loadMoreJob = null
        currentId = null
        unauthorizedHandled = false
        mutableState.value = GenreDetailUiState()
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
