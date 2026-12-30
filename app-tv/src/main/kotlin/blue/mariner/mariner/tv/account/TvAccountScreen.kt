package blue.mariner.mariner.tv.account

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSectionHeader
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.TvSignedInProfile
import blue.mariner.mariner.tv.components.TvActionButton
import blue.mariner.mariner.tv.components.TvTopBar
import blue.mariner.mariner.tv.components.tvRowFocus

@Composable
fun TvAccountScreen(
    profile: TvSignedInProfile,
    onSignOut: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    theme: TvAccountThemeUi = TvAccountThemeUi(),
    avatarPickerOpen: Boolean = false,
    isSavingAvatar: Boolean = false,
    avatarError: String? = null,
    onSelectTheme: (String?) -> Unit = {},
    onRetryThemeCatalog: () -> Unit = {},
    onOpenAvatarPicker: () -> Unit = {},
    onDismissAvatarPicker: () -> Unit = {},
    onSelectAvatar: (String?) -> Unit = {}
) {
    var confirmSignOut by rememberSaveable { mutableStateOf(false) }
    val stayFocus = remember { FocusRequester() }
    val signOutFocus = remember { FocusRequester() }
    val changeAvatarFocus = remember { FocusRequester() }
    var returningFromSignOut by remember { mutableStateOf(false) }
    val handleBack: () -> Unit = {
        when {
            avatarPickerOpen -> onDismissAvatarPicker()
            confirmSignOut -> confirmSignOut = false
            else -> onBack()
        }
    }
    BackHandler(enabled = avatarPickerOpen || confirmSignOut, onBack = handleBack)
    LaunchedEffect(confirmSignOut, avatarPickerOpen) {
        when {
            avatarPickerOpen -> {
                returningFromSignOut = false
                confirmSignOut = false
            }
            confirmSignOut -> {
                returningFromSignOut = true
                stayFocus.requestFocus()
            }
            returningFromSignOut -> {
                returningFromSignOut = false
                signOutFocus.requestFocus()
            }
            else -> changeAvatarFocus.requestFocus()
        }
    }
    val activePane = stringResource(
        when {
            avatarPickerOpen -> R.string.tvAccount_avatarTitle
            confirmSignOut -> R.string.tvAccount_signOutTitle
            else -> R.string.tvAccount_profile
        }
    )
    Column(
        modifier = modifier
            .fillMaxSize()
            .semantics { paneTitle = activePane }
            .background(MarinerPalette.Background)
            .safeDrawingPadding()
    ) {
        TvTopBar(
            title = stringResource(R.string.tvAccount_title),
            backText = stringResource(R.string.tvCommon_back),
            onBack = handleBack
        )
        if (avatarPickerOpen) {
            TvAccountAvatarPicker(
                displayName = profile.displayName,
                avatarKey = profile.avatarKey,
                busy = isSavingAvatar,
                error = avatarError,
                onSelect = onSelectAvatar,
                onClose = onDismissAvatarPicker,
                modifier = Modifier.weight(1f).padding(MarinerSpacing.lg)
            )
            return@Column
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = MarinerSpacing.lg, vertical = MarinerSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.lg)
        ) {
            TvAccountProfile(
                profile = profile,
                changeFocus = changeAvatarFocus,
                onOpenAvatarPicker = onOpenAvatarPicker
            )
            TvAccountAppearanceSection(
                theme = theme,
                onSelectTheme = onSelectTheme,
                onRetryCatalog = onRetryThemeCatalog
            )
            if (confirmSignOut) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
                ) {
                    MarinerSectionHeader(
                        title = stringResource(R.string.tvAccount_signOutTitle)
                    )
                    Text(
                        text = stringResource(R.string.tvAccount_signOutMessage),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MarinerPalette.OnSurfaceVariant
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
                    ) {
                        TvActionButton(
                            text = stringResource(R.string.tvAccount_staySignedIn),
                            onClick = { confirmSignOut = false },
                            modifier = Modifier.focusRequester(stayFocus),
                            primary = true
                        )
                        TvActionButton(
                            text = stringResource(R.string.tvCommon_signOut),
                            onClick = onSignOut,
                            modifier = Modifier.tvRowFocus(hasPrevious = true),
                            primary = false,
                            onClickLabel = stringResource(R.string.tvCommon_signOut)
                        )
                    }
                }
            } else {
                TvActionButton(
                    text = stringResource(R.string.tvCommon_signOut),
                    onClick = { confirmSignOut = true },
                    modifier = Modifier.focusRequester(signOutFocus),
                    primary = false,
                    onClickLabel = stringResource(R.string.tvCommon_signOut)
                )
            }
        }
    }
}
