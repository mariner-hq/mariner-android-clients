package blue.mariner.mariner.tv.browse

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.api.BrowseRequest
import blue.mariner.mariner.core.api.BrowseScope
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.MediaLibrary
import blue.mariner.mariner.core.api.PaginatedLibraryEntries
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.discovery.TvDiscoveryMapper
import blue.mariner.mariner.tv.discovery.appendDistinctEntries
import blue.mariner.mariner.tv.error.TvErrorMessages
import blue.mariner.mariner.tv.gateway.TvGateway
import blue.mariner.mariner.tv.gateway.TvServerIds
import blue.mariner.mariner.tv.session.SessionGateway
import blue.mariner.mariner.tv.session.TvAccountIdentity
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

/** Lists libraries from /home and pages one library via POST /browse. */
@HiltViewModel
class TvBrowseViewModel @Inject constructor(
    private val gateway: TvGateway,
    private val sessionGateway: SessionGateway,
    private val discoveryMapper: TvDiscoveryMapper,
    private val errorMessages: TvErrorMessages,
    @ApplicationContext private val context: Context
) : ViewModel() {
    private val mutableState = MutableStateFlow(TvBrowseUiState())
    val uiState: StateFlow<TvBrowseUiState> = mutableState.asStateFlow()

    private var observedAccount: TvAccountIdentity? =
        sessionGateway.session.value?.let(TvAccountIdentity::from)
    private var librariesGeneration: Long = 0L
    private var entriesGeneration: Long = 0L
    private var librariesJob: Job? = null
    private var entriesJob: Job? = null
    private var loadMoreJob: Job? = null
    private var started = false

    init {
        viewModelScope.launch {
            sessionGateway.session.collect { session ->
                val account = session?.let(TvAccountIdentity::from)
                if (account != observedAccount) {
                    observedAccount = account
                    resetForSessionChange()
                }
            }
        }
    }

    fun loadLibraries() {
        if (started && mutableState.value.libraries !is TvLibrariesState.Error) return
        started = true
        refreshLibraries()
    }

    fun retryLibraries() {
        started = true
        refreshLibraries()
    }

    fun refreshLibraries() {
        if (observedAccount == null) return
        val operation = ++librariesGeneration
        librariesJob?.cancel()
        val previous = mutableState.value.libraries as? TvLibrariesState.Loaded
        if (previous != null) {
            mutableState.update {
                it.copy(libraries = previous.copy(isRefreshing = true, refreshError = null))
            }
        } else {
            mutableState.update { it.copy(libraries = TvLibrariesState.Loading) }
        }
        librariesJob = viewModelScope.launch {
            try {
                val response = gateway.home()
                if (operation != librariesGeneration) return@launch
                val libraries = response.libraries
                    .filter { TvServerIds.isValid(it.id) }
                    .map(::mapLibrary)
                mutableState.update {
                    it.copy(libraries = TvLibrariesState.Loaded(libraries))
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != librariesGeneration) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorized()
                } else if (previous != null) {
                    mutableState.update {
                        it.copy(
                            libraries = previous.copy(
                                isRefreshing = false,
                                refreshError = context.getString(R.string.tvBrowse_refreshFailed)
                            )
                        )
                    }
                } else {
                    mutableState.update {
                        it.copy(
                            libraries = TvLibrariesState.Error(
                                errorMessages.sessionMessage(error)
                            )
                        )
                    }
                }
            } catch (_: RuntimeException) {
                if (operation != librariesGeneration) return@launch
                if (previous != null) {
                    mutableState.update {
                        it.copy(
                            libraries = previous.copy(
                                isRefreshing = false,
                                refreshError = context.getString(R.string.tvBrowse_refreshFailed)
                            )
                        )
                    }
                } else {
                    mutableState.update {
                        it.copy(
                            libraries = TvLibrariesState.Error(
                                errorMessages.unexpectedMessage()
                            )
                        )
                    }
                }
            }
        }
    }

    fun openLibrary(library: TvLibraryUi) {
        if (!TvServerIds.isValid(library.id)) return
        if (mutableState.value.selectedLibrary?.id == library.id &&
            mutableState.value.entries !is TvEntriesState.Error
        ) {
            return
        }
        mutableState.update {
            it.copy(selectedLibrary = library, entries = TvEntriesState.Loading)
        }
        startEntries(library, resetContent = true)
    }

    /** Closes the current library and returns to the libraries list. */
    fun closeLibrary() {
        entriesGeneration += 1
        entriesJob?.cancel()
        loadMoreJob?.cancel()
        entriesJob = null
        loadMoreJob = null
        mutableState.update {
            it.copy(selectedLibrary = null, entries = TvEntriesState.None)
        }
    }

    fun retryEntries() {
        val library = mutableState.value.selectedLibrary ?: return
        startEntries(library, resetContent = true)
    }

    fun refreshEntries() {
        val library = mutableState.value.selectedLibrary ?: return
        startEntries(library, resetContent = false)
    }

    fun loadMore() {
        val library = mutableState.value.selectedLibrary ?: return
        val loaded = mutableState.value.entries as? TvEntriesState.Loaded ?: return
        if (!loaded.hasMore || loaded.isLoadingMore || loaded.isRefreshing) return
        val operation = entriesGeneration
        val requestedOffset = loaded.nextOffset
        val cursor = loaded.nextCursor
        loadMoreJob?.cancel()
        mutableState.update {
            it.copy(entries = loaded.copy(isLoadingMore = true, loadMoreError = null))
        }
        loadMoreJob = viewModelScope.launch {
            try {
                val page = gateway.browse(
                    BrowseRequest(
                        scope = BrowseScope(kind = SCOPE_KIND, id = library.id),
                        cursor = cursor,
                        offset = if (cursor == null) requestedOffset else null,
                        limit = PAGE_SIZE
                    )
                )
                if (operation != entriesGeneration) return@launch
                val current = mutableState.value.entries as? TvEntriesState.Loaded ?: return@launch
                val merged = current.entries.appendDistinctEntries(
                    page.items.mapNotNull(discoveryMapper::libraryEntry)
                )
                val pageState = pageState(page, requestedOffset)
                mutableState.update {
                    it.copy(
                        entries = current.copy(
                            entries = merged,
                            total = page.total,
                            nextOffset = pageState.nextOffset,
                            hasMore = pageState.hasMore,
                            nextCursor = pageState.nextCursor,
                            isLoadingMore = false,
                            loadMoreError = null
                        )
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != entriesGeneration) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorized()
                    resetEntriesAfterUnauthorized()
                } else {
                    val current =
                        mutableState.value.entries as? TvEntriesState.Loaded ?: return@launch
                    mutableState.update {
                        it.copy(
                            entries = current.copy(
                                isLoadingMore = false,
                                loadMoreError = context.getString(R.string.tvBrowse_loadMoreFailed)
                            )
                        )
                    }
                }
            } catch (_: RuntimeException) {
                if (operation != entriesGeneration) return@launch
                val current = mutableState.value.entries as? TvEntriesState.Loaded ?: return@launch
                mutableState.update {
                    it.copy(
                        entries = current.copy(
                            isLoadingMore = false,
                            loadMoreError = context.getString(R.string.tvBrowse_loadMoreFailed)
                        )
                    )
                }
            }
        }
    }

    private fun startEntries(library: TvLibraryUi, resetContent: Boolean) {
        val operation = ++entriesGeneration
        entriesJob?.cancel()
        loadMoreJob?.cancel()
        loadMoreJob = null
        val previous = if (resetContent) {
            null
        } else {
            mutableState.value.entries as? TvEntriesState.Loaded
        }
        mutableState.update {
            it.copy(
                selectedLibrary = library,
                entries = when {
                    previous != null -> previous.copy(
                        isRefreshing = true,
                        refreshError = null,
                        isLoadingMore = false,
                        loadMoreError = null
                    )
                    resetContent -> TvEntriesState.Loading
                    else -> TvEntriesState.Loading
                }
            )
        }
        entriesJob = viewModelScope.launch {
            try {
                val page = gateway.browse(
                    BrowseRequest(
                        scope = BrowseScope(kind = SCOPE_KIND, id = library.id),
                        offset = 0L,
                        limit = PAGE_SIZE
                    )
                )
                if (operation != entriesGeneration) return@launch
                val pageState = pageState(page, requestedOffset = 0L)
                mutableState.update {
                    it.copy(
                        entries = TvEntriesState.Loaded(
                            entries = page.items.mapNotNull(discoveryMapper::libraryEntry),
                            total = page.total,
                            nextOffset = pageState.nextOffset,
                            hasMore = pageState.hasMore,
                            nextCursor = pageState.nextCursor
                        )
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != entriesGeneration) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorized()
                    resetEntriesAfterUnauthorized()
                } else if (previous != null) {
                    mutableState.update {
                        it.copy(
                            entries = previous.copy(
                                isRefreshing = false,
                                refreshError = context.getString(
                                    R.string.tvBrowse_refreshLibraryFailed
                                )
                            )
                        )
                    }
                } else {
                    mutableState.update {
                        it.copy(
                            entries = TvEntriesState.Error(
                                errorMessages.sessionMessage(error)
                            )
                        )
                    }
                }
            } catch (_: RuntimeException) {
                if (operation != entriesGeneration) return@launch
                if (previous != null) {
                    mutableState.update {
                        it.copy(
                            entries = previous.copy(
                                isRefreshing = false,
                                refreshError = context.getString(
                                    R.string.tvBrowse_refreshLibraryFailed
                                )
                            )
                        )
                    }
                } else {
                    mutableState.update {
                        it.copy(entries = TvEntriesState.Error(errorMessages.unexpectedMessage()))
                    }
                }
            }
        }
    }

    private fun mapLibrary(library: MediaLibrary): TvLibraryUi {
        val typeLabel = discoveryMapper.libraryTypeLabel(library.type)
        val normalized = library.type.trim().lowercase()
        val isTv = normalized == "tv" || normalized == "show" || normalized == "series"
        val countLabel = if (isTv) {
            context.getString(R.string.tvHome_showCount, library.itemCount)
        } else {
            context.getString(R.string.tvCommon_itemCount, library.itemCount)
        }
        return TvLibraryUi(
            id = library.id,
            name = discoveryMapper.libraryTitle(library.name),
            type = library.type,
            typeLabel = typeLabel,
            countLabel = countLabel
        )
    }

    private fun pageState(page: PaginatedLibraryEntries, requestedOffset: Long): PageState {
        val returnedOffset = if (page.offset != 0L || requestedOffset == 0L) {
            page.offset
        } else {
            requestedOffset
        }
        val nextOffset = returnedOffset + page.items.size.toLong()
        val nextCursor = page.nextCursor?.trim()?.takeIf(String::isNotEmpty)
        val hasMore = page.items.isNotEmpty() &&
            (nextCursor != null || nextOffset < page.total)
        return PageState(
            nextOffset = nextOffset,
            nextCursor = nextCursor,
            hasMore = hasMore
        )
    }

    private fun resetForSessionChange() {
        librariesGeneration += 1
        entriesGeneration += 1
        librariesJob?.cancel()
        entriesJob?.cancel()
        loadMoreJob?.cancel()
        librariesJob = null
        entriesJob = null
        loadMoreJob = null
        started = false
        mutableState.value = TvBrowseUiState()
    }

    private fun resetEntriesAfterUnauthorized() {
        entriesGeneration += 1
        entriesJob?.cancel()
        loadMoreJob?.cancel()
        entriesJob = null
        loadMoreJob = null
        mutableState.update {
            it.copy(selectedLibrary = null, entries = TvEntriesState.None)
        }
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

    private data class PageState(
        val nextOffset: Long,
        val nextCursor: String?,
        val hasMore: Boolean
    )

    private companion object {
        const val SCOPE_KIND = "library"
        const val PAGE_SIZE = 24L
    }
}
