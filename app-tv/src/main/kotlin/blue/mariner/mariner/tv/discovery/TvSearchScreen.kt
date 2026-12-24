package blue.mariner.mariner.tv.discovery

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.LayoutDirection
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.core.design.MarinerSearchTextField
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvActionButton
import blue.mariner.mariner.tv.components.TvEmptyState
import blue.mariner.mariner.tv.components.TvErrorState
import blue.mariner.mariner.tv.components.TvLoadingState
import blue.mariner.mariner.tv.components.TvTopBar
import blue.mariner.mariner.tv.navigation.LocalTvNavigationFocusScope
import kotlinx.coroutines.flow.collect

@Composable
fun TvSearchRoute(
    onBack: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    viewModel: TvSearchViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    TvSearchScreen(
        state = state,
        onQueryChange = viewModel::onQueryChange,
        onSubmit = viewModel::submit,
        onRetry = viewModel::retry,
        onLoadMore = viewModel::loadMore,
        onSuggestionClick = viewModel::onSuggestionClick,
        onBack = onBack,
        onOpenItem = onOpenItem,
        onOpenShow = onOpenShow
    )
}

@Composable
fun TvSearchScreen(
    state: TvSearchUiState,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onSuggestionClick: (String) -> Unit,
    onBack: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val queryFocus = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val imeVisible = WindowInsets.isImeVisible
    val navigationScope = LocalTvNavigationFocusScope.current
    val layoutDirection = LocalLayoutDirection.current
    val isRtl = layoutDirection == LayoutDirection.Rtl
    val towardRailKey = if (isRtl) Key.DirectionRight else Key.DirectionLeft
    val queryState = remember {
        TextFieldState(initialText = state.query, initialSelection = TextRange.Zero)
    }
    val queryLayout = remember { QueryLayoutHolder() }
    val latestState by rememberUpdatedState(state)
    val latestOnQueryChange by rememberUpdatedState(onQueryChange)
    LaunchedEffect(state.query) {
        if (queryState.text.toString() != state.query) {
            queryState.edit {
                replace(0, length, state.query)
                selection = TextRange.Zero
            }
        }
    }
    LaunchedEffect(queryState) {
        snapshotFlow { queryState.text.toString() }.collect { text ->
            if (text != latestState.query) {
                latestOnQueryChange(text)
            }
        }
    }
    BackHandler(enabled = imeVisible) {
        keyboardController?.hide()
    }
    LaunchedEffect(Unit) { queryFocus.requestFocus() }
    LaunchedEffect(state.result) {
        when (state.result) {
            TvSearchResultState.Idle,
            is TvSearchResultState.Loading -> queryFocus.requestFocus()
            is TvSearchResultState.Error,
            is TvSearchResultState.Success -> Unit
        }
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        TvTopBar(
            title = stringResource(R.string.tvSearch_title),
            backText = stringResource(R.string.tvCommon_back),
            onBack = onBack
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = MarinerSpacing.lg, vertical = MarinerSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
            ) {
                MarinerSearchTextField(
                    state = queryState,
                    label = stringResource(R.string.tvSearch_fieldLabel),
                    placeholder = stringResource(R.string.tvSearch_fieldPlaceholder),
                    modifier = Modifier
                        .weight(1f)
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
                    onImeAction = {
                        val text = queryState.text.toString()
                        if (text != latestState.query) {
                            latestOnQueryChange(text)
                        }
                        onSubmit()
                    },
                    onTextLayout = { layout -> queryLayout.value = layout }
                )
                TvActionButton(
                    text = stringResource(R.string.tvSearch_submit),
                    onClick = onSubmit,
                    enabled = state.result !is TvSearchResultState.Loading,
                    onClickLabel = stringResource(R.string.tvSearch_submitDescription)
                )
            }
        }
        when (val result = state.result) {
            TvSearchResultState.Idle -> TvEmptyState(
                title = stringResource(R.string.tvSearch_initialTitle),
                message = stringResource(R.string.tvSearch_initialMessage),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is TvSearchResultState.Loading -> TvLoadingState(
                message = stringResource(R.string.tvSearch_loading),
                contentDescription = stringResource(R.string.tvSearch_loadingAccessibility),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is TvSearchResultState.Error -> TvErrorState(
                title = stringResource(R.string.tvSearch_errorTitle),
                message = result.message,
                onRetry = onRetry,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is TvSearchResultState.Success -> key(result.query) {
                TvSearchResults(
                    result = result,
                    fallbackFocus = queryFocus,
                    onLoadMore = onLoadMore,
                    onSuggestionClick = onSuggestionClick,
                    onOpenItem = onOpenItem,
                    onOpenShow = onOpenShow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
            }
        }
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
