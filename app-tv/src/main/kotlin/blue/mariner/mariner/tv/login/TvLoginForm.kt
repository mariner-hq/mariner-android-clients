package blue.mariner.mariner.tv.login

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTextField
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvActionButton

internal class TvLoginFocusRequesters {
    val server = FocusRequester()
    val username = FocusRequester()
    val password = FocusRequester()
    val continueButton = FocusRequester()
    val connectButton = FocusRequester()
    val changeServer = FocusRequester()
}

@Composable
internal fun TvLoginForm(
    layout: TvLoginLayout,
    state: TvLoginUiState,
    step: TvLoginStep,
    notice: String?,
    focus: TvLoginFocusRequesters,
    onServerAddressChange: (String) -> Unit,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onAdvanceFromServer: () -> Unit,
    onChangeServer: () -> Unit,
    onSubmit: () -> Unit,
    onFieldFocus: (TvLoginField, Boolean) -> Unit,
    onFieldEdit: (TvLoginField) -> Unit,
    onFieldAdvance: (TvLoginField) -> Unit,
    modifier: Modifier = Modifier,
    showHeading: Boolean = true,
    showPrivacyNote: Boolean = true,
    verticalSpacing: Dp = MarinerSpacing.md,
    availableHeight: Dp,
    fieldGeometry: TvLoginFieldGeometry
) {
    val warningAddress = TvLoginFlow.effectiveHttpWarningAddress(state.serverAddress)
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(verticalSpacing)
    ) {
        if (showHeading) {
            Text(
                text = stringResource(R.string.tvLogin_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MarinerPalette.TextFoam,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { heading() }
            )
        }
        notice?.let { message ->
            TvLoginFeedback(
                message = message,
                accent = MarinerPalette.PortLight,
                icon = MarinerIcon.Notice
            )
        }
        when (step) {
            TvLoginStep.Server -> TvLoginServerStep(
                state = state,
                warningAddress = warningAddress,
                focus = focus,
                verticalSpacing = verticalSpacing,
                fieldGeometry = fieldGeometry,
                onServerAddressChange = onServerAddressChange,
                onAdvanceFromServer = onAdvanceFromServer,
                onFieldFocus = onFieldFocus,
                onFieldEdit = onFieldEdit
            )
            TvLoginStep.Credentials -> TvLoginCredentialsStep(
                state = state,
                warningAddress = warningAddress,
                focus = focus,
                verticalSpacing = verticalSpacing,
                availableHeight = availableHeight,
                imeVisible = layout.imeVisible,
                fieldGeometry = fieldGeometry,
                onUsernameChange = onUsernameChange,
                onPasswordChange = onPasswordChange,
                onChangeServer = onChangeServer,
                onSubmit = onSubmit,
                onFieldFocus = onFieldFocus,
                onFieldEdit = onFieldEdit,
                onFieldAdvance = onFieldAdvance
            )
        }
        if (showPrivacyNote) {
            TvLoginPrivacyNote(modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun TvLoginServerStep(
    state: TvLoginUiState,
    warningAddress: String?,
    focus: TvLoginFocusRequesters,
    verticalSpacing: Dp,
    fieldGeometry: TvLoginFieldGeometry,
    onServerAddressChange: (String) -> Unit,
    onAdvanceFromServer: () -> Unit,
    onFieldFocus: (TvLoginField, Boolean) -> Unit,
    onFieldEdit: (TvLoginField) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(verticalSpacing)) {
        TvLoginField(
            field = TvLoginField.Server,
            value = state.serverAddress,
            onValueChange = onServerAddressChange,
            label = stringResource(R.string.tvLogin_server),
            placeholder = stringResource(R.string.tvLogin_serverPlaceholder),
            enabled = !state.isSubmitting,
            isError = state.errorMessage != null,
            focusRequester = focus.server,
            keyboardType = KeyboardType.Uri,
            imeAction = ImeAction.Next,
            onImeAction = onAdvanceFromServer,
            leadingIcon = MarinerIcon.Server,
            fieldGeometry = fieldGeometry,
            onFieldFocus = onFieldFocus,
            onFieldEdit = onFieldEdit,
            onDown = { focus.continueButton.requestFocus() },
            onEnter = onAdvanceFromServer
        )
        warningAddress?.let { address ->
            TvLoginFeedback(
                message = stringResource(R.string.tvLogin_cleartextWarning),
                accent = MarinerPalette.Warning,
                icon = MarinerIcon.Lock,
                detail = address
            )
        }
        state.errorMessage?.let { message ->
            TvLoginFeedback(
                message = message,
                accent = MarinerPalette.Error,
                icon = MarinerIcon.Warning
            )
        }
        val continueText = stringResource(R.string.tvLogin_continue)
        TvActionButton(
            text = continueText,
            onClick = onAdvanceFromServer,
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focus.continueButton),
            enabled = TvLoginFlow.canContinueFromServer(state),
            onClickLabel = continueText
        )
    }
}

@Composable
private fun TvLoginCredentialsStep(
    state: TvLoginUiState,
    warningAddress: String?,
    focus: TvLoginFocusRequesters,
    verticalSpacing: Dp,
    availableHeight: Dp,
    imeVisible: Boolean,
    fieldGeometry: TvLoginFieldGeometry,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onChangeServer: () -> Unit,
    onSubmit: () -> Unit,
    onFieldFocus: (TvLoginField, Boolean) -> Unit,
    onFieldEdit: (TvLoginField) -> Unit,
    onFieldAdvance: (TvLoginField) -> Unit
) {
    val submitFromPassword = {
        if (state.canSubmit) {
            onSubmit()
        }
    }
    val summaryAddress = TvLoginFlow.displayServerAddress(state)
    val density = LocalDensity.current
    val minimumSummaryPx = with(density) { MarinerSpacing.minTouchTarget.roundToPx() }
    val spacingPx = with(density) { verticalSpacing.roundToPx() }
    val availablePx = with(density) { availableHeight.roundToPx() }
    var priorityHeightPx by remember(density) { mutableStateOf(0) }
    var summaryHeightPx by remember(density) { mutableStateOf(0) }
    var summaryMeasured by remember(density) { mutableStateOf(false) }
    val summaryReservePx = if (summaryMeasured) summaryHeightPx else minimumSummaryPx
    // With the keyboard open, reserve the measured IME-safe viewport for the
    // warning, fields, error and Connect before keeping the server summary.
    val summaryFits = priorityHeightPx > 0 &&
        priorityHeightPx + spacingPx + summaryReservePx <= availablePx
    // Floating TV keyboards can report IME visible with a smaller (or zero)
    // reported inset than their visual keyboard. An error needs the full
    // viewport for the warning, focused fields, message and Connect, so the
    // summary yields deterministically while editing an error and returns
    // when the keyboard is dismissed.
    val errorEditing = imeVisible && state.errorMessage != null
    val showSummary = summaryAddress != null &&
        !errorEditing &&
        (!imeVisible || summaryFits)
    Column(verticalArrangement = Arrangement.spacedBy(verticalSpacing)) {
        if (summaryAddress != null && showSummary) {
            Box(
                modifier = Modifier.onSizeChanged { size ->
                    summaryHeightPx = size.height
                    summaryMeasured = true
                }
            ) {
                TvLoginServerSummary(
                    serverAddress = summaryAddress,
                    enabled = !state.isSubmitting,
                    focusRequester = focus.changeServer,
                    onChangeServer = onChangeServer
                )
            }
        }
        Column(
            modifier = Modifier.onSizeChanged { size -> priorityHeightPx = size.height },
            verticalArrangement = Arrangement.spacedBy(verticalSpacing)
        ) {
            warningAddress?.let { address ->
                TvLoginFeedback(
                    message = stringResource(R.string.tvLogin_cleartextWarning),
                    accent = MarinerPalette.Warning,
                    icon = MarinerIcon.Lock,
                    detail = address
                )
            }
            TvLoginField(
                field = TvLoginField.Username,
                value = state.username,
                onValueChange = onUsernameChange,
                label = stringResource(R.string.tvLogin_username),
                placeholder = stringResource(R.string.tvLogin_usernamePlaceholder),
                enabled = !state.isSubmitting,
                isError = state.errorMessage != null,
                focusRequester = focus.username,
                keyboardType = KeyboardType.Text,
                imeAction = ImeAction.Next,
                onImeAction = {
                    onFieldAdvance(TvLoginField.Password)
                    focus.password.requestFocus()
                },
                leadingIcon = MarinerIcon.Account,
                contentType = ContentType.Username,
                fieldGeometry = fieldGeometry,
                onFieldFocus = onFieldFocus,
                onFieldEdit = onFieldEdit,
                onDown = { focus.password.requestFocus() },
                onUp = if (summaryAddress != null && showSummary) {
                    { focus.changeServer.requestFocus() }
                } else {
                    null
                },
                onEnter = {
                    onFieldAdvance(TvLoginField.Password)
                    focus.password.requestFocus()
                }
            )
            TvLoginField(
                field = TvLoginField.Password,
                value = state.password,
                onValueChange = onPasswordChange,
                label = stringResource(R.string.tvLogin_password),
                placeholder = stringResource(R.string.tvLogin_passwordPlaceholder),
                enabled = !state.isSubmitting,
                isError = state.errorMessage != null,
                focusRequester = focus.password,
                isPassword = true,
                imeAction = ImeAction.Done,
                onImeAction = submitFromPassword,
                leadingIcon = MarinerIcon.Lock,
                contentType = ContentType.Password,
                fieldGeometry = fieldGeometry,
                onFieldFocus = onFieldFocus,
                onFieldEdit = onFieldEdit,
                onDown = { focus.connectButton.requestFocus() },
                onUp = { focus.username.requestFocus() },
                onEnter = submitFromPassword
            )
            state.errorMessage?.let { message ->
                TvLoginFeedback(
                    message = message,
                    accent = MarinerPalette.Error,
                    icon = MarinerIcon.Warning
                )
            }
            val connectText = stringResource(
                if (state.isSubmitting) R.string.tvLogin_connecting else R.string.tvLogin_connect
            )
            TvActionButton(
                text = connectText,
                onClick = onSubmit,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus.connectButton),
                enabled = state.canSubmit,
                onClickLabel = connectText
            )
        }
    }
}

@Composable
private fun TvLoginField(
    field: TvLoginField,
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    enabled: Boolean,
    isError: Boolean,
    focusRequester: FocusRequester,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction,
    onImeAction: (() -> Unit)?,
    leadingIcon: MarinerIcon,
    fieldGeometry: TvLoginFieldGeometry,
    onFieldFocus: (TvLoginField, Boolean) -> Unit,
    onFieldEdit: (TvLoginField) -> Unit,
    onDown: () -> Unit,
    onEnter: () -> Unit,
    onUp: (() -> Unit)? = null,
    isPassword: Boolean = false,
    contentType: ContentType? = null
) {
    var focused by remember { mutableStateOf(false) }
    MarinerTextField(
        value = value,
        onValueChange = onValueChange,
        label = label,
        placeholder = placeholder,
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { coordinates ->
                fieldGeometry.onFieldPositioned(field, coordinates)
            }
            .onFocusChanged { focusState ->
                focused = focusState.isFocused
                onFieldFocus(field, focusState.isFocused)
            }
            .tvLoginFieldKeys(
                onEdit = { onFieldEdit(field) },
                onDown = onDown,
                onUp = onUp,
                onEnter = onEnter
            ),
        enabled = enabled,
        isPassword = isPassword,
        keyboardType = keyboardType,
        imeAction = imeAction,
        // A focused error field keeps the Port Light focus ring; the separate
        // inline error message carries the error semantics and text.
        isError = isError && !focused,
        focusRequester = focusRequester,
        onImeAction = onImeAction,
        leadingIcon = leadingIcon,
        contentType = contentType,
        capitalization = KeyboardCapitalization.None,
        autoCorrectEnabled = false
    )
}

/**
 * Keeps remote D-pad traversal and hardware keyboard Enter deterministic on
 * TV text fields while leaving left/right cursor movement to the platform
 * field. Center deliberately enters editing and opens the TV keyboard.
 */
private fun Modifier.tvLoginFieldKeys(
    onEdit: () -> Unit,
    onDown: () -> Unit,
    onUp: (() -> Unit)? = null,
    onEnter: () -> Unit
): Modifier = onPreviewKeyEvent { event ->
    when (event.key) {
        Key.DirectionCenter -> {
            if (event.type == KeyEventType.KeyDown) {
                onEdit()
            }
            true
        }
        Key.DirectionDown -> {
            if (event.type == KeyEventType.KeyDown) {
                onDown()
            }
            true
        }
        Key.DirectionUp -> {
            if (onUp != null) {
                if (event.type == KeyEventType.KeyDown) {
                    onUp()
                }
                true
            } else {
                false
            }
        }
        Key.Enter, Key.NumPadEnter -> {
            if (event.type == KeyEventType.KeyUp) {
                onEnter()
            }
            true
        }
        else -> false
    }
}
