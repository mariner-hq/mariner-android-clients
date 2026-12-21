package blue.mariner.mariner.discovery

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.BrowseRequest
import blue.mariner.mariner.core.api.BrowseScope
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.SessionStorageException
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

/** Loads one library page by page with offset paging and stale response fencing. */
@HiltViewModel
class BrowseViewModel @Inject constructor(
    private val discoveryGateway: DiscoveryGateway,
    private val sessionGateway: SessionGateway,
    private val contentMapper: DiscoveryContentMapper,
    private val errorMessages: MarinerErrorMessages,
    @ApplicationContext private val context: Context
) : ViewModel() {
    private val mutableState = MutableStateFlow(BrowseUiState())
    val uiState: StateFlow<BrowseUiState> = mutableState.asStateFlow()

    private var observedAccount: AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)
    private var generation: Long = 0L
    private var currentRequest: LibraryRequest? = null
    private var loadJob: Job? = null
    private var loadMoreJob: Job? = null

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

    fun load(libraryId: String, libraryName: String, libraryType: String) {
        val request = LibraryRequest(libraryId, libraryName, libraryType)
        if (request == currentRequest && mutableState.value.state !is BrowseState.Error) return
        currentRequest = request
        startFirstPage(resetContent = true)
    }

    fun retry() {
        if (currentRequest == null) return
        startFirstPage(resetContent = true)
    }

    fun refresh() {
        if (currentRequest == null) return
        startFirstPage(resetContent = false)
    }

    fun loadMore() {
        val request = currentRequest ?: return
        val loaded = mutableState.value.state as? BrowseState.Loaded ?: return
        if (!loaded.hasMore || loaded.isLoadingMore || loaded.isRefreshing) return
        val operation = generation
        val offset = loaded.nextOffset
        loadMoreJob?.cancel()
        mutableState.update {
            it.copy(state = loaded.copy(isLoadingMore = true, loadMoreError = null))
        }
        loadMoreJob = viewModelScope.launch {
            try {
                val page = discoveryGateway.browse(
                    BrowseRequest(
                        scope = BrowseScope(kind = SCOPE_KIND, id = request.id),
                        offset = offset,
                        limit = PAGE_SIZE
                    )
                )
                if (operation != generation) return@launch
                val current = mutableState.value.state as? BrowseState.Loaded ?: return@launch
                val nextOffset = offset + page.items.size.toLong()
                mutableState.update {
                    it.copy(
                        state = current.copy(
                            entries =
                            current.entries + page.items.mapNotNull(
                                contentMapper::libraryEntry
                            ),
                            total = page.total,
                            nextOffset = nextOffset,
                            hasMore = page.items.isNotEmpty() && nextOffset < page.total,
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
                    handleUnauthorized()
                    resetAfterUnauthorized()
                } else {
                    val current = mutableState.value.state as? BrowseState.Loaded ?: return@launch
                    mutableState.update {
                        it.copy(
                            state = current.copy(
                                isLoadingMore = false,
                                loadMoreError = context.getString(R.string.browse_loadMoreFailed)
                            )
                        )
                    }
                }
            }
        }
    }

    private fun startFirstPage(resetContent: Boolean) {
        val request = currentRequest ?: return
        val operation = ++generation
        loadJob?.cancel()
        loadMoreJob?.cancel()
        loadMoreJob = null
        val title = contentMapper.libraryTitle(request.name)
        val typeLabel = contentMapper.libraryTypeLabel(request.type)
        val previous = if (resetContent) {
            null
        } else {
            mutableState.value.state as? BrowseState.Loaded
        }
        if (previous != null) {
            mutableState.value = BrowseUiState(
                libraryTitle = title,
                typeLabel = typeLabel,
                state = previous.copy(
                    isRefreshing = true,
                    refreshError = null,
                    isLoadingMore = false,
                    loadMoreError = null
                )
            )
        } else {
            mutableState.value = BrowseUiState(
                libraryTitle = title,
                typeLabel = typeLabel,
                state = BrowseState.Loading
            )
        }
        loadJob = viewModelScope.launch {
            try {
                val page = discoveryGateway.browse(
                    BrowseRequest(
                        scope = BrowseScope(kind = SCOPE_KIND, id = request.id),
                        offset = 0L,
                        limit = PAGE_SIZE
                    )
                )
                if (operation != generation) return@launch
                val nextOffset = page.items.size.toLong()
                mutableState.update {
                    it.copy(
                        state = BrowseState.Loaded(
                            entries = page.items.mapNotNull(contentMapper::libraryEntry),
                            total = page.total,
                            nextOffset = nextOffset,
                            hasMore = page.items.isNotEmpty() && nextOffset < page.total
                        )
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != generation) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorized()
                    resetAfterUnauthorized()
                } else if (previous != null) {
                    mutableState.update {
                        it.copy(
                            state = previous.copy(
                                isRefreshing = false,
                                refreshError = context.getString(R.string.browse_refreshFailed)
                            )
                        )
                    }
                } else {
                    mutableState.update {
                        it.copy(state = BrowseState.Error(errorMessages.discoveryMessage(error)))
                    }
                }
            }
        }
    }

    private fun resetForSessionChange() {
        generation += 1
        loadJob?.cancel()
        loadMoreJob?.cancel()
        loadJob = null
        loadMoreJob = null
        currentRequest = null
        mutableState.value = BrowseUiState()
    }

    private fun resetAfterUnauthorized() {
        generation += 1
        loadJob?.cancel()
        loadMoreJob?.cancel()
        loadJob = null
        loadMoreJob = null
        currentRequest = null
        mutableState.value = BrowseUiState(state = BrowseState.Loading)
    }

    private suspend fun handleUnauthorized() {
        try {
            sessionGateway.handleUnauthorized()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: SessionStorageException) {
            // The session gateway has already exposed the expiry notice.
        }
    }

    private data class LibraryRequest(val id: String, val name: String?, val type: String)

    private companion object {
        const val SCOPE_KIND = "library"
        const val PAGE_SIZE = 24L
    }
}
