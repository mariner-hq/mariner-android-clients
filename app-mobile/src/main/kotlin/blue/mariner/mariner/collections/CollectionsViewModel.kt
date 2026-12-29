package blue.mariner.mariner.collections

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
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

/** Owns collection list loading and create, rename and delete mutations. */
@HiltViewModel
class CollectionsViewModel @Inject constructor(
    private val breadthGateway: DiscoveryBreadthGateway,
    sessionGateway: SessionGateway,
    private val mapper: DiscoveryBreadthMapper,
    private val errorMessages: MarinerErrorMessages,
    @ApplicationContext private val context: Context
) : ViewModel() {
    private val mutableState = MutableStateFlow(CollectionsUiState())
    val uiState: StateFlow<CollectionsUiState> = mutableState.asStateFlow()

    private val requests = CollectionRequests(viewModelScope, sessionGateway) {
        mutableState.value = CollectionsUiState()
    }

    fun load() = startLoad(resetContent = true)

    fun retry() = startLoad(resetContent = true)

    fun refresh() = startLoad(resetContent = false)

    fun create(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        mutate(
            R.string.collections_createFailed,
            { breadthGateway.createCollection(trimmed) }
        ) { rows, created -> rows.upsert(mapper.collection(created)) }
    }

    fun rename(collectionId: String, name: String) {
        val trimmed = name.trim()
        if (collectionId.isBlank() || trimmed.isEmpty()) return
        mutate(
            R.string.collections_renameFailed,
            { breadthGateway.updateCollection(collectionId, trimmed) }
        ) { rows, updated -> rows.upsert(mapper.collection(updated)) }
    }

    fun delete(collectionId: String) {
        if (collectionId.isBlank()) return
        mutate(
            R.string.collections_deleteFailed,
            { breadthGateway.deleteCollection(collectionId) }
        ) { rows, _ -> rows.filterNot { it.id == collectionId } }
    }

    private fun <T> mutate(
        failureRes: Int,
        request: suspend () -> T,
        apply: (List<CollectionUi>, T) -> List<CollectionUi>
    ) {
        if (mutableState.value.isMutating) return
        requests.cancelRead()
        mutableState.update {
            val loaded = it.state as? CollectionsState.Loaded
            it.copy(
                state = loaded?.copy(isRefreshing = false) ?: it.state,
                isMutating = true,
                mutationError = null
            )
        }
        requests.launch(
            request = request,
            success = { result ->
                val loaded = mutableState.value.state as? CollectionsState.Loaded
                val rows = apply(loaded?.collections.orEmpty(), result)
                mutableState.value = CollectionsUiState(state = CollectionsState.Loaded(rows))
            },
            failure = { error ->
                val message = if (error is MarinerError.Unauthorized) {
                    null
                } else {
                    context.getString(failureRes)
                }
                mutableState.update { it.copy(isMutating = false, mutationError = message) }
            }
        )
    }

    private fun startLoad(resetContent: Boolean) {
        if (mutableState.value.isMutating) return
        val previous = (mutableState.value.state as? CollectionsState.Loaded)
            ?.takeUnless { resetContent }
        mutableState.value = CollectionsUiState(
            state = previous?.copy(isRefreshing = true, refreshError = null)
                ?: CollectionsState.Loading
        )
        requests.read(
            request = { breadthGateway.collections() },
            success = { collections ->
                mutableState.value = CollectionsUiState(
                    state = CollectionsState.Loaded(collections.map(mapper::collection))
                )
            },
            failure = { error ->
                val content = when {
                    error is MarinerError.Unauthorized -> CollectionsState.Loading
                    previous != null -> previous.copy(
                        isRefreshing = false,
                        refreshError = context.getString(R.string.collections_refreshFailed)
                    )
                    else -> CollectionsState.Error(errorMessages.discoveryMessage(error))
                }
                mutableState.value = CollectionsUiState(state = content)
            }
        )
    }
}
