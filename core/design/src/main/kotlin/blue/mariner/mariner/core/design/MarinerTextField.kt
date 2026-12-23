package blue.mariner.mariner.core.design

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActionScope
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.editableText
import androidx.compose.ui.semantics.inputText
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import kotlinx.coroutines.flow.collect

@Composable
fun MarinerTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    enabled: Boolean = true,
    isPassword: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    isError: Boolean = false,
    focusRequester: FocusRequester? = null,
    onImeAction: (() -> Unit)? = null,
    leadingIcon: MarinerIcon? = null,
    contentType: ContentType? = null,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.Unspecified,
    autoCorrectEnabled: Boolean? = null
) {
    if (isPassword) {
        MarinerSecureTextField(
            value = value,
            onValueChange = onValueChange,
            label = label,
            modifier = modifier,
            placeholder = placeholder,
            enabled = enabled,
            imeAction = imeAction,
            isError = isError,
            focusRequester = focusRequester,
            onImeAction = onImeAction,
            leadingIcon = leadingIcon,
            contentType = contentType,
            capitalization = capitalization,
            autoCorrectEnabled = autoCorrectEnabled
        )
        return
    }
    val latestOnImeAction = rememberUpdatedState(onImeAction)
    val hasImeAction = onImeAction != null
    val keyboardActions = remember(hasImeAction) {
        if (hasImeAction) {
            val handleAction: KeyboardActionScope.() -> Unit = {
                latestOnImeAction.value?.invoke()
            }
            KeyboardActions(
                onDone = handleAction,
                onGo = handleAction,
                onNext = handleAction,
                onPrevious = handleAction,
                onSearch = handleAction,
                onSend = handleAction
            )
        } else {
            KeyboardActions.Default
        }
    }
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val autofillType = contentType
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier
            .then(
                if (focusRequester != null) {
                    Modifier.focusRequester(focusRequester)
                } else {
                    Modifier
                }
            )
            .then(
                if (autofillType != null) {
                    Modifier.semantics { this.contentType = autofillType }
                } else {
                    Modifier
                }
            )
            .heightIn(min = MarinerSpacing.minTouchTarget),
        enabled = enabled,
        label = { Text(text = label) },
        placeholder = placeholder?.let { text ->
            { Text(text = text, color = MarinerPalette.TextMuted) }
        },
        leadingIcon = leadingIcon?.let { icon ->
            {
                FieldLeadingIcon(
                    icon = icon,
                    tint = if (focused) MarinerPalette.PortLight else MarinerPalette.TextMuted
                )
            }
        },
        isError = isError,
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            capitalization = capitalization,
            autoCorrectEnabled = autoCorrectEnabled,
            keyboardType = keyboardType,
            imeAction = imeAction
        ),
        keyboardActions = keyboardActions,
        shape = RoundedCornerShape(MarinerRadius.medium),
        textStyle = MaterialTheme.typography.bodyLarge,
        colors = marinerTextFieldColors(),
        interactionSource = interactionSource
    )
}

