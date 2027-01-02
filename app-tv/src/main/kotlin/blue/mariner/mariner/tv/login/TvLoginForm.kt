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

@Composable
internal fun TvLoginForm(
    layout: TvLoginLayout,
    state: TvLoginUiState,
    step: TvLoginStep,
    notice: String?,
    focus: TvLoginFocus,
    onServerAddressChange: (String) -> Unit,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onAdvanceFromServer: () -> Unit,
    onChangeServer: () -> Unit,
    onSubmit: () -> Unit,
    onStartDeviceSignIn: (() -> Unit)?,
    modifier: Modifier = Modifier,
    availableHeight: Dp,
    fieldGeometry: TvLoginFieldGeometry
) {
    val verticalSpacing = when {
        (layout.imeVisible || layout.isLargeText) && state.errorMessage != null -> MarinerSpacing.xs
        layout.imeVisible || layout.isLargeText -> MarinerSpacing.sm
        else -> MarinerSpacing.md
    }
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(verticalSpacing)
    ) {
        if (!layout.imeVisible) {
            Text(
                text = stringResource(R.string.tvLogin_title),
                style = if (layout.isLargeText) {
                    MaterialTheme.typography.titleLarge
                } else {
                    MaterialTheme.typography.headlineMedium
                },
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
                focus = focus,
                verticalSpacing = verticalSpacing,
                fieldGeometry = fieldGeometry,
                onServerAddressChange = onServerAddressChange,
                onAdvanceFromServer = onAdvanceFromServer
            )
            TvLoginStep.Credentials -> TvLoginCredentialsStep(
                state = state,
                focus = focus,
                verticalSpacing = verticalSpacing,
                availableHeight = availableHeight,
                imeVisible = layout.imeVisible,
                fieldGeometry = fieldGeometry,
                onUsernameChange = onUsernameChange,
                onPasswordChange = onPasswordChange,
                onChangeServer = onChangeServer,
                onStartDeviceSignIn = onStartDeviceSignIn,
                onSubmit = onSubmit
            )
        }
        if (!layout.imeVisible && !layout.isSplit) {
            TvLoginPrivacyNote(modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
internal fun TvLoginWarning(serverAddress: String) {
    val address = TvLoginFlow.effectiveHttpWarningAddress(serverAddress) ?: return
    TvLoginFeedback(
        message = stringResource(R.string.tvLogin_cleartextWarning),
        accent = MarinerPalette.Warning,
        icon = MarinerIcon.Lock,
        detail = address
    )
}

@Composable
private fun TvLoginError(message: String?) {
    if (message == null) return
    TvLoginFeedback(message = message, accent = MarinerPalette.Error, icon = MarinerIcon.Warning)
}

@Composable
private fun TvLoginServerStep(
    state: TvLoginUiState,
    focus: TvLoginFocus,
    verticalSpacing: Dp,
    fieldGeometry: TvLoginFieldGeometry,
    onServerAddressChange: (String) -> Unit,
    onAdvanceFromServer: () -> Unit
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
            focus = focus,
            keyboardType = KeyboardType.Uri,
            imeAction = ImeAction.Next,
            leadingIcon = MarinerIcon.Server,
            fieldGeometry = fieldGeometry,
            onDown = { focus.continueButton.requestFocus() },
            onEnter = onAdvanceFromServer
        )
        TvLoginWarning(state.serverAddress)
        TvLoginError(state.errorMessage)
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
    focus: TvLoginFocus,
    verticalSpacing: Dp,
    availableHeight: Dp,
    imeVisible: Boolean,
    fieldGeometry: TvLoginFieldGeometry,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onChangeServer: () -> Unit,
    onStartDeviceSignIn: (() -> Unit)?,
    onSubmit: () -> Unit
) {
    val summaryAddress = TvLoginFlow.displayServerAddress(state)
    val density = LocalDensity.current
    val minimumSummaryPx = with(density) { MarinerSpacing.minTouchTarget.roundToPx() }
    val spacingPx = with(density) { verticalSpacing.roundToPx() }
    val availablePx = with(density) { availableHeight.roundToPx() }
    var priorityHeightPx by remember(density) { mutableStateOf(0) }
    var summaryHeightPx by remember(density) { mutableStateOf(minimumSummaryPx) }
    // With the keyboard open, reserve the measured IME-safe viewport for the
    // warning, fields, error and Connect before keeping the server summary.
    val summaryFits = priorityHeightPx > 0 &&
        priorityHeightPx + spacingPx + summaryHeightPx <= availablePx
    // Floating TV keyboards can report IME visible with a smaller (or zero)
    // reported inset than their visual keyboard. An error needs the full
    // viewport for the warning, focused fields, message and Connect, so the
    // summary yields deterministically while editing an error and returns
    // when the keyboard is dismissed.
    val errorEditing = imeVisible && state.errorMessage != null
    val showSummary = !errorEditing && (!imeVisible || summaryFits)
    Column(verticalArrangement = Arrangement.spacedBy(verticalSpacing)) {
        if (summaryAddress != null && showSummary) {
            Box(
                modifier = Modifier.onSizeChanged { size ->
                    summaryHeightPx = size.height
                }
            ) {
                TvLoginServerSummary(
                    serverAddress = summaryAddress,
                    enabled = !state.isSubmitting,
                    focusRequester = focus.changeServer,
                    compact = !imeVisible && state.errorMessage != null,
                    onChangeServer = onChangeServer
                )
            }
        }
        Column(
            modifier = Modifier.onSizeChanged { size -> priorityHeightPx = size.height },
            verticalArrangement = Arrangement.spacedBy(verticalSpacing)
        ) {
            TvLoginWarning(state.serverAddress)
            TvLoginField(
                field = TvLoginField.Username,
                value = state.username,
                onValueChange = onUsernameChange,
                label = stringResource(R.string.tvLogin_username),
                placeholder = stringResource(R.string.tvLogin_usernamePlaceholder),
                enabled = !state.isSubmitting,
                isError = state.errorMessage != null,
                focus = focus,
                keyboardType = KeyboardType.Text,
                imeAction = ImeAction.Next,
                leadingIcon = MarinerIcon.Account,
                contentType = ContentType.Username,
                fieldGeometry = fieldGeometry,
                onDown = { focus.requester(TvLoginField.Password).requestFocus() },
                onUp = if (summaryAddress != null && showSummary) {
                    { focus.changeServer.requestFocus() }
                } else {
                    null
                },
                onEnter = {
                    focus.advance(TvLoginField.Username, TvLoginField.Password)
                    focus.requester(TvLoginField.Password).requestFocus()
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
                focus = focus,
                isPassword = true,
                imeAction = ImeAction.Done,
                leadingIcon = MarinerIcon.Lock,
                contentType = ContentType.Password,
                fieldGeometry = fieldGeometry,
                onDown = {
                    if (!state.canSubmit && onStartDeviceSignIn != null) {
                        focus.codeButton.requestFocus()
                    } else {
                        focus.connectButton.requestFocus()
                    }
                },
                onUp = { focus.requester(TvLoginField.Username).requestFocus() },
                onEnter = onSubmit
            )
            TvLoginError(state.errorMessage)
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
        if (onStartDeviceSignIn != null) {
            TvActionButton(
                text = stringResource(R.string.tvLogin_useCode),
                onClick = {
                    focus.dismiss()
                    onStartDeviceSignIn()
                },
                modifier = Modifier.fillMaxWidth().focusRequester(focus.codeButton),
                enabled = !state.isSubmitting,
                primary = false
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
    focus: TvLoginFocus,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction,
    leadingIcon: MarinerIcon,
    fieldGeometry: TvLoginFieldGeometry,
    onDown: () -> Unit,
    onEnter: () -> Unit,
    onUp: (() -> Unit)? = null,
    isPassword: Boolean = false,
    contentType: ContentType? = null
) {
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
            .onFocusChanged { focus.onFocusChanged(field, it.isFocused) }
            .tvLoginFieldKeys(
                onEdit = { focus.edit(field) },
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
        isError = isError && focus.focused != field,
        focusRequester = focus.requester(field),
        onImeAction = onEnter,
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
    val action = when (event.key) {
        Key.DirectionCenter -> onEdit
        Key.DirectionDown -> onDown
        Key.DirectionUp -> onUp ?: return@onPreviewKeyEvent false
        Key.Enter, Key.NumPadEnter -> {
            if (event.type == KeyEventType.KeyUp) onEnter()
            return@onPreviewKeyEvent true
        }
        else -> return@onPreviewKeyEvent false
    }
    if (event.type == KeyEventType.KeyDown) action()
    true
}
