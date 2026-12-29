package blue.mariner.mariner.collections

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.AddCollectionItemRequest
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.discovery.DiscoveryBreadthGateway
import blue.mariner.mariner.discovery.DiscoveryBreadthMapper
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.session.SessionGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Owns the membership-probed collection picker and add/remove/create flows. */
@HiltViewModel
class AddToCollectionViewModel @Inject constructor(
    private val breadthGateway: DiscoveryBreadthGateway,
    sessionGateway: SessionGateway,
    private val mapper: DiscoveryBreadthMapper,
    private val errorMessages: MarinerErrorMessages,
    @ApplicationContext private val context: Context
) : ViewModel() {
    private val mutableState = MutableStateFlow(AddToCollectionUiState())
    val uiState: StateFlow<AddToCollectionUiState> = mutableState.asStateFlow()

    private val requests = CollectionRequests(viewModelScope, sessionGateway) {
        mutableState.value = AddToCollectionUiState()
    }

    fun load(kind: CollectionTargetKind, targetId: String, title: String) {
        if (targetId.isBlank()) return
        val target = CollectionTarget(kind = kind, id = targetId, title = title)
        if (mutableState.value.target == target &&
            mutableState.value.state is AddToCollectionState.Loaded
        ) {
            return
        }
        requests.cancelAll()
        mutableState.value = AddToCollectionUiState(
            target = target,
            state = AddToCollectionState.Loading
        )
        startLoad(target)
    }

    fun retry() {
        val target = mutableState.value.target ?: return
        if (mutableState.value.busyCollectionIds.isNotEmpty()) return
        mutableState.update { it.copy(state = AddToCollectionState.Loading) }
        startLoad(target)
    }

    fun onNewNameChange(value: String) {
        mutableState.update { it.copy(newName = value, mutationError = null) }
    }

    fun toggle(collection: CollectionUi) {
        val state = mutableState.value
        val target = state.target ?: return
        val loaded = state.state as? AddToCollectionState.Loaded ?: return
        val id = collection.id
        if (id in state.busyCollectionIds || state.isCreating) return
        val row = loaded.collections.firstOrNull { it.id == id } ?: return
        val removing = row.containsTarget == true
        mutableState.update {
            it.copy(
                busyCollectionIds = it.busyCollectionIds + id,
                collectionErrors = it.collectionErrors - id,
                mutationError = null
            )
        }
        requests.launch(
            request = {
                if (removing) {
                    breadthGateway.removeCollectionItem(id, target.id)
                } else {
                    breadthGateway.addCollectionItem(id, target.request())
                }
            },
            success = {
                val count = if (removing) {
                    (row.itemCount - 1).coerceAtLeast(0)
                } else {
                    row.itemCount + 1
                }
                val updated = row.withMembership(!removing, count)
                mutableState.update {
                    it.withRow(updated).copy(busyCollectionIds = it.busyCollectionIds - id)
                }
            },
            failure = { error ->
                mutableState.update {
                    val errors = if (error is MarinerError.Unauthorized) {
                        it.collectionErrors
                    } else {
                        val message = context.getString(R.string.addToCollection_toggleFailed)
                        it.collectionErrors + (id to message)
                    }
                    it.copy(
                        busyCollectionIds = it.busyCollectionIds - id,
                        collectionErrors = errors
                    )
                }
            }
        )
    }

    fun createAndAdd() {
        val state = mutableState.value
        val target = state.target ?: return
        val name = state.newName.trim()
        if (state.isCreating || name.isEmpty()) return
        mutableState.update { it.copy(isCreating = true, mutationError = null) }
        requests.launch(
            request = { breadthGateway.createCollection(name) },
            success = { addCreated(target, mapper.collection(it)) },
            failure = { error ->
                val message = if (error is MarinerError.Unauthorized) {
                    null
                } else {
                    context.getString(R.string.addToCollection_createFailed)
                }
                mutableState.update { it.copy(isCreating = false, mutationError = message) }
            }
        )
    }

    private fun addCreated(target: CollectionTarget, created: CollectionUi) {
        requests.launch(
            request = { breadthGateway.addCollectionItem(created.id, target.request()) },
            success = { finishCreate(created.withMembership(true, 1), null) },
            failure = { error ->
                if (error is MarinerError.Unauthorized) {
                    mutableState.update { it.copy(isCreating = false) }
                } else {
                    // Creation succeeded. Keep the empty row so only membership needs retrying.
                    finishCreate(
                        created.copy(containsTarget = false),
                        context.getString(R.string.addToCollection_toggleFailed)
                    )
                }
            }
        )
    }

    private fun finishCreate(row: CollectionUi, error: String?) {
        mutableState.update {
            it.withRow(row).copy(isCreating = false, newName = "", mutationError = error)
        }
        if (mutableState.value.state !is AddToCollectionState.Loaded) retry()
    }

    private fun AddToCollectionUiState.withRow(row: CollectionUi): AddToCollectionUiState {
        val loaded = state as? AddToCollectionState.Loaded ?: return this
        return copy(state = loaded.copy(collections = loaded.collections.upsert(row)))
    }

    private fun CollectionUi.withMembership(contains: Boolean, count: Long) = copy(
        itemCount = count,
        containsTarget = contains,
        itemCountLabel = context.getString(R.string.common_itemCount, count)
    )

    private fun startLoad(target: CollectionTarget) {
        requests.read(
            request = {
                when (target.kind) {
                    CollectionTargetKind.Item -> breadthGateway.collections(
                        containsItemId = target.id
                    )
                    CollectionTargetKind.Show -> breadthGateway.collections(
                        containsShowId = target.id
                    )
                }
            },
            success = { rows ->
                val loaded = AddToCollectionState.Loaded(rows.map(mapper::collection))
                mutableState.update { it.copy(state = loaded) }
            },
            failure = { error ->
                val content = if (error is MarinerError.Unauthorized) {
                    AddToCollectionState.Loading
                } else {
                    AddToCollectionState.Error(errorMessages.discoveryMessage(error))
                }
                mutableState.update { it.copy(state = content) }
            }
        )
    }

    private fun CollectionTarget.request(): AddCollectionItemRequest = when (kind) {
        CollectionTargetKind.Item -> AddCollectionItemRequest(mediaItemId = id)
        CollectionTargetKind.Show -> AddCollectionItemRequest(showId = id)
    }
}
