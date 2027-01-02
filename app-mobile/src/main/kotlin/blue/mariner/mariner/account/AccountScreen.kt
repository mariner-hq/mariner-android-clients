package blue.mariner.mariner.account

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTopBar
import blue.mariner.mariner.core.session.SessionSignOutFence

/** Account route binding the view model, lifecycle refresh and manual tour replay. */
@Composable
fun AccountRoute(
    onBack: (() -> Unit)? = null,
    onSignOut: (SessionSignOutFence) -> Boolean,
    onReplayTour: () -> Unit = {},
    onOpenPreferences: () -> Unit = {},
    reselectToken: Long = 0L,
    viewModel: AccountViewModel = hiltViewModel(),
    onOpenActivity: () -> Unit = {}
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.onForeground()
                Lifecycle.Event.ON_STOP -> viewModel.onBackground()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        viewModel.onVisible()
        viewModel.onForeground()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.onHidden()
            viewModel.onBackground()
        }
    }
    AccountScreen(
        state = state,
        onBack = onBack,
        onRefresh = viewModel::refresh,
        onRetryStats = viewModel::retryStats,
        onRetryDevices = viewModel::retryDevices,
        onRetrySessions = viewModel::retrySessions,
        onDisplayNameChange = viewModel::onDisplayNameChange,
        onSaveProfile = viewModel::saveProfile,
        onCancelEditProfile = viewModel::resetEditProfile,
        onCurrentPasswordChange = viewModel::onCurrentPasswordChange,
        onNewPasswordChange = viewModel::onNewPasswordChange,
        onChangePassword = viewModel::changePassword,
        onRenameDevice = viewModel::renameDevice,
        onMergeDevice = viewModel::mergeDevice,
        onRevokeDevice = viewModel::revokeDevice,
        onRevokeSession = viewModel::revokeSession,
        onSignOut = onSignOut,
        onDecideDevice = viewModel::decideDevice,
        onLogoutEverywhere = { viewModel.logoutEverywhere(it, onSignOut) },
        onReplayTour = onReplayTour,
        onOpenPreferences = onOpenPreferences,
        onOpenActivity = onOpenActivity,
        onSelectTheme = viewModel::selectTheme,
        onRetryThemeCatalog = viewModel::retryThemeCatalog,
        onOpenAvatarPicker = viewModel::openAvatarPicker,
        onDismissAvatarPicker = viewModel::dismissAvatarPicker,
        onSelectAvatar = viewModel::selectAvatar,
        reselectToken = reselectToken
    )
}

