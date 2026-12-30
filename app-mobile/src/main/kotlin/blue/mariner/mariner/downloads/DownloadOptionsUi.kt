package blue.mariner.mariner.downloads

/** One selectable quality tier with localized details. */
data class DownloadTierOptionUi(val name: String, val details: String)

/** One selectable codec/container choice with localized details. */
data class DownloadCodecOptionUi(val videoCodec: String, val label: String, val details: String)

enum class DownloadMode { Prepared, Original }

/** Verified options offered by the server for one item. */
data class DownloadOptionsContent(
    val tiers: List<DownloadTierOptionUi>,
    val codecs: List<DownloadCodecOptionUi>,
    val originalDetails: String?,
    val mode: DownloadMode,
    val selectedTierName: String?,
    val selectedCodecVideo: String?
) {
    val hasPrepared: Boolean
        get() = tiers.isNotEmpty() || codecs.isNotEmpty()

    val hasChoices: Boolean
        get() = hasPrepared || originalDetails != null

    fun available(choice: DownloadMode, existing: DownloadItemUi?): Boolean = when (choice) {
        DownloadMode.Prepared -> hasPrepared
        DownloadMode.Original -> originalDetails != null && existing == null
    }
}

/** Loading, loaded or error state for download options. */
sealed interface DownloadOptionsState {
    data object Loading : DownloadOptionsState

    data class Loaded(val options: DownloadOptionsContent) : DownloadOptionsState

    data class Error(val message: String) : DownloadOptionsState
}

/** Immutable state for the item download options screen. */
data class DownloadOptionsUiState(
    val itemId: String = "",
    val title: String = "",
    val state: DownloadOptionsState = DownloadOptionsState.Loading,
    val isSubmitting: Boolean = false,
    val submitError: String? = null,
    val queued: DownloadItemUi? = null,
    val existing: DownloadItemUi? = null,
    val pendingPurge: Boolean = false,
    val checkingCatalogue: Boolean = false
) {
    internal val displayState: DownloadOptionsState
        get() = if (checkingCatalogue && state is DownloadOptionsState.Loaded) {
            DownloadOptionsState.Loading
        } else {
            state
        }

    val existingLocked: Boolean
        get() = existing?.let { it.isOriginal || isLockedDownloadStatus(it.status) } == true
}

internal fun isLockedDownloadStatus(status: DownloadStatus): Boolean = when (status) {
    DownloadStatus.Queued,
    DownloadStatus.Waiting,
    DownloadStatus.Preparing,
    DownloadStatus.Downloading,
    DownloadStatus.Ready,
    DownloadStatus.Deleting -> true

    DownloadStatus.Failed,
    DownloadStatus.Expired,
    DownloadStatus.Cancelled -> false
}
