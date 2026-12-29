package blue.mariner.mariner.smartplaylists

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.SmartPlaylistRequest
import blue.mariner.mariner.discovery.DiscoveryBreadthGateway
import blue.mariner.mariner.discovery.DiscoveryBreadthRequests
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.session.SessionGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Owns smart-playlist listing, rename and delete mutations. */
@HiltViewModel
class SmartPlaylistsViewModel @Inject constructor(
    private val breadthGateway: DiscoveryBreadthGateway,
    sessionGateway: SessionGateway,
    private val mapper: SmartPlaylistUiMapper,
    private val errorMessages: MarinerErrorMessages,
    private val changeSignal: SmartPlaylistChangeSignal,
    @ApplicationContext private val context: Context
) : ViewModel() {
    private val mutableState = MutableStateFlow(SmartPlaylistsUiState())
    val uiState: StateFlow<SmartPlaylistsUiState> = mutableState.asStateFlow()

    private var lookups = SmartPlaylistLookupNames()
    private val requests = DiscoveryBreadthRequests(viewModelScope, sessionGateway) {
        lookups = SmartPlaylistLookupNames()
        mutableState.value = SmartPlaylistsUiState()
    }

    init {
        viewModelScope.launch {
            changeSignal.revision.collect { revision ->
                if (revision == 0L) return@collect
                val idle = mutableState.first { !it.isMutating }
                if (idle.state is SmartPlaylistsState.Loaded) startLoad(resetContent = false)
            }
        }
    }

    fun load() = startLoad(resetContent = true)

    fun retry() = startLoad(resetContent = true)

    fun refresh() = startLoad(resetContent = false)

    fun rename(playlistId: String, name: String) {
        val trimmed = name.trim()
        if (playlistId.isBlank() || trimmed.isEmpty() || mutableState.value.isMutating) return
        beginMutation()
        requests.launch { isCurrent ->
            try {
                val existing = breadthGateway.smartPlaylist(playlistId)
                if (!isCurrent()) return@launch
                val request = SmartPlaylistRequest(
                    name = trimmed,
                    rules = existing.rules,
                    sorts = parseSortTokens(existing.sorts)
                )
                val updated = breadthGateway.updateSmartPlaylist(playlistId, request)
                if (!isCurrent()) return@launch
                val mapped = mapper.smartPlaylist(updated, lookups)
                mutableState.update { state ->
                    val loaded = state.state as? SmartPlaylistsState.Loaded
                    state.copy(
                        state = loaded?.copy(
                            playlists = loaded.playlists.map { item ->
                                if (item.id == playlistId) mapped else item
                            }
                        ) ?: state.state,
                        isMutating = false,
                        mutationError = null
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (!isCurrent()) return@launch
                finishMutationError(error, context.getString(R.string.smartPlaylists_renameFailed))
            }
        }
    }

    fun delete(playlistId: String) {
        if (playlistId.isBlank() || mutableState.value.isMutating) return
        beginMutation()
        requests.launch { isCurrent ->
            try {
                breadthGateway.deleteSmartPlaylist(playlistId)
                if (!isCurrent()) return@launch
                mutableState.update { state ->
                    val loaded = state.state as? SmartPlaylistsState.Loaded
                    state.copy(
                        state = loaded?.copy(
                            playlists = loaded.playlists.filterNot { it.id == playlistId }
                        ) ?: state.state,
                        isMutating = false,
                        mutationError = null
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (!isCurrent()) return@launch
                finishMutationError(error, context.getString(R.string.smartPlaylists_deleteFailed))
            }
        }
    }

    private fun startLoad(resetContent: Boolean) {
        if (mutableState.value.isMutating) return
        requests.cancelAll()
        val previous = if (resetContent) {
            null
        } else {
            mutableState.value.state as? SmartPlaylistsState.Loaded
        }
        mutableState.value = SmartPlaylistsUiState(
            state = if (previous != null) {
                previous.copy(isRefreshing = true, refreshError = null)
            } else {
                SmartPlaylistsState.Loading
            }
        )
        requests.launch { isCurrent ->
            try {
                val playlists = breadthGateway.smartPlaylists()
                if (!isCurrent()) return@launch
                val resolved = resolveSmartPlaylistLookupNames(
                    breadthGateway = breadthGateway,
                    mapper = mapper,
                    rules = playlists.map { it.rules },
                    existing = lookups,
                    isCurrent = isCurrent,
                    onUnauthorized = requests::unauthorized
                ) ?: return@launch
                if (!isCurrent()) return@launch
                lookups = resolved
                mutableState.value = SmartPlaylistsUiState(
                    state = SmartPlaylistsState.Loaded(
                        playlists = playlists.map { mapper.smartPlaylist(it, lookups) }
                    )
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (!isCurrent()) return@launch
                when {
                    error is MarinerError.Unauthorized -> {
                        requests.unauthorized()
                        mutableState.value = SmartPlaylistsUiState(
                            state = SmartPlaylistsState.Loading
                        )
                    }
                    previous != null -> {
                        val latest = mutableState.value.state as? SmartPlaylistsState.Loaded
                            ?: previous
                        mutableState.value = SmartPlaylistsUiState(
                            state = latest.copy(
                                isRefreshing = false,
                                refreshError = context.getString(
                                    R.string.smartPlaylists_refreshFailed
                                )
                            )
                        )
                    }
                    else -> {
                        mutableState.value = SmartPlaylistsUiState(
                            state = SmartPlaylistsState.Error(
                                errorMessages.discoveryMessage(error)
                            )
                        )
                    }
                }
            }
        }
    }

    private fun beginMutation() {
        requests.cancelAll()
        mutableState.update {
            val loaded = it.state as? SmartPlaylistsState.Loaded
            it.copy(
                state = loaded?.copy(isRefreshing = false) ?: it.state,
                isMutating = true,
                mutationError = null
            )
        }
    }

    private fun finishMutationError(error: MarinerError, fallback: String) {
        if (error is MarinerError.Unauthorized) {
            requests.unauthorized()
            mutableState.update { it.copy(isMutating = false) }
        } else {
            mutableState.update { it.copy(isMutating = false, mutationError = fallback) }
        }
    }
}
