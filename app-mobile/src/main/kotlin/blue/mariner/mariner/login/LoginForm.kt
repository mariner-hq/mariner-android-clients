package blue.mariner.mariner.login

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTextField

/**
 * Single measured composition for both two-pane landscape and stacked layouts.
 * Brand and form stay in stable composition slots, so resizing or opening the
 * keyboard can move them without recreating focused form fields.
 */
@Composable
internal fun LoginComposition(
    metrics: LoginLayout,
    viewportHeight: Dp,
    centerVertically: Boolean,
    brand: (@Composable () -> Unit)?,
    form: @Composable () -> Unit
) {
    Layout(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = viewportHeight),
        content = {
            brand?.invoke()
            form()
        }
    ) { measurables, constraints ->
        val hasBrand = brand != null
        val brandPlaceable = if (hasBrand) {
            measurables.first().measure(constraints.copy(minWidth = 0, minHeight = 0))
        } else {
            null
        }
        val formPlaceable = measurables.last().measure(
            constraints.copy(minWidth = 0, minHeight = 0)
        )
        val width = constraints.maxWidth
        if (metrics.isHorizontal) {
            val horizontalPadding = metrics.horizontalMargin.roundToPx()
            val sectionSpacing = metrics.sectionSpacing.roundToPx()
            val verticalPadding = MarinerSpacing.sm.roundToPx()
            val contentHeight = maxOf(
                brandPlaceable?.height ?: 0,
                formPlaceable.height
            )
            val height = maxOf(
                viewportHeight.roundToPx(),
                contentHeight + verticalPadding * 2
            )
            layout(width, height) {
                val innerWidth = (width - horizontalPadding * 2).coerceAtLeast(0)
                val totalWidth = (brandPlaceable?.width ?: 0) +
                    (if (brandPlaceable != null) sectionSpacing else 0) +
                    formPlaceable.width
                var x = horizontalPadding +
                    ((innerWidth - totalWidth) / 2).coerceAtLeast(0)
                val y = (height - contentHeight) / 2
                brandPlaceable?.let { placeable ->
                    placeable.placeRelative(x, y)
                    x += placeable.width + sectionSpacing
                }
                formPlaceable.placeRelative(x, y)
            }
        } else {
            val bottomPadding = if (brandPlaceable == null) {
                MarinerSpacing.sm.roundToPx()
            } else {
                MarinerSpacing.xxl.roundToPx()
            }
            val contentHeight = (brandPlaceable?.height ?: 0) + formPlaceable.height
            val height = maxOf(
                viewportHeight.roundToPx(),
                contentHeight + bottomPadding
            )
            layout(width, height) {
                val innerHeight = height - bottomPadding
                var y = if (centerVertically) {
                    ((innerHeight - contentHeight) / 2).coerceAtLeast(0)
                } else {
                    0
                }
                brandPlaceable?.let { placeable ->
                    placeable.placeRelative(
                        ((width - placeable.width) / 2).coerceAtLeast(0),
                        y
                    )
                    y += placeable.height
                }
                formPlaceable.placeRelative(
                    ((width - formPlaceable.width) / 2).coerceAtLeast(0),
                    y
                )
            }
        }
    }
}

