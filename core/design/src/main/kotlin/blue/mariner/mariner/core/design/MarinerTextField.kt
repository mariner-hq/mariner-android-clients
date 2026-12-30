package blue.mariner.mariner.core.design

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActionScope
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldLineLimits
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.editableText
import androidx.compose.ui.semantics.inputText
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import java.lang.ref.WeakReference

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
    autoCorrectEnabled: Boolean? = null,
    trailingIcon: (@Composable () -> Unit)? = null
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
    val keyboardActions = rememberMarinerKeyboardActions(onImeAction)
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val autofillType = contentType
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier
            .marinerFieldPreferences(focusRequester, autofillType)
            .heightIn(min = MarinerSpacing.minTouchTarget),
        enabled = enabled,
        label = { FieldLabel(label) },
        placeholder = placeholder?.let { text ->
            { FieldPlaceholder(text) }
        },
        leadingIcon = leadingIcon?.let { icon ->
            { FieldLeadingIcon(icon = icon, focused = focused) }
        },
        trailingIcon = trailingIcon,
        isError = isError,
        singleLine = true,
        keyboardOptions = marinerKeyboardOptions(
            keyboardType = keyboardType,
            imeAction = imeAction,
            capitalization = capitalization,
            autoCorrectEnabled = autoCorrectEnabled
        ),
        keyboardActions = keyboardActions,
        shape = RoundedCornerShape(MarinerRadius.medium),
        textStyle = MaterialTheme.typography.bodyLarge,
        colors = marinerTextFieldColors(),
        interactionSource = interactionSource
    )
}

/**
 * Single-line search field whose caller owns selection and composing state.
 *
 * This is an explicit non-sensitive search API: it always uses a plain text
 * keyboard, the search IME action and no autofill content type. Password,
 * secure, and credential fields must use [MarinerTextField] with
 * `isPassword = true` so they stay on the masked secure path.
 */
@Composable
fun MarinerSearchTextField(
    state: TextFieldState,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    enabled: Boolean = true,
    isError: Boolean = false,
    focusRequester: FocusRequester? = null,
    onImeAction: (() -> Unit)? = null,
    leadingIcon: MarinerIcon? = null,
    onTextLayout: (TextLayoutResult) -> Unit = {}
) {
    MarinerOutlinedTextField(
        state = state,
        label = label,
        modifier = modifier,
        placeholder = placeholder,
        enabled = enabled,
        keyboardOptions = marinerKeyboardOptions(
            keyboardType = KeyboardType.Text,
            imeAction = ImeAction.Search,
            capitalization = KeyboardCapitalization.Unspecified,
            autoCorrectEnabled = null
        ),
        onImeAction = onImeAction,
        isError = isError,
        focusRequester = focusRequester,
        leadingIcon = leadingIcon,
        contentType = null,
        onTextLayout = onTextLayout
    )
}

@Composable
private fun MarinerOutlinedTextField(
    state: TextFieldState,
    label: String,
    modifier: Modifier,
    placeholder: String?,
    enabled: Boolean,
    keyboardOptions: KeyboardOptions,
    onImeAction: (() -> Unit)?,
    isError: Boolean,
    focusRequester: FocusRequester?,
    leadingIcon: MarinerIcon?,
    contentType: ContentType?,
    onTextLayout: (TextLayoutResult) -> Unit = {}
) {
    val keyboardActionHandler = rememberMarinerKeyboardActionHandler(onImeAction)
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    OutlinedTextField(
        state = state,
        modifier = modifier
            .marinerFieldPreferences(focusRequester, contentType)
            .heightIn(min = MarinerSpacing.minTouchTarget),
        enabled = enabled,
        label = { FieldLabel(label) },
        placeholder = placeholder?.let { text ->
            { FieldPlaceholder(text) }
        },
        leadingIcon = leadingIcon?.let { icon ->
            { FieldLeadingIcon(icon = icon, focused = focused) }
        },
        isError = isError,
        keyboardOptions = keyboardOptions,
        onKeyboardAction = keyboardActionHandler,
        lineLimits = TextFieldLineLimits.SingleLine,
        onTextLayout = { getResult ->
            getResult()?.let(onTextLayout)
        },
        shape = RoundedCornerShape(MarinerRadius.medium),
        textStyle = MaterialTheme.typography.bodyLarge,
        colors = marinerTextFieldColors(),
        interactionSource = interactionSource
    )
}

private const val MAX_PENDING_SECURE_EDITS = 64

private class SecureFieldEdits(initialValue: String, private val report: (String) -> Unit) :
    InputTransformation {
    val state = TextFieldState(initialText = initialValue)
    private var external = initialValue
    private val pending = mutableListOf<WeakReference<String>>()

    // Report user edits before Enter or Done can run. Leave selection and composing
    // text in Compose's buffer, including when the parent echoes an earlier edit.
    override fun TextFieldBuffer.transformInput() {
        val text = asCharSequence()
        if (text.contentEquals(originalText)) return
        // A user deletion needs its own identity, distinct from an external "" reset.
        val next = if (text.isEmpty()) String() else text.toString()
        pending.removeAll { it.get() == null }
        if (pending.size == MAX_PENDING_SECURE_EDITS) pending.removeAt(0)
        pending.add(WeakReference(next))
        report(next)
    }

    fun synchronize(value: String) {
        if (value == external) return
        external = value
        // The parent passes back the same String. Track identity without keeping
        // password history alive. A fresh value or explicit clear is authoritative.
        val echo = pending.indexOfFirst { it.get() === value }
        if (echo >= 0) {
            pending.subList(0, echo + 1).clear()
            return
        }
        pending.clear()
        if (!value.contentEquals(state.text)) state.setTextAndPlaceCursorAtEnd(value)
    }
}

