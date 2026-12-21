package blue.mariner.mariner.downloads

/** Local and server download states presented for one account-scoped item. */
enum class DownloadStatus {
    Queued,
    Waiting,
    Preparing,
    Downloading,
    Ready,
    Failed,
    Expired,
    Cancelled,
    Deleting
}

/** Immutable, localized presentation of one offline download row. */
data class DownloadItemUi(
    val itemId: String,
    val downloadId: String,
    val title: String,
    val status: DownloadStatus,
    val statusLabel: String,
    val metadata: List<String> = emptyList(),
    val progress: Float? = null,
    val progressAccessibleLabel: String? = null,
    val showIndeterminateProgress: Boolean = false,
    val errorLabel: String? = null,
    val canCancel: Boolean = false,
    val canRetry: Boolean = false,
    val canDelete: Boolean = false,
    val canPlayLocal: Boolean = false
)

/** Pending destructive delete confirmation for one download row. */
data class DownloadDeleteConfirmation(val itemId: String, val title: String)

/** One-shot request to open the playback route for a verified local copy. */
data class DownloadPlayRequest(val itemId: String, val title: String)

/** Loading, loaded, empty or error content state for Downloads. */
sealed interface DownloadsContentState {
    data object Loading : DownloadsContentState

    data class Loaded(val items: List<DownloadItemUi>) : DownloadsContentState

    data object Empty : DownloadsContentState

    data class Error(val message: String) : DownloadsContentState
}

/** Immutable state for the Downloads screen; never carries tokens or file paths. */
data class DownloadsUiState(
    val content: DownloadsContentState = DownloadsContentState.Loading,
    val isRefreshing: Boolean = false,
    val refreshError: String? = null,
    val actionError: String? = null,
    val pendingDelete: DownloadDeleteConfirmation? = null,
    val playRequest: DownloadPlayRequest? = null,
    val busyItemIds: Set<String> = emptySet()
)
