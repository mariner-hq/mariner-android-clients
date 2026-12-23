package blue.mariner.mariner.discovery

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTextField

@Composable
internal fun SearchControls(
    state: SearchUiState,
    compact: Boolean,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit
) {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val canSubmit = state.result !is SearchResultState.Loading
    val validQuery = state.query.trim().isNotEmpty()
    val submit = {
        if (canSubmit && validQuery) {
            dismissEditing(focusManager, keyboardController)
            onSubmit()
        }
    }
    Layout(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                horizontal = MarinerSpacing.lg,
                vertical = if (compact) MarinerSpacing.xs else MarinerSpacing.md
            ),
        content = {
            SearchQueryField(
                state = state,
                onQueryChange = onQueryChange,
                onSubmit = submit,
                modifier = Modifier
            )
            SearchSubmitButton(
                state = state,
                onSubmit = submit,
                modifier = Modifier
            )
        }
    ) { measurables, constraints ->
        val fieldMeasurable = measurables[0]
        val submitMeasurable = measurables[1]
        val spacing = MarinerSpacing.sm.roundToPx()
        if (compact) {
            val submitMinWidth = minOf(
                MarinerSpacing.minTouchTarget.roundToPx(),
                constraints.maxWidth
            )
            val submitPlaceable = submitMeasurable.measure(
                constraints.copy(
                    minWidth = submitMinWidth,
                    maxWidth = constraints.maxWidth
                )
            )
            val fieldWidth = (constraints.maxWidth - submitPlaceable.width - spacing)
                .coerceAtLeast(0)
            val fieldPlaceable = fieldMeasurable.measure(
                constraints.copy(minWidth = fieldWidth, maxWidth = fieldWidth)
            )
            val height = maxOf(fieldPlaceable.height, submitPlaceable.height)
            layout(constraints.maxWidth, height) {
                fieldPlaceable.placeRelative(0, (height - fieldPlaceable.height) / 2)
                submitPlaceable.placeRelative(
                    fieldPlaceable.width + spacing,
                    (height - submitPlaceable.height) / 2
                )
            }
        } else {
            val width = constraints.maxWidth
            val fieldPlaceable = fieldMeasurable.measure(
                constraints.copy(minWidth = width, maxWidth = width)
            )
            val submitPlaceable = submitMeasurable.measure(
                constraints.copy(minWidth = width, maxWidth = width)
            )
            val height = fieldPlaceable.height + spacing + submitPlaceable.height
            layout(width, height) {
                fieldPlaceable.placeRelative(0, 0)
                submitPlaceable.placeRelative(0, fieldPlaceable.height + spacing)
            }
        }
    }
}

private fun dismissEditing(
    focusManager: FocusManager,
    keyboardController: SoftwareKeyboardController?
) {
    keyboardController?.hide()
    focusManager.clearFocus()
}

@Composable
private fun SearchQueryField(
    state: SearchUiState,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier
) {
    MarinerTextField(
        value = state.query,
        onValueChange = onQueryChange,
        label = stringResource(R.string.search_fieldLabel),
        placeholder = stringResource(R.string.search_fieldPlaceholder),
        modifier = modifier.testTag("search-field"),
        keyboardType = KeyboardType.Text,
        imeAction = ImeAction.Search,
        onImeAction = onSubmit
    )
}

@Composable
private fun SearchSubmitButton(state: SearchUiState, onSubmit: () -> Unit, modifier: Modifier) {
    MarinerPrimaryButton(
        text = stringResource(R.string.search_submit),
        onClick = onSubmit,
        modifier = modifier.testTag("search-submit"),
        enabled = state.result !is SearchResultState.Loading
    )
}