@Composable
private fun rememberMarinerKeyboardActions(onImeAction: (() -> Unit)?): KeyboardActions {
    val latestOnImeAction = rememberUpdatedState(onImeAction)
    val hasImeAction = onImeAction != null
    return remember(hasImeAction) {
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
}

@Composable
private fun rememberMarinerKeyboardActionHandler(
    onImeAction: (() -> Unit)?
): KeyboardActionHandler? {
    val latestOnImeAction = rememberUpdatedState(onImeAction)
    val hasImeAction = onImeAction != null
    return remember(hasImeAction) {
        if (hasImeAction) {
            KeyboardActionHandler { latestOnImeAction.value?.invoke() }
        } else {
            null
        }
    }
}

private fun marinerKeyboardOptions(
    keyboardType: KeyboardType,
    imeAction: ImeAction,
    capitalization: KeyboardCapitalization,
    autoCorrectEnabled: Boolean?
): KeyboardOptions = KeyboardOptions(
    capitalization = capitalization,
    autoCorrectEnabled = autoCorrectEnabled,
    keyboardType = keyboardType,
    imeAction = imeAction
)

private fun Modifier.marinerFieldPreferences(
    focusRequester: FocusRequester?,
    contentType: ContentType?
): Modifier = this
    .then(
        if (focusRequester != null) {
            Modifier.focusRequester(focusRequester)
        } else {
            Modifier
        }
    )
    .then(
        if (contentType != null) {
            Modifier.semantics { this.contentType = contentType }
        } else {
            Modifier
        }
    )

@Composable
private fun FieldLabel(text: String) {
    Text(text = text)
}

@Composable
private fun FieldPlaceholder(text: String) {
    Text(text = text, color = MarinerPalette.TextMuted)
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
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    val edits = remember { SecureFieldEdits(value) { latestOnValueChange(it) } }
    SideEffect { edits.synchronize(value) }
    val state = edits.state
    val maskedText = remember(state.text.length) {
        AnnotatedString(SECURE_TEXT_MASK_CHARACTER.repeat(state.text.length))
    }
    val keyboardActionHandler = rememberMarinerKeyboardActionHandler(onImeAction)
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val autofillType = contentType
    OutlinedSecureTextField(
        state = state,
        inputTransformation = edits,
        modifier = modifier
            .marinerFieldPreferences(focusRequester, autofillType)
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
        label = { FieldLabel(label) },
        placeholder = placeholder?.let { text ->
            { FieldPlaceholder(text) }
        },
        leadingIcon = leadingIcon?.let { icon ->
            { FieldLeadingIcon(icon = icon, focused = focused) }
        },
        isError = isError,
        keyboardOptions = marinerKeyboardOptions(
            keyboardType = KeyboardType.Password,
            imeAction = imeAction,
            capitalization = capitalization,
            autoCorrectEnabled = autoCorrectEnabled
        ),
        onKeyboardAction = keyboardActionHandler,
        shape = RoundedCornerShape(MarinerRadius.medium),
        colors = marinerTextFieldColors(),
        interactionSource = interactionSource
    )
}

private const val SECURE_TEXT_MASK_CHARACTER: String = "\u2022"

@Composable
private fun FieldLeadingIcon(icon: MarinerIcon, focused: Boolean) {
    Icon(
        painter = painterResource(icon.resourceId),
        contentDescription = null,
        modifier = Modifier.size(MarinerSpacing.xl),
        tint = if (focused) MarinerPalette.PortLightForeground else MarinerPalette.TextMuted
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
    cursorColor = MarinerPalette.PortLightForeground,
    errorCursorColor = MarinerPalette.Error,
    focusedBorderColor = MarinerPalette.PortLightForeground,
    unfocusedBorderColor = MarinerPalette.Outline,
    disabledBorderColor = MarinerPalette.OutlineVariant,
    errorBorderColor = MarinerPalette.Error,
    focusedLabelColor = MarinerPalette.PortLightForeground,
    unfocusedLabelColor = MarinerPalette.OnSurfaceVariant,
    disabledLabelColor = MarinerPalette.TextMuted,
    errorLabelColor = MarinerPalette.Error,
    focusedPlaceholderColor = MarinerPalette.TextMuted,
    unfocusedPlaceholderColor = MarinerPalette.TextMuted,
    disabledPlaceholderColor = MarinerPalette.TextMuted,
    errorPlaceholderColor = MarinerPalette.TextMuted,
    errorSupportingTextColor = MarinerPalette.Error
)
