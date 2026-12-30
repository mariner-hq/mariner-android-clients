package blue.mariner.mariner.discovery

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerIconButton
import blue.mariner.mariner.core.design.MarinerIconGlyph
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTextField

internal val CompactSearchControlsHeight = MarinerSpacing.minTouchTarget * 8f

private const val ACCESSIBILITY_SCOPE_MENU_SCALE = 1.5f

@Composable
internal fun SearchControls(
    state: SearchUiState,
    horizontalPadding: Dp,
    inlineScope: Boolean,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onScopeChange: (SearchScope) -> Unit,
    onClearQuery: () -> Unit
) {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    val loading = state.result as? SearchResultState.Loading
    val canSubmit = loading == null || loading.fromDebounce
    // The IME can commit text and send Search before the next composition.
    var validSubmission by remember(state.query, loading) {
        mutableStateOf(canSubmit && state.query.isNotBlank())
    }
    val submit = {
        if (validSubmission) {
            dismissEditing(focusManager, keyboardController)
            onSubmit()
        }
    }
    val clear = {
        validSubmission = false
        onClearQuery()
        focusRequester.requestFocus()
        Unit
    }
    Layout(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                horizontal = horizontalPadding,
                vertical = MarinerSpacing.xs
            ),
        content = {
            SearchQueryField(
                state = state,
                onQueryChange = { value ->
                    validSubmission = value.isNotBlank() &&
                        (canSubmit || value.trim() != loading?.query)
                    onQueryChange(value)
                },
                onSubmit = submit,
                onClear = clear,
                focusRequester = focusRequester,
                modifier = Modifier
            )
            SearchSubmitButton(
                enabled = canSubmit,
                onSubmit = submit,
                modifier = Modifier
            )
            SearchScopeControl(
                scope = state.scope,
                compact = inlineScope,
                onScopeChange = onScopeChange,
                modifier = Modifier
            )
        }
    ) { measurables, constraints ->
        val fieldMeasurable = measurables[0]
        val submitMeasurable = measurables[1]
        val scopeMeasurable = measurables[2]
        val spacing = MarinerSpacing.sm.roundToPx()
        val width = constraints.maxWidth
        val submitMinWidth = minOf(MarinerSpacing.minTouchTarget.roundToPx(), width)
        if (inlineScope) {
            val scopePlaceable = scopeMeasurable.measure(
                constraints.copy(minWidth = 0, maxWidth = width)
            )
            val reserved = scopePlaceable.width + spacing * 2
            val submitMaxWidth = (width - reserved).coerceAtLeast(submitMinWidth)
            val submitPlaceable = submitMeasurable.measure(
                constraints.copy(minWidth = submitMinWidth, maxWidth = submitMaxWidth)
            )
            val fieldWidth = (width - scopePlaceable.width - submitPlaceable.width - spacing * 2)
                .coerceAtLeast(0)
            val fieldPlaceable = fieldMeasurable.measure(
                constraints.copy(minWidth = fieldWidth, maxWidth = fieldWidth)
            )
            val height = maxOf(
                fieldPlaceable.height,
                submitPlaceable.height,
                scopePlaceable.height
            )
            layout(width, height) {
                val submitX = fieldPlaceable.width + spacing
                val scopeX = submitX + submitPlaceable.width + spacing
                fieldPlaceable.placeRelative(0, (height - fieldPlaceable.height) / 2)
                submitPlaceable.placeRelative(submitX, (height - submitPlaceable.height) / 2)
                scopePlaceable.placeRelative(scopeX, (height - scopePlaceable.height) / 2)
            }
        } else {
            val submitPlaceable = submitMeasurable.measure(
                constraints.copy(minWidth = submitMinWidth, maxWidth = width)
            )
            val fieldWidth = (width - submitPlaceable.width - spacing).coerceAtLeast(0)
            val fieldPlaceable = fieldMeasurable.measure(
                constraints.copy(minWidth = fieldWidth, maxWidth = fieldWidth)
            )
            val rowHeight = maxOf(fieldPlaceable.height, submitPlaceable.height)
            val scopePlaceable = scopeMeasurable.measure(
                constraints.copy(minWidth = width, maxWidth = width)
            )
            val height = rowHeight + spacing + scopePlaceable.height
            layout(width, height) {
                fieldPlaceable.placeRelative(0, (rowHeight - fieldPlaceable.height) / 2)
                submitPlaceable.placeRelative(
                    fieldPlaceable.width + spacing,
                    (rowHeight - submitPlaceable.height) / 2
                )
                scopePlaceable.placeRelative(0, rowHeight + spacing)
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
internal fun searchScopeLabel(scope: SearchScope): String = stringResource(
    when (scope) {
        SearchScope.All -> R.string.search_scopeAll
        SearchScope.Movies -> R.string.search_scopeMovies
        SearchScope.Tv -> R.string.search_scopeTv
        SearchScope.People -> R.string.search_scopePeople
    }
)

@Composable
private fun SearchScopeControl(
    scope: SearchScope,
    compact: Boolean,
    onScopeChange: (SearchScope) -> Unit,
    modifier: Modifier = Modifier
) {
    val fontScale = LocalDensity.current.fontScale
    val useMenu = compact || fontScale >= ACCESSIBILITY_SCOPE_MENU_SCALE
    if (useMenu) {
        SearchScopeMenu(
            scope = scope,
            onScopeChange = onScopeChange,
            fillWidth = !compact,
            modifier = modifier
        )
    } else {
        SearchScopeChips(
            scope = scope,
            onScopeChange = onScopeChange,
            modifier = modifier
        )
    }
}

@Composable
private fun SearchScopeMenu(
    scope: SearchScope,
    onScopeChange: (SearchScope) -> Unit,
    fillWidth: Boolean,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val currentLabel = searchScopeLabel(scope)
    val scopeLabel = stringResource(R.string.search_scopeLabel)
    val description = stringResource(
        R.string.browse_controlValueFormat,
        scopeLabel,
        currentLabel
    )
    Box(modifier = modifier) {
        MarinerSecondaryButton(
            text = if (fillWidth) description else currentLabel,
            onClick = { expanded = true },
            modifier = Modifier
                .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
                .testTag("search-scope-menu")
                .semantics {
                    contentDescription = description
                    stateDescription = currentLabel
                }
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            SearchScope.entries.forEach { option ->
                val optionLabel = searchScopeLabel(option)
                DropdownMenuItem(
                    modifier = Modifier
                        .heightIn(min = MarinerSpacing.minTouchTarget)
                        .testTag("search-scope-option-${option.name.lowercase()}")
                        .semantics {
                            selected = option == scope
                            role = Role.RadioButton
                        },
                    text = {
                        Text(
                            text = optionLabel,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MarinerPalette.OnSurface
                        )
                    },
                    trailingIcon = if (option == scope) {
                        { MarinerIconGlyph(MarinerIcon.Check) }
                    } else {
                        null
                    },
                    onClick = {
                        expanded = false
                        onScopeChange(option)
                    }
                )
            }
        }
    }
}

@Composable
private fun SearchScopeChips(
    scope: SearchScope,
    onScopeChange: (SearchScope) -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MarinerRadius.medium))
            .background(MarinerPalette.SurfaceContainerLow)
            .selectableGroup()
    ) {
        // Share spare space across the actual touch targets. Long translations scroll
        // as a group only when their combined intrinsic widths exceed the viewport.
        Layout(
            modifier = Modifier.horizontalScroll(rememberScrollState()).widthIn(min = maxWidth),
            content = {
                SearchScope.entries.forEach { option ->
                    SearchScopeChip(
                        scope = option,
                        selected = option == scope,
                        onClick = { onScopeChange(option) }
                    )
                }
            }
        ) { tabs, constraints ->
            val widths = tabs.map { it.maxIntrinsicWidth(Constraints.Infinity) }
            val spare = (constraints.minWidth - widths.sum()).coerceAtLeast(0)
            val cells = tabs.mapIndexed { index, tab ->
                val extra = spare / tabs.size + if (index < spare % tabs.size) 1 else 0
                tab.measure(Constraints.fixedWidth(widths[index] + extra))
            }
            layout(cells.sumOf { it.width }, cells.maxOf { it.height }) {
                var start = 0
                cells.forEach { cell ->
                    cell.placeRelative(start, 0)
                    start += cell.width
                }
            }
        }
    }
}

