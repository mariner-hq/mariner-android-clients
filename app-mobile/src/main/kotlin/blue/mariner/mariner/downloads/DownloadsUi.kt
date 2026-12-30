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

/** Which operation the row Cancel action targets. */
enum class DownloadCancelAction {
    ServerPreparation,
    LocalTransfer
}

/** Which operation the row Retry action targets. */
enum class DownloadRetryAction {
    ServerPreparation,
    LocalTransfer
}

/** Immutable, localized presentation of one offline download row. */
data class DownloadItemUi(
    val itemId: String,
    val downloadId: String,
    val title: String,
    val status: DownloadStatus,
    val statusLabel: String,
    val summary: List<String> = emptyList(),
    val metadata: List<String> = emptyList(),
    val rowDetails: List<String> = emptyList(),
    val progress: Float? = null,
    val progressAccessibleLabel: String? = null,
    val showIndeterminateProgress: Boolean = false,
    val errorLabel: String? = null,
    val waitingLabel: String? = null,
    val cancelAction: DownloadCancelAction? = null,
    val retryAction: DownloadRetryAction? = null,
    val canDelete: Boolean = false,
    val canPlayLocal: Boolean = false,
    val isOriginal: Boolean = false
) {
    val canCancel: Boolean get() = cancelAction != null
    val canRetry: Boolean get() = retryAction != null
}

/** Pending destructive delete confirmation for one download row. */
data class DownloadDeleteConfirmation(
    val itemId: String,
    val title: String,
    val downloadId: String = "",
    val isOriginal: Boolean = false
)

/** One-shot request to open the playback route for a verified local copy. */
data class DownloadPlayRequest(val itemId: String, val title: String)

/** Loading, loaded, empty or error content state for Downloads. */
sealed interface DownloadsContentState {
    data object Loading : DownloadsContentState

    data class Loaded(val items: List<DownloadItemUi>) : DownloadsContentState

    data object Empty : DownloadsContentState

    data object PendingDeletion : DownloadsContentState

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
