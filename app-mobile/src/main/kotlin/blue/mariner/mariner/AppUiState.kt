package blue.mariner.mariner

/** Immutable shell state for the mobile app. */
sealed interface AppUiState {
    data object Restoring : AppUiState

    data class SignedOut(val noticeMessage: String? = null) : AppUiState

    data class SignedIn(val displayName: String) : AppUiState
}
