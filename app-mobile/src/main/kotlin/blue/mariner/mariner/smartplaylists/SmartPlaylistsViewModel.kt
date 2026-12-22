package blue.mariner.mariner.smartplaylists

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.SmartPlaylistRequest
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.discovery.DiscoveryBreadthGateway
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

/** Owns smart-playlist listing, rename and delete mutations. */
@HiltViewModel
class SmartPlaylistsViewModel @Inject constructor(
    private val breadthGateway: DiscoveryBreadthGateway,
    private val sessionGateway: SessionGateway,
    private val mapper: SmartPlaylistUiMapper,
    private val errorMessages: MarinerErrorMessages,
    private val changeSignal: SmartPlaylistChangeSignal,
    @ApplicationContext private val context: Context
) : ViewModel() {
    private val mutableState = MutableStateFlow(SmartPlaylistsUiState())
    val uiState: StateFlow<SmartPlaylistsUiState> = mutableState.asStateFlow()

    private var observedAccount: AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)
    private var generation: Long = 0L
    private var lookups = SmartPlaylistLookupNames()
    private var loadJob: Job? = null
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
        viewModelScope.launch {
            changeSignal.revision.collect { revision ->
                if (revision > 0L && mutableState.value.state is SmartPlaylistsState.Loaded) {
                    startLoad(resetContent = false)
                }
            }
        }
    }

    fun load() = startLoad(resetContent = true)

    fun retry() = startLoad(resetContent = true)

    fun refresh() = startLoad(resetContent = false)

    fun rename(playlistId: String, name: String) {
        val trimmed = name.trim()
        if (playlistId.isBlank() || trimmed.isEmpty() || mutableState.value.isMutating) return
        val operation = beginMutation()
        val account = currentAccount()
        mutationJob = viewModelScope.launch {
            try {
                val existing = breadthGateway.smartPlaylist(playlistId)
                val request = SmartPlaylistRequest(
                    name = trimmed,
                    rules = existing.rules,
                    sorts = parseSortTokens(existing.sorts)
                )
                val updated = breadthGateway.updateSmartPlaylist(playlistId, request)
                if (!isCurrent(operation, account)) return@launch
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
                if (!isCurrent(operation, account)) return@launch
                finishMutationError(error, context.getString(R.string.smartPlaylists_renameFailed))
            }
        }
    }

    fun delete(playlistId: String) {
        if (playlistId.isBlank() || mutableState.value.isMutating) return
        val operation = beginMutation()
        val account = currentAccount()
        mutationJob = viewModelScope.launch {
            try {
                breadthGateway.deleteSmartPlaylist(playlistId)
                if (!isCurrent(operation, account)) return@launch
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
                if (!isCurrent(operation, account)) return@launch
                finishMutationError(error, context.getString(R.string.smartPlaylists_deleteFailed))
            }
        }
    }

    private fun startLoad(resetContent: Boolean) {
        val operation = ++generation
        val account = currentAccount()
        loadJob?.cancel()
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
        loadJob = viewModelScope.launch {
            try {
                val playlists = breadthGateway.smartPlaylists()
                if (!isCurrent(operation, account)) return@launch
                val resolved = resolveSmartPlaylistLookupNames(
                    breadthGateway = breadthGateway,
                    mapper = mapper,
                    rules = playlists.map { it.rules },
                    existing = lookups,
                    isCurrent = { isCurrent(operation, account) },
                    onUnauthorized = ::handleUnauthorizedOnce
                ) ?: return@launch
                if (!isCurrent(operation, account)) return@launch
                lookups = resolved
                mutableState.value = SmartPlaylistsUiState(
                    state = SmartPlaylistsState.Loaded(
                        playlists = playlists.map { mapper.smartPlaylist(it, lookups) }
                    )
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (!isCurrent(operation, account)) return@launch
                when {
                    error is MarinerError.Unauthorized -> {
                        handleUnauthorizedOnce()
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

    private fun beginMutation(): Long {
        val operation = ++generation
        loadJob?.cancel()
        loadJob = null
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

    private fun currentAccount(): AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)

    private fun isCurrent(operation: Long, account: AccountIdentity?): Boolean =
        operation == generation && currentAccount() == account

    private fun resetForSessionChange() {
        generation += 1
        loadJob?.cancel()
        mutationJob?.cancel()
        loadJob = null
        mutationJob = null
        lookups = SmartPlaylistLookupNames()
        unauthorizedHandled = false
        mutableState.value = SmartPlaylistsUiState()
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
}
