package blue.mariner.mariner.tv.discovery

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.LayoutDirection
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSearchTextField
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvActionButton
import blue.mariner.mariner.tv.components.TvBackArrow
import blue.mariner.mariner.tv.components.TvFocusableSurface
import blue.mariner.mariner.tv.navigation.LocalTvNavigationFocusScope

@Composable
internal fun TvSearchQuery(
    query: String,
    loading: Boolean,
    queryFocus: FocusRequester,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onBack: () -> Unit
) {
    val backFocus = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val imeVisible = WindowInsets.isImeVisible
    val navigationScope = LocalTvNavigationFocusScope.current
    val layoutDirection = LocalLayoutDirection.current
    val isRtl = layoutDirection == LayoutDirection.Rtl
    val towardRailKey = if (isRtl) Key.DirectionRight else Key.DirectionLeft
    val queryState = remember {
        TextFieldState(initialText = query, initialSelection = TextRange.Zero)
    }
    val queryLayout = remember { QueryLayoutHolder() }
    val latestQuery by rememberUpdatedState(query)
    val latestOnQueryChange by rememberUpdatedState(onQueryChange)
    LaunchedEffect(query) {
        if (queryState.text.toString() != query) {
            queryState.edit {
                replace(0, length, query)
                selection = TextRange.Zero
            }
        }
    }
    LaunchedEffect(queryState) {
        snapshotFlow { queryState.text.toString() }.collect { text ->
            if (text != latestQuery) {
                latestOnQueryChange(text)
            }
        }
    }
    BackHandler(enabled = imeVisible) {
        keyboardController?.hide()
    }
    val submit = {
        val text = queryState.text.toString()
        if (text != latestQuery) latestOnQueryChange(text)
        keyboardController?.hide()
        onSubmit()
    }
    Row(
        modifier = Modifier.fillMaxWidth()
            .padding(horizontal = MarinerSpacing.lg)
            .padding(top = MarinerSpacing.xs, bottom = MarinerSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        val back = stringResource(R.string.tvCommon_back)
        TvFocusableSurface(
            onClick = onBack,
            onClickLabel = back,
            modifier = Modifier.size(MarinerSpacing.minTouchTarget)
                .focusRequester(backFocus)
                .focusProperties { down = queryFocus }
                .semantics { contentDescription = back },
            containerColor = Color.Transparent,
            idleBorder = null,
            shape = CircleShape
        ) {
            TvBackArrow(
                modifier = Modifier.align(Alignment.Center).size(MarinerSpacing.xxl),
                tint = MarinerPalette.OnSurface
            )
        }
        MarinerSearchTextField(
            state = queryState,
            leadingIcon = MarinerIcon.Search,
            label = stringResource(R.string.tvSearch_fieldLabel),
            placeholder = stringResource(R.string.tvSearch_fieldPlaceholder),
            modifier = Modifier
                .weight(1f)
                .focusProperties { up = backFocus }
                .onPreviewKeyEvent { event ->
                    val escape = event.type == KeyEventType.KeyDown &&
                        event.key == towardRailKey &&
                        !event.isShiftPressed &&
                        !event.isCtrlPressed &&
                        !event.isAltPressed &&
                        !event.isMetaPressed &&
                        isSearchCursorBoundary(
                            layout = queryLayout.value,
                            textLength = queryState.text.length,
                            selection = queryState.selection,
                            isComposing = queryState.composition != null,
                            direction = towardRailKey
                        ) &&
                        navigationScope != null
                    if (escape) {
                        keyboardController?.hide()
                        navigationScope.requestRailFocus()
                        true
                    } else {
                        false
                    }
                },
            focusRequester = queryFocus,
            onImeAction = submit,
            onTextLayout = { layout -> queryLayout.value = layout }
        )
        TvActionButton(
            text = stringResource(R.string.tvSearch_submit),
            onClick = submit,
            enabled = !loading,
            onClickLabel = stringResource(R.string.tvSearch_submitDescription)
        )
    }
}

private class QueryLayoutHolder {
    var value: TextLayoutResult? = null
}

internal fun isSearchCursorBoundary(
    layout: TextLayoutResult?,
    textLength: Int,
    selection: TextRange,
    isComposing: Boolean,
    direction: Key
): Boolean {
    if (layout == null || !selection.collapsed || isComposing) {
        return false
    }
    if (direction != Key.DirectionLeft && direction != Key.DirectionRight) {
        return false
    }
    if (layout.layoutInput.text.length != textLength) {
        return false
    }
    val offset = selection.start
    if (offset !in 0..textLength) {
        return false
    }
    val line = layout.getLineForOffset(offset)
    if (line !in 0 until layout.lineCount) {
        return false
    }
    val cursor = layout.getCursorRect(offset)
    return when (direction) {
        Key.DirectionLeft ->
            cursor.left <= layout.getLineLeft(line) + CURSOR_BOUNDARY_TOLERANCE_PX
        Key.DirectionRight ->
            cursor.right >= layout.getLineRight(line) - CURSOR_BOUNDARY_TOLERANCE_PX
        else -> false
    }
}

private const val CURSOR_BOUNDARY_TOLERANCE_PX = 0.5f
