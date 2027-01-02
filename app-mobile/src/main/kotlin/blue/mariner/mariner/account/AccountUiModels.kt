package blue.mariner.mariner.account

import blue.mariner.mariner.core.session.SessionSignOutFence

/** Localized profile card content derived from the active session or a profile update. */
data class AccountProfileUi(
    val userId: String,
    val profileId: String,
    val username: String,
    val displayName: String,
    val initials: String,
    val avatarKey: String?,
    val isAdmin: Boolean,
    val serverUrl: String,
    val personaLabel: String,
    val contentLimitLabel: String,
    val roleLabel: String
)

/** One localized month row in the watch-stats chart. */
data class AccountMonthlyStatUi(
    val monthKey: String,
    val monthLabel: String,
    val watchedSeconds: Long,
    val durationLabel: String,
    val accessibilityLabel: String,
    val fraction: Float
)

/** Localized watch statistics summary with at most six recent months. */
data class AccountStatsUi(
    val completedItems: String,
    val plays: String,
    val watchedTime: String,
    val isEmpty: Boolean,
    val monthly: List<AccountMonthlyStatUi>
)

/** One localized device row with action state computed at mapping time. */
data class AccountDeviceUi(
    val id: String,
    val name: String?,
    val displayName: String,
    val platformBrowserLabel: String?,
    val lastSeenAt: Long,
    val lastActiveLabel: String,
    val isActiveNow: Boolean,
    val activeSessionsLabel: String
)

/** One localized session row; only non-current sessions can be revoked. */
data class AccountSessionUi(
    val id: String,
    val title: String,
    val metadataLabel: String?,
    val accountLabel: String,
    val isCurrent: Boolean,
    val currentLabel: String?,
    val createdLabel: String,
    val lastSeenLabel: String,
    val expiresLabel: String,
    val canRevoke: Boolean
)

/** Immutable localized profile preference row mapped from the server registry. */
data class AccountPreferenceUi(
    val key: String,
    val section: String,
    val sectionLabel: String,
    val kind: String,
    val source: String,
    val sourceLabel: String,
    val hidden: Boolean,
    val options: List<String>,
    val min: Long?,
    val max: Long?,
    val boolValue: Boolean?,
    val intValue: Long?,
    val stringValue: String?,
    val isProfileSourced: Boolean
)

/** Immutable confirmed preference write result mapped for future settings surfaces. */
data class AccountPreferenceAppliedUi(
    val key: String,
    val source: String,
    val sourceLabel: String,
    val applied: Boolean,
    val isProfileSourced: Boolean,
    val boolValue: Boolean?,
    val intValue: Long?,
    val stringValue: String?
)

/** Password inputs stay only in memory and redact their values from toString. */
data class AccountPasswordForm(val current: String = "", val next: String = "") {
    val hasInput: Boolean
        get() = current.isNotEmpty() && next.isNotEmpty()

    override fun toString(): String = "AccountPasswordForm(current=<redacted>, next=<redacted>)"
}

/** One server theme catalog choice for the Account Appearance section. */
data class AccountThemeOptionUi(val id: String, val name: String, val description: String?)

/** Immutable Account Appearance section state. */
data class AccountThemeUi(
    val visible: Boolean = false,
    val loading: Boolean = false,
    val options: List<AccountThemeOptionUi> = emptyList(),
    val selectedThemeId: String? = null,
    val selectingTheme: Boolean = false,
    val selectingThemeId: String? = null,
    val catalogError: String? = null,
    val selectionError: String? = null
)

/** Immutable Account screen state with independent sections and per-device busy ids. */
data class AccountUiState(
    val profile: AccountProfileUi? = null,
    val signOutFence: SessionSignOutFence? = null,
    val editDisplayName: String = "",
    val isSavingProfile: Boolean = false,
    val profileError: String? = null,
    val profileNotice: String? = null,
    val password: AccountPasswordForm = AccountPasswordForm(),
    val isChangingPassword: Boolean = false,
    val passwordError: String? = null,
    val passwordNotice: String? = null,
    val stats: AccountStatsUi? = null,
    val statsLoading: Boolean = false,
    val statsError: String? = null,
    val devices: List<AccountDeviceUi> = emptyList(),
    val devicesLoaded: Boolean = false,
    val devicesLoading: Boolean = false,
    val devicesError: String? = null,
    val devicesActionError: String? = null,
    val busyDeviceIds: Set<String> = emptySet(),
    val sessions: List<AccountSessionUi> = emptyList(),
    val sessionsLoaded: Boolean = false,
    val sessionsLoading: Boolean = false,
    val sessionsError: String? = null,
    val sessionsActionError: String? = null,
    val busySessionIds: Set<String> = emptySet(),
    val theme: AccountThemeUi = AccountThemeUi(),
    val isAvatarPickerOpen: Boolean = false,
    val isSavingAvatar: Boolean = false,
    val avatarError: String? = null,
    val accessBusy: Boolean = false,
    val accessError: String? = null,
    val accessNotice: String? = null
)
