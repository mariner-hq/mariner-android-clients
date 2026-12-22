package blue.mariner.mariner.collections

import blue.mariner.mariner.discovery.DiscoveryEntryUi

/** Which server collection member target a picker is editing. */
enum class CollectionTargetKind {
    Item,
    Show
}

/** Immutable add-to-collection target carried by the navigation route. */
data class CollectionTarget(val kind: CollectionTargetKind, val id: String, val title: String)

/** One localized collection row. */
data class CollectionUi(
    val id: String,
    val name: String,
    val itemCount: Long,
    val containsTarget: Boolean? = null,
    val itemCountLabel: String
)

/** Collections overview state. */
sealed interface CollectionsState {
    data object Loading : CollectionsState

    data class Error(val message: String) : CollectionsState

    data class Loaded(
        val collections: List<CollectionUi> = emptyList(),
        val isRefreshing: Boolean = false,
        val refreshError: String? = null
    ) : CollectionsState
}

/** Immutable collections screen state. */
data class CollectionsUiState(
    val state: CollectionsState = CollectionsState.Loading,
    val isMutating: Boolean = false,
    val mutationError: String? = null
)

/** Collection detail content and paging state. */
sealed interface CollectionDetailState {
    data object Loading : CollectionDetailState

    data class Error(val message: String) : CollectionDetailState

    data class Loaded(
        val entries: List<DiscoveryEntryUi> = emptyList(),
        val total: Long = 0,
        val nextOffset: Int = 0,
        val hasMore: Boolean = false,
        val isRefreshing: Boolean = false,
        val refreshError: String? = null,
        val isLoadingMore: Boolean = false,
        val loadMoreError: String? = null
    ) : CollectionDetailState
}

/** Immutable collection detail state including per-entry removal and collection mutations. */
data class CollectionDetailUiState(
    val collectionId: String = "",
    val collectionName: String = "",
    val state: CollectionDetailState = CollectionDetailState.Loading,
    val removingEntryIds: Set<String> = emptySet(),
    val removeErrors: Map<String, String> = emptyMap(),
    val isMutating: Boolean = false,
    val mutationError: String? = null,
    val deleted: Boolean = false
)

/** Add-to-collection picker state. */
sealed interface AddToCollectionState {
    data object Loading : AddToCollectionState

    data class Error(val message: String) : AddToCollectionState

    data class Loaded(val collections: List<CollectionUi> = emptyList()) : AddToCollectionState
}

/** Immutable add-to-collection screen state. */
data class AddToCollectionUiState(
    val target: CollectionTarget? = null,
    val state: AddToCollectionState = AddToCollectionState.Loading,
    val busyCollectionIds: Set<String> = emptySet(),
    val collectionErrors: Map<String, String> = emptyMap(),
    val newName: String = "",
    val isCreating: Boolean = false,
    val mutationError: String? = null
)