@Composable
private fun SearchScopeChip(scope: SearchScope, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .defaultMinSize(
                minWidth = MarinerSpacing.minTouchTarget,
                minHeight = MarinerSpacing.minTouchTarget
            )
            .testTag("search-scope-${scope.name.lowercase()}")
            .clip(RoundedCornerShape(MarinerRadius.medium))
            .background(
                if (selected) {
                    MarinerPalette.PrimaryActionContainer
                } else {
                    MarinerPalette.SurfaceContainerLow
                }
            )
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = MarinerSpacing.sm),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = searchScopeLabel(scope),
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) MarinerPalette.PrimaryActionContent else MarinerPalette.OnSurface
        )
    }
}

@Composable
private fun SearchQueryField(
    state: SearchUiState,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier
) {
    val clearLabel = stringResource(R.string.search_clearQuery)
    MarinerTextField(
        value = state.query,
        onValueChange = onQueryChange,
        label = stringResource(R.string.search_fieldLabel),
        placeholder = stringResource(R.string.search_fieldPlaceholder),
        modifier = modifier.testTag("search-field"),
        keyboardType = KeyboardType.Text,
        imeAction = ImeAction.Search,
        focusRequester = focusRequester,
        onImeAction = onSubmit,
        trailingIcon = if (state.query.isNotEmpty()) {
            {
                MarinerIconButton(
                    icon = MarinerIcon.Close,
                    contentDescription = clearLabel,
                    onClick = onClear,
                    modifier = Modifier.testTag("search-clear-query")
                )
            }
        } else {
            null
        }
    )
}

@Composable
private fun SearchSubmitButton(enabled: Boolean, onSubmit: () -> Unit, modifier: Modifier) {
    MarinerPrimaryButton(
        text = stringResource(R.string.search_submit),
        onClick = onSubmit,
        modifier = modifier.testTag("search-submit"),
        useBrandAccent = true,
        enabled = enabled
    )
}
