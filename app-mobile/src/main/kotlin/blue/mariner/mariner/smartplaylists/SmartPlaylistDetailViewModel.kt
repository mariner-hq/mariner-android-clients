package blue.mariner.mariner.smartplaylists

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PaginatedLibraryEntries
import blue.mariner.mariner.core.api.SmartPlaylistResponse
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.discovery.DiscoveryBreadthGateway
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

/** Loads a smart playlist header, lookups and paginated evaluated results. */
@HiltViewModel
class SmartPlaylistDetailViewModel @Inject constructor(
    private val breadthGateway: DiscoveryBreadthGateway,
    private val sessionGateway: SessionGateway,
    private val mapper: SmartPlaylistUiMapper,
    private val errorMessages: MarinerErrorMessages,
    private val changeSignal: SmartPlaylistChangeSignal,
    @ApplicationContext private val context: Context
) : ViewModel() {
    private val mutableState = MutableStateFlow(SmartPlaylistDetailUiState())
    val uiState: StateFlow<SmartPlaylistDetailUiState> = mutableState.asStateFlow()

    private var observedAccount: AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)
    private var generation: Long = 0L
    private var lookupGeneration: Long = 0L
    private var currentId: String? = null
    private var currentTitle: String = ""
    private var rawPlaylist: SmartPlaylistResponse? = null
    private var lookups = SmartPlaylistLookupNames()
    private var loadJob: Job? = null
    private var loadMoreJob: Job? = null
    private var lookupJob: Job? = null
    private var deleteJob: Job? = null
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
        currentId = playlistId
        currentTitle = name
        rawPlaylist = null
        lookups = SmartPlaylistLookupNames()
        startFirstPage(resetContent = true)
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
        if (currentId != null && mutableState.value.state is SmartPlaylistDetailState.Loaded) {
            startFirstPage(resetContent = false)
        }
    }

    fun loadMore() {
        val playlistId = currentId ?: return
        val loaded = mutableState.value.state as? SmartPlaylistDetailState.Loaded ?: return
        if (!loaded.hasMore || loaded.isLoadingMore || loaded.isRefreshing) return
        val operation = generation
        val requestedOffset = loaded.nextOffset
        loadMoreJob?.cancel()
        mutableState.update {
            val current = it.state as? SmartPlaylistDetailState.Loaded ?: return@update it
            it.copy(
                state = current.copy(isLoadingMore = true, loadMoreError = null)
            )
        }
        loadMoreJob = viewModelScope.launch {
            try {
                val page = breadthGateway.smartPlaylistItems(
                    id = playlistId,
                    offset = requestedOffset.toLong(),
                    limit = PAGE_SIZE
                )
                if (operation != generation) return@launch
                val current = mutableState.value.state as? SmartPlaylistDetailState.Loaded
                    ?: return@launch
                val pageResult = pageState(page, requestedOffset)
                mutableState.update { state ->
                    val latest = state.state as? SmartPlaylistDetailState.Loaded
                        ?: return@update state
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
        val operation = ++generation
        loadJob?.cancel()
        loadMoreJob?.cancel()
        val account = currentAccount()
        mutableState.update { it.copy(isMutating = true, mutationError = null) }
        deleteJob = viewModelScope.launch {
            try {
                breadthGateway.deleteSmartPlaylist(playlistId)
                if (operation != generation || currentAccount() != account) return@launch
                mutableState.update {
                    it.copy(isMutating = false, mutationError = null, deleted = true)
                }
                changeSignal.notifyChanged()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != generation || currentAccount() != account) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorizedOnce()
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
        val playlistId = currentId ?: return
        val operation = ++generation
        loadJob?.cancel()
        loadMoreJob?.cancel()
        lookupJob?.cancel()
        loadMoreJob = null
        val previous = if (resetContent) {
            null
        } else {
            mutableState.value.state as? SmartPlaylistDetailState.Loaded
        }
        mutableState.update { state ->
            state.copy(
                playlistId = playlistId,
                title = state.title.ifBlank { currentTitle },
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
        loadJob = viewModelScope.launch {
            try {
                val playlist = breadthGateway.smartPlaylist(playlistId)
                val page = breadthGateway.smartPlaylistItems(
                    id = playlistId,
                    offset = 0L,
                    limit = PAGE_SIZE
                )
                if (operation != generation) return@launch
                rawPlaylist = playlist
                val header = mapper.header(playlist, lookups)
                val pageResult = pageState(page, requestedOffset = 0)
                mutableState.update { state ->
                    if (state.playlistId != playlistId) return@update state
                    state.copy(
                        title = header.name,
                        state = SmartPlaylistDetailState.Loaded(
                            header = header,
                            entries = page.items.mapNotNull(mapper::libraryEntry)
                                .firstDistinctEntries(),
                            total = page.total,
                            nextOffset = pageResult.nextOffset,
                            hasMore = pageResult.hasMore
                        )
                    )
                }
                startLookups(playlist, operation)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != generation) return@launch
                when {
                    error is MarinerError.Unauthorized -> {
                        handleUnauthorizedOnce()
                        mutableState.update { it.copy(state = SmartPlaylistDetailState.Loading) }
                    }
                    previous != null -> {
                        mutableState.update { state ->
                            state.copy(
                                state = previous.copy(
                                    isRefreshing = false,
                                    refreshError = context.getString(
                                        R.string.smartPlaylists_detailRefreshFailed
                                    )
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

    private fun startLookups(playlist: SmartPlaylistResponse, operation: Long) {
        val lookupOp = ++lookupGeneration
        val account = currentAccount()
        lookupJob = viewModelScope.launch {
            try {
                val genres = breadthGateway.genres()
                if (!isCurrentLookup(lookupOp, operation, account)) return@launch
                val genreChoices = mapper.genreChoices(genres)
                val libraryChoices = try {
                    mapper.libraryChoices(breadthGateway.libraries())
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: MarinerError) {
                    if (error is MarinerError.Unauthorized) {
                        handleUnauthorizedOnce()
                        return@launch
                    }
                    emptyList()
                }
                if (!isCurrentLookup(lookupOp, operation, account)) return@launch
                val personIds = SmartPlaylistRuleSummary.personIds(playlist.rules)
                val personNames = HashMap<String, String>()
                for (id in personIds) {
                    if (!isCurrentLookup(lookupOp, operation, account)) return@launch
                    try {
                        val person = breadthGateway.person(id)
                        personNames[id] = mapper.personChoice(person).label
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (error: MarinerError) {
                        if (error is MarinerError.Unauthorized) {
                            handleUnauthorizedOnce()
                            return@launch
                        }
                    }
                }
                if (!isCurrentLookup(lookupOp, operation, account)) return@launch
                lookups = SmartPlaylistLookupNames(
                    genreNames = genreChoices.associate { it.id to it.label },
                    libraryNames = libraryChoices.associate { it.id to it.label },
                    personNames = personNames
                )
                val header = rawPlaylist?.let { mapper.header(it, lookups) }
                if (header != null) {
                    mutableState.update { state ->
                        val loaded = state.state as? SmartPlaylistDetailState.Loaded
                            ?: return@update state
                        state.copy(state = loaded.copy(header = header))
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (error is MarinerError.Unauthorized) handleUnauthorizedOnce()
            }
        }
    }

    private fun isCurrentLookup(
        lookupOp: Long,
        operation: Long,
        account: AccountIdentity?
    ): Boolean = lookupOp == lookupGeneration &&
        operation == generation &&
        currentAccount() == account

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

    private fun resetForSessionChange() {
        generation += 1
        lookupGeneration += 1
        loadJob?.cancel()
        loadMoreJob?.cancel()
        lookupJob?.cancel()
        deleteJob?.cancel()
        loadJob = null
        loadMoreJob = null
        lookupJob = null
        deleteJob = null
        currentId = null
        currentTitle = ""
        rawPlaylist = null
        lookups = SmartPlaylistLookupNames()
        unauthorizedHandled = false
        mutableState.value = SmartPlaylistDetailUiState()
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
