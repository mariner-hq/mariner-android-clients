package blue.mariner.mariner.tv.account

import blue.mariner.mariner.tv.TvSignedInProfile

/** One server theme catalog choice for the TV Account Appearance section. */
data class TvAccountThemeOptionUi(val id: String, val name: String, val description: String?)

/** Immutable Account Appearance section state for the TV shell. */
data class TvAccountThemeUi(
    val visible: Boolean = false,
    val loading: Boolean = false,
    val options: List<TvAccountThemeOptionUi> = emptyList(),
    val selectedThemeId: String? = null,
    val selectingTheme: Boolean = false,
    val selectingThemeId: String? = null,
    val catalogError: String? = null,
    val selectionError: String? = null
)

/** Immutable TV Account screen state with appearance and avatar picker state. */
data class TvAccountUiState(
    val profile: TvSignedInProfile? = null,
    val theme: TvAccountThemeUi = TvAccountThemeUi(),
    val isAvatarPickerOpen: Boolean = false,
    val isSavingAvatar: Boolean = false,
    val avatarError: String? = null
)