/** Full account screen with independently loaded and mutated sections. */
@Composable
fun AccountScreen(
    state: AccountUiState,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onRefresh: () -> Unit = {},
    onRetryStats: () -> Unit = {},
    onRetryDevices: () -> Unit = {},
    onRetrySessions: () -> Unit = {},
    onDisplayNameChange: (String) -> Unit = {},
    onSaveProfile: () -> Unit = {},
    onCancelEditProfile: () -> Unit = {},
    onCurrentPasswordChange: (String) -> Unit = {},
    onNewPasswordChange: (String) -> Unit = {},
    onChangePassword: () -> Unit = {},
    onRenameDevice: (String, String?) -> Unit = { _, _ -> },
    onMergeDevice: (String, String) -> Unit = { _, _ -> },
    onRevokeDevice: (String) -> Unit = {},
    onRevokeSession: (String) -> Unit = {},
    onSignOut: (SessionSignOutFence) -> Boolean = { true },
    onReplayTour: () -> Unit = {},
    onOpenPreferences: () -> Unit = {},
    onSelectTheme: (String?) -> Unit = {},
    onRetryThemeCatalog: () -> Unit = {},
    onOpenAvatarPicker: () -> Unit = {},
    onDismissAvatarPicker: () -> Unit = {},
    onSelectAvatar: (String?) -> Unit = {},
    reselectToken: Long = 0L,
    onDecideDevice: (SessionSignOutFence, String, Boolean) -> Unit = { _, _, _ -> },
    onLogoutEverywhere: (SessionSignOutFence) -> Unit = {},
    onOpenActivity: () -> Unit = {}
) {
    val scrollState = rememberScrollState()
    var handledReselect by rememberSaveable { mutableLongStateOf(reselectToken) }
    LaunchedEffect(reselectToken) {
        if (reselectToken != handledReselect) {
            handledReselect = reselectToken
            scrollState.scrollTo(0)
        }
    }
    AccountBottomAnchorEffect(scrollState)
    val stacked = useStackedAccountLayout()
    val refresh = stringResource(R.string.account_refresh)
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        MarinerTopBar(
            title = stringResource(R.string.account_title),
            // The top bar already supplies sm on each side of its contents.
            modifier = Modifier.widthIn(
                max = MarinerSpacing.maxContentWidth - (MarinerSpacing.lg - MarinerSpacing.sm) * 2
            ),
            backContentDescription = if (onBack != null) {
                stringResource(R.string.common_back)
            } else {
                null
            },
            onBack = onBack,
            actionText = if (stacked) null else refresh,
            onAction = onRefresh
        )
        Column(
            modifier = Modifier
                .widthIn(max = MarinerSpacing.maxContentWidth)
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(scrollState)
                .padding(MarinerSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xl)
        ) {
            if (stacked) {
                MarinerSecondaryButton(
                    text = refresh,
                    onClick = onRefresh,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            state.profile?.let { profile ->
                AccountProfileCard(
                    profile = profile,
                    onChangeAvatar = onOpenAvatarPicker
                )
            }
            val preferencesDescription = stringResource(R.string.account_preferencesDescription)
            MarinerPrimaryButton(
                text = stringResource(R.string.account_preferences),
                leadingIcon = MarinerIcon.Settings,
                onClick = onOpenPreferences,
                modifier = Modifier.fillMaxWidth().semantics {
                    contentDescription = preferencesDescription
                }
            )
            MarinerSecondaryButton(
                text = stringResource(R.string.activity_title),
                onClick = onOpenActivity,
                modifier = Modifier.fillMaxWidth()
            )
            state.profile?.let { AccountProfileDetails(it) }
            if (state.theme.visible) {
                AccountAppearanceCard(
                    theme = state.theme,
                    onSelectTheme = onSelectTheme,
                    onRetryCatalog = onRetryThemeCatalog
                )
            }
            AccountStatsCard(
                stats = state.stats,
                isLoading = state.statsLoading,
                error = state.statsError,
                onRetry = onRetryStats
            )
            AccountEditProfileCard(
                displayName = state.editDisplayName,
                isSaving = state.isSavingProfile,
                error = state.profileError,
                notice = state.profileNotice,
                onDisplayNameChange = onDisplayNameChange,
                onSave = onSaveProfile,
                onCancel = onCancelEditProfile
            )
            AccountChangePasswordCard(
                password = state.password,
                isChanging = state.isChangingPassword,
                error = state.passwordError,
                notice = state.passwordNotice,
                onCurrentPasswordChange = onCurrentPasswordChange,
                onNewPasswordChange = onNewPasswordChange,
                onChangePassword = onChangePassword
            )
            AccountAccessCard(state, onDecideDevice, onLogoutEverywhere)
            AccountDevicesCard(
                state = state,
                onRetry = onRetryDevices,
                onRename = onRenameDevice,
                onMerge = onMergeDevice,
                onRevoke = onRevokeDevice
            )
            AccountSessionsCard(
                state = state,
                onRetry = onRetrySessions,
                onRevoke = onRevokeSession
            )
            AccountSection(title = stringResource(R.string.account_helpTitle)) {
                val replayDescription = stringResource(R.string.account_helpReplayDescription)
                MarinerSecondaryButton(
                    text = stringResource(R.string.account_helpReplay),
                    onClick = onReplayTour,
                    modifier = Modifier.fillMaxWidth().semantics {
                        contentDescription = replayDescription
                    }
                )
            }
            AccountSignOutSection(
                fence = state.signOutFence.takeUnless { state.accessBusy },
                onSignOut = onSignOut
            )
        }
    }
    if (state.isAvatarPickerOpen) {
        AccountAvatarPickerDialog(
            profile = state.profile,
            busy = state.isSavingAvatar,
            error = state.avatarError,
            onSelect = onSelectAvatar,
            onDismiss = onDismissAvatarPicker
        )
    }
}

/**
 * Keeps the bottom of the Account form anchored when content above the
 * viewport grows while the user is already at the end. The gap between the
 * scroll offset and the bottom is preserved; mid-screen scrolling, an
 * untouched top, initial layout and viewport-only changes such as the IME are
 * left alone.
 */
@Composable
private fun AccountBottomAnchorEffect(scrollState: ScrollState) {
    val density = LocalDensity.current
    val anchorTolerancePx = with(density) { MarinerSpacing.minTouchTarget.roundToPx() }
    LaunchedEffect(scrollState, anchorTolerancePx) {
        var previousValue = scrollState.value
        var previousMax = scrollState.maxValue
        var previousContentEnd = scrollState.maxValue + scrollState.viewportSize
        snapshotFlow {
            Triple(scrollState.value, scrollState.maxValue, scrollState.viewportSize)
        }.collect { (value, max, viewport) ->
            val contentEnd = max + viewport
            val contentExpanded = contentEnd > previousContentEnd
            val previousGap = previousMax - previousValue
            val wasAtBottom = previousMax > 0 &&
                previousValue > 0 &&
                previousGap <= anchorTolerancePx &&
                value == previousValue
            if (contentExpanded &&
                max > previousMax &&
                wasAtBottom &&
                !scrollState.isScrollInProgress
            ) {
                scrollState.scrollTo((max - previousGap).coerceIn(0, max))
            }
            previousValue = scrollState.value
            previousMax = scrollState.maxValue
            previousContentEnd = scrollState.maxValue + scrollState.viewportSize
        }
    }
}