@Composable
internal fun LoginForm(
    layout: LoginLayout,
    state: LoginUiState,
    step: LoginStep,
    notice: String?,
    maintenanceNotice: String?,
    focusRequesters: LoginFocusRequesters,
    fieldRequesters: LoginFieldBringIntoViewRequesters,
    onFieldFocusChanged: (LoginField, Boolean) -> Unit,
    onServerAddressChange: (String) -> Unit,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onAdvanceFromServer: () -> Unit,
    onChangeServer: () -> Unit,
    onSubmit: () -> Unit,
    onSubmitFromPassword: () -> Unit,
    onDismissMaintenanceNotice: () -> Unit,
    onRetryMaintenanceNotice: () -> Unit,
    modifier: Modifier = Modifier,
    showHeading: Boolean = true,
    verticalSpacing: Dp = MarinerSpacing.md
) {
    val warningAddress = LoginFlow.cleartextWarningAddress(state)
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(verticalSpacing)
    ) {
        if (showHeading) {
            Text(
                text = stringResource(R.string.login_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MarinerPalette.TextFoam,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { heading() }
            )
        }
        maintenanceNotice?.let { message ->
            LoginMaintenanceNotice(
                message = message,
                onDismiss = onDismissMaintenanceNotice,
                onRetry = onRetryMaintenanceNotice
            )
        }
        notice?.let { message ->
            LoginFeedbackBanner(
                message = message,
                accent = MarinerPalette.PortLight,
                icon = MarinerIcon.Notice
            )
        }
        when (step) {
            LoginStep.Server -> {
                MarinerTextField(
                    value = state.serverAddress,
                    onValueChange = onServerAddressChange,
                    label = stringResource(R.string.login_server),
                    placeholder = stringResource(R.string.login_serverPlaceholder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .loginField(
                            field = LoginField.Server,
                            requesters = fieldRequesters,
                            onFieldFocusChanged = onFieldFocusChanged
                        ),
                    enabled = !state.isSubmitting,
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Next,
                    isError = state.errorMessage != null,
                    focusRequester = focusRequesters.server,
                    onImeAction = onAdvanceFromServer,
                    leadingIcon = MarinerIcon.Server,
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false
                )
                warningAddress?.let { address ->
                    LoginCleartextWarning(address = address)
                }
                LoginErrorFeedback(
                    state = state,
                    onSubmit = onSubmit
                )
                MarinerPrimaryButton(
                    text = stringResource(R.string.login_continue),
                    onClick = onAdvanceFromServer,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = LoginFlow.canAttemptServerContinue(state)
                )
            }
            LoginStep.Credentials -> {
                LoginFlow.displayServerAddress(state)?.let { address ->
                    LoginServerSummary(
                        serverAddress = address,
                        enabled = !state.isSubmitting,
                        onChangeServer = onChangeServer,
                        stackAction = layout.serverSummaryStacked
                    )
                }
                if (warningAddress != null) {
                    LoginCleartextWarning(address = null)
                }
                MarinerTextField(
                    value = state.username,
                    onValueChange = onUsernameChange,
                    label = stringResource(R.string.login_username),
                    placeholder = stringResource(R.string.login_usernamePlaceholder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .loginField(
                            field = LoginField.Username,
                            requesters = fieldRequesters,
                            onFieldFocusChanged = onFieldFocusChanged
                        ),
                    enabled = !state.isSubmitting,
                    keyboardType = KeyboardType.Text,
                    imeAction = ImeAction.Next,
                    isError = state.errorMessage != null,
                    focusRequester = focusRequesters.username,
                    onImeAction = { focusRequesters.password.requestFocus() },
                    leadingIcon = MarinerIcon.Account,
                    contentType = ContentType.Username,
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false
                )
                MarinerTextField(
                    value = state.password,
                    onValueChange = onPasswordChange,
                    label = stringResource(R.string.login_password),
                    placeholder = stringResource(R.string.login_passwordPlaceholder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .loginField(
                            field = LoginField.Password,
                            requesters = fieldRequesters,
                            onFieldFocusChanged = onFieldFocusChanged
                        ),
                    enabled = !state.isSubmitting,
                    isPassword = true,
                    imeAction = ImeAction.Done,
                    isError = state.errorMessage != null,
                    focusRequester = focusRequesters.password,
                    onImeAction = {
                        if (state.canSubmit) {
                            onSubmitFromPassword()
                        }
                    },
                    leadingIcon = MarinerIcon.Lock,
                    contentType = ContentType.Password,
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false
                )
                LoginErrorFeedback(
                    state = state,
                    onSubmit = onSubmit
                )
                val connectLabel = if (state.isSubmitting) {
                    R.string.login_connecting
                } else {
                    R.string.login_connect
                }
                MarinerPrimaryButton(
                    text = stringResource(connectLabel),
                    onClick = onSubmit,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = state.canSubmit,
                    loading = state.isSubmitting
                )
            }
        }
        if (!layout.isHorizontal || step == LoginStep.Credentials) {
            LoginPrivacyNote(modifier = Modifier.padding(top = MarinerSpacing.xs))
        }
    }
}

@Composable
private fun LoginErrorFeedback(state: LoginUiState, onSubmit: () -> Unit) {
    val message = state.errorMessage ?: return
    val canRetry = state.canSubmit && !state.isSubmitting
    LoginFeedbackBanner(
        message = message,
        accent = MarinerPalette.Error,
        icon = MarinerIcon.Warning,
        actionText = if (canRetry) stringResource(R.string.common_tryAgain) else null,
        onAction = if (canRetry) onSubmit else null
    )
}

internal fun Modifier.loginField(
    field: LoginField,
    requesters: LoginFieldBringIntoViewRequesters,
    onFieldFocusChanged: (LoginField, Boolean) -> Unit
): Modifier = this
    .bringIntoViewRequester(requesters.requesterFor(field))
    .onFocusChanged { onFieldFocusChanged(field, it.isFocused) }

internal class LoginFocusRequesters {
    val server = FocusRequester()
    val username = FocusRequester()
    val password = FocusRequester()
}

internal class LoginFieldBringIntoViewRequesters {
    val server = BringIntoViewRequester()
    val username = BringIntoViewRequester()
    val password = BringIntoViewRequester()

    fun requesterFor(field: LoginField): BringIntoViewRequester = when (field) {
        LoginField.Server -> server
        LoginField.Username -> username
        LoginField.Password -> password
    }
}
