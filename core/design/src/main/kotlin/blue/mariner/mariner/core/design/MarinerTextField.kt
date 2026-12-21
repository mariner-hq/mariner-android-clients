package blue.mariner.mariner.core.design

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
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
import androidx.compose.ui.text.input.ImeAction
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
    isError: Boolean = false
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
            isError = isError
        )
        return
    }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.heightIn(min = MarinerSpacing.minTouchTarget),
        enabled = enabled,
        label = { Text(text = label) },
        placeholder = placeholder?.let { text ->
            { Text(text = text) }
        },
        isError = isError,
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboardType,
            imeAction = imeAction
        ),
        shape = RoundedCornerShape(MarinerRadius.medium),
        textStyle = MaterialTheme.typography.bodyLarge,
        colors = marinerTextFieldColors()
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
    isError: Boolean
) {
    val state = remember { TextFieldState(initialText = value) }
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    val latestValue by rememberUpdatedState(value)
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
    OutlinedSecureTextField(
        state = state,
        modifier = modifier.heightIn(min = MarinerSpacing.minTouchTarget),
        enabled = enabled,
        textStyle = MaterialTheme.typography.bodyLarge,
        label = { Text(text = label) },
        placeholder = placeholder?.let { text ->
            { Text(text = text) }
        },
        isError = isError,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            imeAction = imeAction
        ),
        shape = RoundedCornerShape(MarinerRadius.medium),
        colors = marinerTextFieldColors()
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
