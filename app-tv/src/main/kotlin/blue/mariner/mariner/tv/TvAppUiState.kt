package blue.mariner.mariner.tv

/** Token-free account profile exposed to the signed-in TV shell. */
data class TvSignedInProfile(
    val displayName: String,
    val username: String,
    val serverUrl: String,
    val isAdmin: Boolean,
    val personaKind: String,
    val maxContentRating: String?,
    val avatarKey: String? = null
)

/** Immutable shell state for the TV app. */
sealed interface TvAppUiState {
    data object Restoring : TvAppUiState

    data class SignedOut(val noticeMessage: String? = null) : TvAppUiState

    data class SignedIn(val profile: TvSignedInProfile, val noticeMessage: String? = null) :
        TvAppUiState
}
