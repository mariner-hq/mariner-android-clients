package blue.mariner.mariner

/** Immutable shell state for the mobile app. */
sealed interface AppUiState {
    data object Restoring : AppUiState

    data class SignedOut(val noticeMessage: String? = null, val maintenanceNotice: String? = null) :
        AppUiState

    data class SignedIn(
        val displayName: String,
        val maintenanceNotice: String? = null,
        val noticeMessage: String? = null
    ) : AppUiState
}
