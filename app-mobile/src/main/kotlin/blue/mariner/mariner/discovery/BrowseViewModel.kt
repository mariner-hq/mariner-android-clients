package blue.mariner.mariner.discovery

import android.content.Context
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.BrowseRequest
import blue.mariner.mariner.core.api.BrowseScope
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.browsePage
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.session.SessionGateway
import blue.mariner.mariner.smartplaylists.SmartPlaylistUiMapper
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Loads one library page by page with filter/sort and stale response fencing. */
@HiltViewModel
class BrowseViewModel @Inject constructor(
    private val discoveryGateway: DiscoveryGateway,
    sessionGateway: SessionGateway,
    private val contentMapper: DiscoveryContentMapper,
    private val errorMessages: MarinerErrorMessages,
    @ApplicationContext private val context: Context,
    breadthGateway: DiscoveryBreadthGateway = DiscoveryBreadthGateway.Unavailable,
    mapper: SmartPlaylistUiMapper = SmartPlaylistUiMapper(
        context,
        contentMapper,
        GenreLabels(context)
    )
) : DiscoveryListingViewModel<BrowseUiState>(
    initial = BrowseUiState(),
    queryOf = { it.query },
    withQuery = { state, query -> state.copy(query = query) },
    sessionGateway = sessionGateway,
    breadthGateway = breadthGateway,
    discoveryGateway = discoveryGateway,
    mapper = mapper,
    context = context
) {
    private var generation: Long = 0L
    private var currentRequest: LibraryRequest? = null
    private var loadJob: Job? = null
    private var loadMoreJob: Job? = null

    init {
        observeListing(::resetForSessionChange)
    }

    override fun reloadQuery() = startFirstPage(resetContent = true)

    fun load(libraryId: String, libraryName: String, libraryType: String) {
        val request = LibraryRequest(libraryId, libraryName, libraryType)
        if (request == currentRequest && mutableState.value.state !is BrowseState.Error) return
        currentRequest = request
        startFirstPage(resetContent = true)
    }

    fun retry() {
        if (currentRequest == null) return
        if (mutableState.value.state is BrowseState.Loading) return
        startFirstPage(resetContent = true)
    }

    fun refresh() {
        if (currentRequest == null) return
        val loaded = mutableState.value.state as? BrowseState.Loaded
        if (loaded?.isRefreshing == true) return
        startFirstPage(resetContent = false)
    }

    fun loadMore() {
        val request = currentRequest ?: return
        val loaded = mutableState.value.state as? BrowseState.Loaded ?: return
        if (!loaded.hasMore || loaded.isLoadingMore || loaded.isRefreshing) return
        val operation = generation
        val requestedOffset = loaded.nextOffset
        val cursor = loaded.nextCursor
        loadMoreJob?.cancel()
        mutableState.update {
            it.copy(state = loaded.copy(isLoadingMore = true, loadMoreError = null))
        }
        loadMoreJob = viewModelScope.launch {
            try {
                val page = discoveryGateway.browse(browseRequest(request, cursor, requestedOffset))
                if (operation != generation) return@launch
                val current = mutableState.value.state as? BrowseState.Loaded ?: return@launch
                val merged = current.entries.appendDistinctEntries(
                    page.items.mapNotNull(contentMapper::libraryEntry)
                )
                val pageResult = page.browsePage(requestedOffset)
                mutableState.update {
                    it.copy(
                        state = current.copy(
                            entries = merged,
                            total = page.total,
                            nextOffset = pageResult.nextOffset,
                            hasMore = pageResult.hasMore,
                            offset = pageResult.offset,
                            nextCursor = pageResult.nextCursor,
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
                    resetAfterUnauthorized()
                } else {
                    val current = mutableState.value.state as? BrowseState.Loaded ?: return@launch
                    val message = if (isInvalidQuery(error)) {
                        errorMessages.discoveryListingMessage(error)
                    } else {
                        context.getString(R.string.browse_loadMoreFailed)
                    }
                    mutableState.update {
                        it.copy(
                            state = current.copy(
                                isLoadingMore = false,
                                loadMoreError = message
                            )
                        )
                    }
                }
            }
        }
    }

    private fun browseRequest(
        request: LibraryRequest,
        cursor: String?,
        offset: Long
    ): BrowseRequest = BrowseRequest(
        scope = BrowseScope(kind = SCOPE_KIND, id = request.id),
        sorts = mutableState.value.query.sort.tokens,
        cursor = cursor,
        offset = if (cursor == null) offset else null,
        limit = PAGE_SIZE,
        filter = filterController.appliedFilter.compiledFilter
    )

    private fun startFirstPage(resetContent: Boolean) {
        val request = currentRequest ?: return
        val operation = ++generation
        loadJob?.cancel()
        loadMoreJob?.cancel()
        loadMoreJob = null
        val title = contentMapper.libraryTitle(request.name)
        val typeLabel = contentMapper.libraryTypeLabel(request.type)
        val query = mutableState.value.query
        val previous = if (resetContent) {
            null
        } else {
            mutableState.value.state as? BrowseState.Loaded
        }
        if (previous != null) {
            mutableState.value = BrowseUiState(
                libraryTitle = title,
                typeLabel = typeLabel,
                libraryType = request.type,
                state = previous.copy(
                    isRefreshing = true,
                    refreshError = null,
                    isLoadingMore = false,
                    loadMoreError = null
                ),
                query = query
            )
        } else {
            mutableState.value = BrowseUiState(
                libraryTitle = title,
                typeLabel = typeLabel,
                libraryType = request.type,
                state = BrowseState.Loading,
                query = query
            )
        }
        loadJob = viewModelScope.launch {
            try {
                val page = discoveryGateway.browse(
                    browseRequest(request, cursor = null, offset = 0L)
                )
                if (operation != generation) return@launch
                val pageResult = page.browsePage(requestedOffset = 0)
                mutableState.update {
                    it.copy(
                        state = BrowseState.Loaded(
                            entries = page.items.mapNotNull(contentMapper::libraryEntry)
                                .firstDistinctEntries(),
                            total = page.total,
                            nextOffset = pageResult.nextOffset,
                            hasMore = pageResult.hasMore,
                            offset = pageResult.offset,
                            nextCursor = pageResult.nextCursor
                        )
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != generation) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorizedOnce()
                    resetAfterUnauthorized()
                } else if (previous != null) {
                    val message = if (isInvalidQuery(error)) {
                        errorMessages.discoveryListingMessage(error)
                    } else {
                        context.getString(R.string.browse_refreshFailed)
                    }
                    mutableState.update {
                        it.copy(
                            state = previous.copy(
                                isRefreshing = false,
                                refreshError = message
                            )
                        )
                    }
                } else {
                    mutableState.update {
                        it.copy(
                            state = BrowseState.Error(errorMessages.discoveryListingMessage(error))
                        )
                    }
                }
            }
        }
    }

    private fun isInvalidQuery(error: MarinerError): Boolean =
        error is MarinerError.Server && error.statusCode == 422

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

    private data class LibraryRequest(val id: String, val name: String?, val type: String)

    private companion object {
        const val SCOPE_KIND = "library"
        const val PAGE_SIZE = 24L
    }
}
