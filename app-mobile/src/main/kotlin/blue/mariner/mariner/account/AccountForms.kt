package blue.mariner.mariner.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTextField

/** Display-name editor preserving the current avatar key on save. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AccountEditProfileCard(
    displayName: String,
    isSaving: Boolean,
    error: String?,
    notice: String?,
    onDisplayNameChange: (String) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val displayNameFocusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    AccountSectionCard(
        title = stringResource(R.string.account_editProfile),
        modifier = modifier
    ) {
        MarinerTextField(
            value = displayName,
            onValueChange = onDisplayNameChange,
            label = stringResource(R.string.account_displayName),
            enabled = !isSaving,
            isError = error != null,
            modifier = Modifier.fillMaxWidth(),
            imeAction = ImeAction.Done,
            focusRequester = displayNameFocusRequester,
            onImeAction = {
                if (!isSaving && displayName.trim().isNotEmpty()) {
                    focusManager.clearFocus()
                    onSave()
                }
            }
        )
        error?.let { AccountStatusText(text = it, isError = true) }
        notice?.let { AccountStatusText(text = it, isError = false) }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            MarinerPrimaryButton(
                text = stringResource(R.string.common_save),
                onClick = onSave,
                enabled = !isSaving && displayName.trim().isNotEmpty(),
                loading = isSaving
            )
            MarinerSecondaryButton(
                text = stringResource(R.string.common_cancel),
                onClick = onCancel,
                enabled = !isSaving
            )
        }
    }
}

/** Password change form with secure fields and localized success/error feedback. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AccountChangePasswordCard(
    password: AccountPasswordForm,
    isChanging: Boolean,
    error: String?,
    notice: String?,
    onCurrentPasswordChange: (String) -> Unit,
    onNewPasswordChange: (String) -> Unit,
    onChangePassword: () -> Unit,
    modifier: Modifier = Modifier
) {
    val currentPasswordFocusRequester = remember { FocusRequester() }
    val newPasswordFocusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    AccountSectionCard(
        title = stringResource(R.string.account_changePassword),
        modifier = modifier
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)) {
            MarinerTextField(
                value = password.current,
                onValueChange = onCurrentPasswordChange,
                label = stringResource(R.string.account_currentPassword),
                enabled = !isChanging,
                isPassword = true,
                isError = error != null,
                modifier = Modifier.fillMaxWidth(),
                imeAction = ImeAction.Next,
                focusRequester = currentPasswordFocusRequester,
                onImeAction = { newPasswordFocusRequester.requestFocus() }
            )
            MarinerTextField(
                value = password.next,
                onValueChange = onNewPasswordChange,
                label = stringResource(R.string.account_newPassword),
                enabled = !isChanging,
                isPassword = true,
                isError = error != null,
                modifier = Modifier.fillMaxWidth(),
                imeAction = ImeAction.Done,
                focusRequester = newPasswordFocusRequester,
                onImeAction = {
                    if (!isChanging && password.hasInput) {
                        focusManager.clearFocus()
                        onChangePassword()
                    }
                }
            )
        }
        error?.let { AccountStatusText(text = it, isError = true) }
        notice?.let { AccountStatusText(text = it, isError = false) }
        MarinerPrimaryButton(
            text = stringResource(R.string.account_changePassword),
            onClick = onChangePassword,
            enabled = !isChanging && password.hasInput,
            loading = isChanging
        )
    }
}
