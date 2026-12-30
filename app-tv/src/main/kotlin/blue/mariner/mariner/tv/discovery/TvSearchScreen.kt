package blue.mariner.mariner.tv.discovery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvEmptyState
import blue.mariner.mariner.tv.components.TvErrorState
import blue.mariner.mariner.tv.components.TvLoadingState
import blue.mariner.mariner.tv.navigation.LocalTvNavigationFocusScope
import blue.mariner.mariner.tv.navigation.discoveryFocusGroup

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
    val navigation = LocalTvNavigationFocusScope.current
    if (state.result == TvSearchResultState.Idle || state.result is TvSearchResultState.Loading) {
        LaunchedEffect(state.result) { queryFocus.requestFocus() }
    }
    val title = stringResource(R.string.tvSearch_title)
    Column(
        modifier = modifier
            // At the last result row, geometric focus search can pick a lower rail tab.
            .focusProperties {
                onExit = {
                    if (requestedFocusDirection == FocusDirection.Down) cancelFocusChange()
                }
            }
            .discoveryFocusGroup(navigation)
            .fillMaxSize()
            .semantics { paneTitle = title }
            .background(MarinerPalette.Background)
            .safeDrawingPadding()
    ) {
        TvSearchQuery(
            query = state.query,
            queryFromEditor = state.queryFromEditor,
            loading = state.result is TvSearchResultState.Loading,
            queryFocus = queryFocus,
            onQueryChange = onQueryChange,
            onSubmit = onSubmit,
            onBack = onBack
        )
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