@Composable
private fun MarinerSecureTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier,
    placeholder: String?,
    enabled: Boolean,
    imeAction: ImeAction,
    isError: Boolean,
    focusRequester: FocusRequester?,
    onImeAction: (() -> Unit)?,
    leadingIcon: MarinerIcon?,
    contentType: ContentType?,
    capitalization: KeyboardCapitalization,
    autoCorrectEnabled: Boolean?
) {
    val state = remember { TextFieldState(initialText = value) }
    val maskedText = remember(state.text.length) {
        AnnotatedString(SECURE_TEXT_MASK_CHARACTER.repeat(state.text.length))
    }
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    val latestValue by rememberUpdatedState(value)
    val latestOnImeAction = rememberUpdatedState(onImeAction)
    val hasImeAction = onImeAction != null
    val keyboardActionHandler = remember(hasImeAction) {
        if (hasImeAction) {
            KeyboardActionHandler { latestOnImeAction.value?.invoke() }
        } else {
            null
        }
    }
    LaunchedEffect(value) {
        if (state.text.toString() != value) {
            state.setTextAndPlaceCursorAtEnd(value)
        }
    }
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect { text ->
            if (text != latestValue) {
                latestOnValueChange(text)
            }
        }
    }
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val autofillType = contentType
    OutlinedSecureTextField(
        state = state,
        modifier = modifier
            .then(
                if (focusRequester != null) {
                    Modifier.focusRequester(focusRequester)
                } else {
                    Modifier
                }
            )
            .then(
                if (autofillType != null) {
                    Modifier.semantics { this.contentType = autofillType }
                } else {
                    Modifier
                }
            )
            .semantics {
                // Compose's secure field publishes untransformed text as both
                // EditableText and InputText despite masking the visual glyphs.
                // Keep the accessible value masked with the same length so
                // TalkBack cursor/selection and all editing/autofill actions work.
                editableText = maskedText
                inputText = maskedText
            }
            .heightIn(min = MarinerSpacing.minTouchTarget),
        enabled = enabled,
        textStyle = MaterialTheme.typography.bodyLarge,
        label = { Text(text = label) },
        placeholder = placeholder?.let { text ->
            { Text(text = text, color = MarinerPalette.TextMuted) }
        },
        leadingIcon = leadingIcon?.let { icon ->
            {
                FieldLeadingIcon(
                    icon = icon,
                    tint = if (focused) MarinerPalette.PortLight else MarinerPalette.TextMuted
                )
            }
        },
        isError = isError,
        keyboardOptions = KeyboardOptions(
            capitalization = capitalization,
            autoCorrectEnabled = autoCorrectEnabled,
            keyboardType = KeyboardType.Password,
            imeAction = imeAction
        ),
        onKeyboardAction = keyboardActionHandler,
        shape = RoundedCornerShape(MarinerRadius.medium),
        colors = marinerTextFieldColors(),
        interactionSource = interactionSource
    )
}

private const val SECURE_TEXT_MASK_CHARACTER: String = "\u2022"

@Composable
private fun FieldLeadingIcon(icon: MarinerIcon, tint: Color) {
    Icon(
        painter = painterResource(icon.resourceId),
        contentDescription = null,
        modifier = Modifier.size(MarinerSpacing.xl),
        tint = tint
    )
}

@Composable
private fun marinerTextFieldColors(): TextFieldColors = OutlinedTextFieldDefaults.colors(
    focusedTextColor = MarinerPalette.OnSurface,
    unfocusedTextColor = MarinerPalette.OnSurface,
    disabledTextColor = MarinerPalette.TextMuted,
    errorTextColor = MarinerPalette.OnSurface,
    focusedContainerColor = MarinerPalette.SurfaceContainerLow,
    unfocusedContainerColor = MarinerPalette.SurfaceContainerLow,
    disabledContainerColor = MarinerPalette.SurfaceContainerLowest,
    errorContainerColor = MarinerPalette.SurfaceContainerLow,
    cursorColor = MarinerPalette.PortLight,
    errorCursorColor = MarinerPalette.Error,
    focusedBorderColor = MarinerPalette.PortLight,
    unfocusedBorderColor = MarinerPalette.Outline,
    disabledBorderColor = MarinerPalette.OutlineVariant,
    errorBorderColor = MarinerPalette.Error,
    focusedLabelColor = MarinerPalette.PortLight,
    unfocusedLabelColor = MarinerPalette.OnSurfaceVariant,
    disabledLabelColor = MarinerPalette.TextMuted,
    errorLabelColor = MarinerPalette.Error,
    focusedPlaceholderColor = MarinerPalette.TextMuted,
    unfocusedPlaceholderColor = MarinerPalette.TextMuted,
    disabledPlaceholderColor = MarinerPalette.TextMuted,
    errorPlaceholderColor = MarinerPalette.TextMuted,
    errorSupportingTextColor = MarinerPalette.Error
)
