package blue.mariner.mariner.tv.browse

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvActionButton
import blue.mariner.mariner.tv.components.TvErrorState
import blue.mariner.mariner.tv.components.TvLoadingState
import blue.mariner.mariner.tv.components.TvTopBar
import blue.mariner.mariner.tv.navigation.LocalTvNavigationFocusScope
import blue.mariner.mariner.tv.navigation.discoveryFocusGroup

@Composable
fun TvBrowseRoute(
    onBack: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    viewModel: TvBrowseViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.loadLibraries() }
    BackHandler(enabled = state.selectedLibrary != null) { viewModel.closeLibrary() }
    TvBrowseScreen(
        state = state,
        onBack = {
            if (state.selectedLibrary != null) viewModel.closeLibrary() else onBack()
        },
        onRetryLibraries = viewModel::retryLibraries,
        onRefreshLibraries = viewModel::refreshLibraries,
        onOpenLibrary = viewModel::openLibrary,
        onRetryEntries = viewModel::retryEntries,
        onRefreshEntries = viewModel::refreshEntries,
        onLoadMore = viewModel::loadMore,
        onOpenItem = onOpenItem,
        onOpenShow = onOpenShow
    )
}

@Composable
fun TvBrowseScreen(
    state: TvBrowseUiState,
    onBack: () -> Unit,
    onRetryLibraries: () -> Unit,
    onRefreshLibraries: () -> Unit,
    onOpenLibrary: (TvLibraryUi) -> Unit,
    onRetryEntries: () -> Unit,
    onRefreshEntries: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val libraryState = rememberSaveableStateHolder()
    val selected = state.selectedLibrary
    val backFocus = remember { FocusRequester() }
    val navigation = LocalTvNavigationFocusScope.current
    val needsBackFocus = if (selected == null) {
        state.libraries == TvLibrariesState.Loading
    } else {
        state.entries == TvEntriesState.Loading || state.entries == TvEntriesState.None
    }
    if (needsBackFocus) {
        LaunchedEffect(selected?.id) { backFocus.requestFocus() }
    }
    Column(
        modifier = modifier
            .discoveryFocusGroup(navigation)
            .fillMaxSize()
            .background(MarinerPalette.Background)
            .safeDrawingPadding()
    ) {
        TvTopBar(
            title = selected?.name ?: stringResource(R.string.tvShell_libraries),
            backText = stringResource(R.string.tvCommon_back),
            onBack = onBack,
            backFocusRequester = backFocus
        ) {
            val entries = state.entries as? TvEntriesState.Loaded
            val libraries = state.libraries as? TvLibrariesState.Loaded
            if (selected == null && libraries != null && libraries.libraries.isNotEmpty()) {
                BrowseRefresh(libraries.isRefreshing, onRefreshLibraries)
            } else if (selected != null && entries != null && entries.entries.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.tvCommon_itemCount, entries.total),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.OnSurfaceVariant
                )
                BrowseRefresh(entries.isRefreshing, onRefreshEntries)
            }
        }
        if (selected == null) {
            libraryState.SaveableStateProvider("libraries") {
                LibrariesContent(
                    state = state.libraries,
                    onRetry = onRetryLibraries,
                    onRefresh = onRefreshLibraries,
                    onOpenLibrary = onOpenLibrary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
            }
        } else {
            EntriesContent(
                state = state.entries,
                onRetry = onRetryEntries,
                onRefresh = onRefreshEntries,
                onLoadMore = onLoadMore,
                onOpenItem = onOpenItem,
                onOpenShow = onOpenShow,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
}

@Composable
private fun LibrariesContent(
    state: TvLibrariesState,
    onRetry: () -> Unit,
    onRefresh: () -> Unit,
    onOpenLibrary: (TvLibraryUi) -> Unit,
    modifier: Modifier = Modifier
) {
    when (state) {
        TvLibrariesState.Loading -> TvLoadingState(
            message = stringResource(R.string.tvBrowse_loadingLibraries),
            modifier = modifier
        )
        is TvLibrariesState.Error -> TvErrorState(
            title = stringResource(R.string.tvBrowse_couldNotLoadLibraries),
            message = state.message,
            onRetry = onRetry,
            modifier = modifier
        )
        is TvLibrariesState.Loaded -> TvBrowseGrid(
            cards = state.libraries,
            identity = TvLibraryUi::id,
            expandPair = true,
            minimumWidth = MarinerSpacing.minTouchTarget * 5,
            emptyTitle = stringResource(R.string.tvBrowse_emptyLibrariesTitle),
            emptyMessage = stringResource(R.string.tvBrowse_emptyLibrariesMessage),
            isRefreshing = state.isRefreshing,
            refreshError = state.refreshError,
            onRefresh = onRefresh,
            modifier = modifier
        ) { library, target ->
            LibraryCard(library, target) { onOpenLibrary(library) }
        }
    }
}

@Composable
private fun BrowseRefresh(isRefreshing: Boolean, onRefresh: () -> Unit) {
    TvActionButton(
        text = stringResource(R.string.tvCommon_refresh),
        onClick = onRefresh,
        enabled = !isRefreshing,
        primary = false,
        onClickLabel = stringResource(R.string.tvBrowse_refreshDescription)
    )
}
