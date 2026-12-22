package blue.mariner.mariner.collections

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.AddCollectionItemRequest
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

/** Owns the membership-probed collection picker and add/remove/create flows. */
@HiltViewModel
class AddToCollectionViewModel @Inject constructor(
    private val breadthGateway: DiscoveryBreadthGateway,
    private val sessionGateway: SessionGateway,
    private val mapper: DiscoveryBreadthMapper,
    private val errorMessages: MarinerErrorMessages,
    @ApplicationContext private val context: Context
) : ViewModel() {
    private val mutableState = MutableStateFlow(AddToCollectionUiState())
    val uiState: StateFlow<AddToCollectionUiState> = mutableState.asStateFlow()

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

    fun load(kind: CollectionTargetKind, targetId: String, title: String) {
        if (targetId.isBlank()) return
        val target = CollectionTarget(kind = kind, id = targetId, title = title)
        if (mutableState.value.target == target &&
            mutableState.value.state is AddToCollectionState.Loaded
        ) {
            return
        }
        mutableState.value = AddToCollectionUiState(
            target = target,
            state = AddToCollectionState.Loading
        )
        startLoad(target)
    }

    fun retry() {
        val target = mutableState.value.target ?: return
        mutableState.update { it.copy(state = AddToCollectionState.Loading) }
        startLoad(target)
    }

    fun onNewNameChange(value: String) {
        mutableState.update { it.copy(newName = value, mutationError = null) }
    }

    fun toggle(collection: CollectionUi) {
        val target = mutableState.value.target ?: return
        if (mutableState.value.busyCollectionIds.contains(collection.id)) return
        if (mutableState.value.isCreating) return
        val operation = generation
        val account = currentAccount()
        val removing = collection.containsTarget == true
        mutableState.update { state ->
            state.copy(
                busyCollectionIds = state.busyCollectionIds + collection.id,
                collectionErrors = state.collectionErrors - collection.id,
                mutationError = null
            )
        }
        viewModelScope.launch {
            try {
                if (removing) {
                    breadthGateway.removeCollectionItem(collection.id, target.id)
                } else {
                    breadthGateway.addCollectionItem(collection.id, target.request())
                }
                if (!isCurrent(operation, account)) return@launch
                mutableState.update { state ->
                    val loaded = state.state as? AddToCollectionState.Loaded
                        ?: return@update state
                    val updated = loaded.collections.map { item ->
                        if (item.id == collection.id) {
                            val count = if (removing) {
                                (item.itemCount - 1).coerceAtLeast(0)
                            } else {
                                item.itemCount + 1
                            }
                            item.copy(
                                itemCount = count,
                                containsTarget = !removing,
                                itemCountLabel = context.getString(
                                    R.string.common_itemCount,
                                    count
                                )
                            )
                        } else {
                            item
                        }
                    }
                    state.copy(
                        state = loaded.copy(collections = updated),
                        busyCollectionIds = state.busyCollectionIds - collection.id,
                        collectionErrors = state.collectionErrors - collection.id
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (!isCurrent(operation, account)) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorizedOnce()
                    mutableState.update { state ->
                        state.copy(busyCollectionIds = state.busyCollectionIds - collection.id)
                    }
                } else {
                    mutableState.update { state ->
                        state.copy(
                            busyCollectionIds = state.busyCollectionIds - collection.id,
                            collectionErrors = state.collectionErrors + (
                                collection.id to context.getString(
                                    R.string.addToCollection_toggleFailed
                                )
                                )
                        )
                    }
                }
            }
        }
    }

    fun createAndAdd() {
        val target = mutableState.value.target ?: return
        val state = mutableState.value
        if (state.isCreating) return
        val trimmed = state.newName.trim()
        if (trimmed.isEmpty()) return
        val operation = generation
        val account = currentAccount()
        mutableState.update { it.copy(isCreating = true, mutationError = null) }
        mutationJob?.cancel()
        mutationJob = viewModelScope.launch {
            try {
                val created = breadthGateway.createCollection(trimmed)
                if (!isCurrent(operation, account)) return@launch
                try {
                    breadthGateway.addCollectionItem(created.id, target.request())
                    if (!isCurrent(operation, account)) return@launch
                } catch (error: MarinerError) {
                    if (!isCurrent(operation, account)) return@launch
                    if (error is MarinerError.Unauthorized) {
                        handleUnauthorizedOnce()
                        mutableState.update { it.copy(isCreating = false) }
                        return@launch
                    }
                    val mapped = mapper.collection(created).copy(containsTarget = false)
                    insertCreated(mapped)
                    mutableState.update {
                        it.copy(
                            isCreating = false,
                            newName = "",
                            mutationError = context.getString(
                                R.string.addToCollection_toggleFailed
                            )
                        )
                    }
                    return@launch
                }
                val mapped = mapper.collection(created).copy(
                    itemCount = 1,
                    containsTarget = true,
                    itemCountLabel = context.getString(R.string.common_itemCount, 1)
                )
                insertCreated(mapped)
                mutableState.update { it.copy(isCreating = false, newName = "") }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (!isCurrent(operation, account)) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorizedOnce()
                    mutableState.update { it.copy(isCreating = false) }
                } else {
                    mutableState.update {
                        it.copy(
                            isCreating = false,
                            mutationError = context.getString(
                                R.string.addToCollection_createFailed
                            )
                        )
                    }
                }
            }
        }
    }

    private fun insertCreated(created: CollectionUi) {
        mutableState.update { state ->
            val loaded = state.state as? AddToCollectionState.Loaded
                ?: return@update state
            val collections = if (loaded.collections.any { it.id == created.id }) {
                loaded.collections.map { if (it.id == created.id) created else it }
            } else {
                loaded.collections + created
            }
            state.copy(state = loaded.copy(collections = collections))
        }
    }

    private fun startLoad(target: CollectionTarget) {
        val operation = ++generation
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            try {
                val collections = when (target.kind) {
                    CollectionTargetKind.Item -> breadthGateway.collections(
                        containsItemId = target.id
                    )
                    CollectionTargetKind.Show -> breadthGateway.collections(
                        containsShowId = target.id
                    )
                }
                if (operation != generation) return@launch
                mutableState.update { state ->
                    if (state.target != target) return@update state
                    state.copy(
                        state = AddToCollectionState.Loaded(
                            collections = collections.map(mapper::collection)
                        )
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != generation) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorizedOnce()
                    mutableState.update { it.copy(state = AddToCollectionState.Loading) }
                } else {
                    mutableState.update { state ->
                        if (state.target != target) return@update state
                        state.copy(
                            state = AddToCollectionState.Error(
                                errorMessages.discoveryMessage(error)
                            )
                        )
                    }
                }
            }
        }
    }

    private fun CollectionTarget.request(): AddCollectionItemRequest = when (kind) {
        CollectionTargetKind.Item -> AddCollectionItemRequest(mediaItemId = id)
        CollectionTargetKind.Show -> AddCollectionItemRequest(showId = id)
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
        mutableState.value = AddToCollectionUiState()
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
