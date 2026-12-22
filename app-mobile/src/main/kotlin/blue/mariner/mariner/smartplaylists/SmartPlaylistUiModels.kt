package blue.mariner.mariner.smartplaylists

import blue.mariner.mariner.discovery.DiscoveryEntryUi

/** One id/label choice in the smart-playlist editor lookups. */
data class SmartPlaylistChoiceUi(val id: String, val label: String)

/** Localized smart-playlist header shown on detail screens. */
data class SmartPlaylistHeaderUi(
    val name: String,
    val summary: String,
    val autoUpdatingNote: String
)

/** One localized smart-playlist list row. Counts are never fabricated. */
data class SmartPlaylistUi(
    val id: String,
    val name: String,
    val summary: String,
    val autoUpdating: Boolean = true
)

/** Smart playlists listing state. */
sealed interface SmartPlaylistsState {
    data object Loading : SmartPlaylistsState

    data class Error(val message: String) : SmartPlaylistsState

    data class Loaded(
        val playlists: List<SmartPlaylistUi> = emptyList(),
        val isRefreshing: Boolean = false,
        val refreshError: String? = null
    ) : SmartPlaylistsState
}

/** Immutable smart-playlists list state. */
data class SmartPlaylistsUiState(
    val state: SmartPlaylistsState = SmartPlaylistsState.Loading,
    val isMutating: Boolean = false,
    val mutationError: String? = null
)

/** Smart playlist detail header and paged result state. */
sealed interface SmartPlaylistDetailState {
    data object Loading : SmartPlaylistDetailState

    data class Error(val message: String) : SmartPlaylistDetailState

    data class Loaded(
        val header: SmartPlaylistHeaderUi,
        val entries: List<DiscoveryEntryUi> = emptyList(),
        val total: Long = 0,
        val nextOffset: Int = 0,
        val hasMore: Boolean = false,
        val isRefreshing: Boolean = false,
        val refreshError: String? = null,
        val isLoadingMore: Boolean = false,
        val loadMoreError: String? = null
    ) : SmartPlaylistDetailState
}

/** Immutable smart-playlist detail state. */
data class SmartPlaylistDetailUiState(
    val playlistId: String = "",
    val title: String = "",
    val state: SmartPlaylistDetailState = SmartPlaylistDetailState.Loading,
    val isMutating: Boolean = false,
    val mutationError: String? = null,
    val deleted: Boolean = false
)

/** Live match preview state for the editor. */
sealed interface SmartPlaylistPreviewUi {
    data object Idle : SmartPlaylistPreviewUi

    data object Loading : SmartPlaylistPreviewUi

    data class Failed(val message: String) : SmartPlaylistPreviewUi

    data class Count(val total: Long) : SmartPlaylistPreviewUi
}

/** Read-only lookup state shared by the editor controls. */
data class SmartPlaylistEditorLookups(
    val genres: List<SmartPlaylistChoiceUi> = emptyList(),
    val libraries: List<SmartPlaylistChoiceUi> = emptyList(),
    val personResults: List<SmartPlaylistChoiceUi> = emptyList(),
    val personResultsQuery: String = "",
    val personNames: Map<String, String> = emptyMap(),
    val genresLoading: Boolean = false,
    val librariesLoading: Boolean = false,
    val searchLoading: Boolean = false,
    val searchError: String? = null
)

/** Immutable smart-playlist editor state. */
data class SmartPlaylistEditorUiState(
    val playlistId: String? = null,
    val name: String = "",
    val draft: SmartPlaylistDraft? = null,
    val loading: Boolean = true,
    val loadError: String? = null,
    val saving: Boolean = false,
    val saveError: String? = null,
    val saved: Boolean = false,
    val preview: SmartPlaylistPreviewUi = SmartPlaylistPreviewUi.Idle,
    val lookups: SmartPlaylistEditorLookups = SmartPlaylistEditorLookups(),
    val personQuery: String = ""
)
