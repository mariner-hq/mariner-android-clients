package blue.mariner.mariner.collections

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.discovery.DiscoveryBreadthGateway
import blue.mariner.mariner.discovery.DiscoveryBreadthMapper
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

/** Owns collection list loading and create, rename and delete mutations. */
@HiltViewModel
class CollectionsViewModel @Inject constructor(
    private val breadthGateway: DiscoveryBreadthGateway,
    private val sessionGateway: SessionGateway,
    private val mapper: DiscoveryBreadthMapper,
    private val errorMessages: MarinerErrorMessages,
    @ApplicationContext private val context: Context
) : ViewModel() {
    private val mutableState = MutableStateFlow(CollectionsUiState())
    val uiState: StateFlow<CollectionsUiState> = mutableState.asStateFlow()

    private var observedAccount: AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)
    private var generation: Long = 0L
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
    }

    fun load() = startLoad(resetContent = true)

    fun retry() = startLoad(resetContent = true)

    fun refresh() = startLoad(resetContent = false)

    fun create(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || mutableState.value.isMutating) return
        mutate(R.string.collections_createFailed) { client ->
            client.createCollection(trimmed)
        }
    }

    fun rename(collectionId: String, name: String) {
        val trimmed = name.trim()
        if (collectionId.isBlank() || trimmed.isEmpty() || mutableState.value.isMutating) return
        mutate(R.string.collections_renameFailed) { client ->
            client.updateCollection(collectionId, trimmed)
        }
    }

    fun delete(collectionId: String) {
        if (collectionId.isBlank() || mutableState.value.isMutating) return
        val operation = beginMutation()
        val account = currentAccount()
        mutationJob = viewModelScope.launch {
            try {
                breadthGateway.deleteCollection(collectionId)
                if (!isCurrent(operation, account)) return@launch
                mutableState.update { state ->
                    val loaded = state.state as? CollectionsState.Loaded
                    state.copy(
                        state = loaded?.copy(
                            collections = loaded.collections.filterNot { it.id == collectionId }
                        ) ?: state.state,
                        isMutating = false,
                        mutationError = null
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (!isCurrent(operation, account)) return@launch
                finishMutationError(
                    error,
                    context.getString(R.string.collections_deleteFailed)
                )
            }
        }
    }

    private fun mutate(
        failureRes: Int,
        action: suspend (
            DiscoveryBreadthGateway
        ) -> blue.mariner.mariner.core.api.CollectionResponse
    ) {
        val operation = beginMutation()
        val account = currentAccount()
        mutationJob = viewModelScope.launch {
            try {
                val response = action(breadthGateway)
                if (!isCurrent(operation, account)) return@launch
                val mapped = mapper.collection(response)
                mutableState.update { state ->
                    val loaded = state.state as? CollectionsState.Loaded
                    val updated = if (loaded == null) {
                        listOf(mapped)
                    } else if (loaded.collections.any { it.id == mapped.id }) {
                        loaded.collections.map { if (it.id == mapped.id) mapped else it }
                    } else {
                        loaded.collections + mapped
                    }
                    state.copy(
                        state = CollectionsState.Loaded(collections = updated),
                        isMutating = false,
                        mutationError = null
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (!isCurrent(operation, account)) return@launch
                finishMutationError(error, context.getString(failureRes))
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

    private fun startLoad(resetContent: Boolean) {
        val operation = ++generation
        loadJob?.cancel()
        val previous = if (resetContent) {
            null
        } else {
            mutableState.value.state as? CollectionsState.Loaded
        }
        if (previous != null) {
            mutableState.value = CollectionsUiState(
                state = previous.copy(isRefreshing = true, refreshError = null)
            )
        } else {
            mutableState.value = CollectionsUiState(state = CollectionsState.Loading)
        }
        loadJob = viewModelScope.launch {
            try {
                val collections = breadthGateway.collections()
                if (operation != generation) return@launch
                mutableState.value = CollectionsUiState(
                    state = CollectionsState.Loaded(
                        collections = collections.map(mapper::collection)
                    )
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != generation) return@launch
                when {
                    error is MarinerError.Unauthorized -> {
                        handleUnauthorizedOnce()
                        mutableState.value = CollectionsUiState(
                            state = CollectionsState.Loading
                        )
                    }
                    previous != null -> {
                        val latest = mutableState.value.state as? CollectionsState.Loaded
                            ?: previous
                        mutableState.value = CollectionsUiState(
                            state = latest.copy(
                                isRefreshing = false,
                                refreshError = context.getString(R.string.collections_refreshFailed)
                            )
                        )
                    }
                    else -> {
                        mutableState.value = CollectionsUiState(
                            state = CollectionsState.Error(
                                errorMessages.discoveryMessage(error)
                            )
                        )
                    }
                }
            }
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
        unauthorizedHandled = false
        mutableState.value = CollectionsUiState()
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
