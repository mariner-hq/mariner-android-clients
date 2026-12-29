package blue.mariner.mariner.smartplaylists

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.SmartPlaylistResponse
import blue.mariner.mariner.core.api.offsetPage
import blue.mariner.mariner.discovery.DiscoveryBreadthGateway
import blue.mariner.mariner.discovery.DiscoveryBreadthRequests
import blue.mariner.mariner.discovery.appendDistinctEntries
import blue.mariner.mariner.discovery.firstDistinctEntries
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.session.SessionGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Loads a smart playlist header, lookups and paginated evaluated results. */
@HiltViewModel
class SmartPlaylistDetailViewModel @Inject constructor(
    private val breadthGateway: DiscoveryBreadthGateway,
    sessionGateway: SessionGateway,
    private val mapper: SmartPlaylistUiMapper,
    private val errorMessages: MarinerErrorMessages,
    private val changeSignal: SmartPlaylistChangeSignal,
    @ApplicationContext private val context: Context
) : ViewModel() {
    private val mutableState = MutableStateFlow(SmartPlaylistDetailUiState())
    val uiState: StateFlow<SmartPlaylistDetailUiState> = mutableState.asStateFlow()

    private val currentId: String?
        get() = mutableState.value.playlistId.takeIf { it.isNotBlank() }

    private var lookups = SmartPlaylistLookupNames()
    private val requests = DiscoveryBreadthRequests(viewModelScope, sessionGateway) {
        lookups = SmartPlaylistLookupNames()
        mutableState.value = SmartPlaylistDetailUiState()
    }

    init {
        viewModelScope.launch {
            changeSignal.revision.collect { revision ->
                val loaded = mutableState.value.state is SmartPlaylistDetailState.Loaded
                if (revision > 0L && loaded && !mutableState.value.deleted) {
                    startFirstPage(resetContent = false)
                }
            }
        }
    }

    fun load(playlistId: String, name: String) {
        if (playlistId.isBlank()) return
        if (playlistId == currentId &&
            mutableState.value.state is SmartPlaylistDetailState.Loaded
        ) {
            return
        }
        mutableState.value = SmartPlaylistDetailUiState(playlistId = playlistId, title = name)
        lookups = SmartPlaylistLookupNames()
        startFirstPage(resetContent = true)
    }

    /** Loads the route once, or refreshes a retained loaded playlist on return. */
    fun onRouteEntered(playlistId: String, name: String) {
        if (playlistId.isBlank()) return
        if (playlistId != currentId) {
            load(playlistId, name)
            return
        }
        when (val state = mutableState.value.state) {
            is SmartPlaylistDetailState.Loaded -> if (!state.isRefreshing) {
                startFirstPage(resetContent = false)
            }
            is SmartPlaylistDetailState.Error -> startFirstPage(resetContent = true)
            SmartPlaylistDetailState.Loading -> Unit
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

    fun onForeground() {
        val loaded = mutableState.value.state as? SmartPlaylistDetailState.Loaded ?: return
        if (currentId != null && !loaded.isRefreshing) {
            startFirstPage(resetContent = false)
        }
    }

    fun loadMore() {
        if (mutableState.value.isMutating) return
        val playlistId = currentId ?: return
        val loaded = mutableState.value.state as? SmartPlaylistDetailState.Loaded ?: return
        if (!loaded.hasMore || loaded.isLoadingMore || loaded.isRefreshing) return
        val requestedOffset = loaded.nextOffset
        mutableState.update {
            val current = it.state as? SmartPlaylistDetailState.Loaded ?: return@update it
            it.copy(
                state = current.copy(isLoadingMore = true, loadMoreError = null)
            )
        }
        requests.launch { isCurrent ->
            try {
                val page = breadthGateway.smartPlaylistItems(
                    id = playlistId,
                    offset = requestedOffset.toLong(),
                    limit = PAGE_SIZE
                )
                if (!isCurrent()) return@launch
                val current = mutableState.value.state as? SmartPlaylistDetailState.Loaded
                    ?: return@launch
                val pageResult = page.offsetPage(requestedOffset)
                mutableState.update { state ->
                    val latest = state.state as? SmartPlaylistDetailState.Loaded
                        ?: return@update state
                    state.copy(
                        state = latest.copy(
                            entries = current.entries.appendDistinctEntries(
                                page.items.mapNotNull(mapper::libraryEntry)
                            ),
                            total = page.total,
                            nextOffset = pageResult.nextOffsetInt,
                            hasMore = pageResult.hasMore,
                            isLoadingMore = false,
                            loadMoreError = null
                        )
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (!isCurrent()) return@launch
                if (error is MarinerError.Unauthorized) {
                    requests.unauthorized()
                    mutableState.update { it.copy(state = SmartPlaylistDetailState.Loading) }
                } else {
                    val latest = mutableState.value.state as? SmartPlaylistDetailState.Loaded
                        ?: return@launch
                    mutableState.update { state ->
                        state.copy(
                            state = latest.copy(
                                isLoadingMore = false,
                                loadMoreError = context.getString(
                                    R.string.smartPlaylists_detailLoadMoreFailed
                                )
                            )
                        )
                    }
                }
            }
        }
    }

    fun delete() {
        val playlistId = currentId ?: return
        if (mutableState.value.isMutating) return
        requests.cancelAll()
        mutableState.update {
            val loaded = it.state as? SmartPlaylistDetailState.Loaded
            it.copy(
                state = loaded?.copy(isRefreshing = false, isLoadingMore = false) ?: it.state,
                isMutating = true,
                mutationError = null
            )
        }
        requests.launch { isCurrent ->
            try {
                breadthGateway.deleteSmartPlaylist(playlistId)
                if (!isCurrent()) return@launch
                mutableState.update {
                    it.copy(isMutating = false, mutationError = null, deleted = true)
                }
                changeSignal.notifyChanged()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (!isCurrent()) return@launch
                if (error is MarinerError.Unauthorized) {
                    requests.unauthorized()
                    mutableState.update { it.copy(isMutating = false) }
                } else {
                    mutableState.update {
                        it.copy(
                            isMutating = false,
                            mutationError = context.getString(
                                R.string.smartPlaylists_deleteFailed
                            )
                        )
                    }
                }
            }
        }
    }

    private fun startFirstPage(resetContent: Boolean) {
        if (mutableState.value.isMutating) return
        val playlistId = currentId ?: return
        requests.cancelAll()
        val previous = if (resetContent) {
            null
        } else {
            mutableState.value.state as? SmartPlaylistDetailState.Loaded
        }
        mutableState.update { state ->
            state.copy(
                state = if (previous != null) {
                    previous.copy(
                        isRefreshing = true,
                        refreshError = null,
                        isLoadingMore = false,
                        loadMoreError = null
                    )
                } else {
                    SmartPlaylistDetailState.Loading
                },
                mutationError = null,
                deleted = false
            )
        }
        requests.launch { isCurrent ->
            try {
                val playlist = breadthGateway.smartPlaylist(playlistId)
                if (!isCurrent()) return@launch
                val page = breadthGateway.smartPlaylistItems(
                    id = playlistId,
                    offset = 0L,
                    limit = PAGE_SIZE
                )
                if (!isCurrent()) return@launch
                val header = mapper.header(playlist, lookups)
                val pageResult = page.offsetPage(requestedOffset = 0)
                mutableState.update { state ->
                    if (state.playlistId != playlistId) return@update state
                    state.copy(
                        title = header.name,
                        state = SmartPlaylistDetailState.Loaded(
                            header = header,
                            entries = page.items.mapNotNull(mapper::libraryEntry)
                                .firstDistinctEntries(),
                            total = page.total,
                            nextOffset = pageResult.nextOffsetInt,
                            hasMore = pageResult.hasMore
                        )
                    )
                }
                startLookups(playlist)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (!isCurrent()) return@launch
                when {
                    error is MarinerError.Unauthorized -> {
                        requests.unauthorized()
                        mutableState.update { it.copy(state = SmartPlaylistDetailState.Loading) }
                    }
                    previous != null -> {
                        mutableState.update { state ->
                            val latest = state.state as? SmartPlaylistDetailState.Loaded
                                ?: previous
                            state.copy(
                                state = latest.copy(
                                    isRefreshing = false,
                                    refreshError = context.getString(
                                        R.string.smartPlaylists_detailRefreshFailed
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
                                state = SmartPlaylistDetailState.Error(
                                    errorMessages.discoveryMessage(error)
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    private fun startLookups(playlist: SmartPlaylistResponse) {
        requests.launch { isCurrent ->
            val resolved = resolveSmartPlaylistLookupNames(
                breadthGateway = breadthGateway,
                mapper = mapper,
                rules = listOf(playlist.rules),
                existing = lookups,
                isCurrent = isCurrent,
                onUnauthorized = requests::unauthorized
            ) ?: return@launch
            if (!isCurrent()) return@launch
            lookups = resolved
            val header = mapper.header(playlist, lookups)
            mutableState.update { state ->
                val loaded = state.state as? SmartPlaylistDetailState.Loaded
                    ?: return@update state
                state.copy(state = loaded.copy(header = header))
            }
        }
    }

    private companion object {
        const val PAGE_SIZE = 20L
    }
}
