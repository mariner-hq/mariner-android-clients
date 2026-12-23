package blue.mariner.mariner.tv.browse

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvEmptyState
import blue.mariner.mariner.tv.components.TvErrorState
import blue.mariner.mariner.tv.components.TvLoadingState
import blue.mariner.mariner.tv.components.TvNoticeBanner
import blue.mariner.mariner.tv.components.TvTopBar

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
    val selected = state.selectedLibrary
    val backFocus = remember { FocusRequester() }
    LaunchedEffect(selected, state.libraries, state.entries) {
        val needsBackFocus = if (selected == null) {
            state.libraries == TvLibrariesState.Loading
        } else {
            state.entries == TvEntriesState.Loading || state.entries == TvEntriesState.None
        }
        if (needsBackFocus) {
            backFocus.requestFocus()
        }
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        TvTopBar(
            title = selected?.name ?: stringResource(R.string.tvShell_libraries),
            backText = stringResource(R.string.tvCommon_back),
            onBack = onBack,
            backFocusRequester = backFocus
        )
        if (selected == null) {
            LibrariesContent(
                state = state.libraries,
                onRetry = onRetryLibraries,
                onRefresh = onRefreshLibraries,
                onOpenLibrary = onOpenLibrary,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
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
        is TvLibrariesState.Loaded -> {
            if (state.libraries.isEmpty()) {
                Column(
                    modifier = modifier.padding(MarinerSpacing.lg),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    state.refreshError?.let {
                        TvNoticeBanner(
                            message = it,
                            accent = MarinerPalette.Error,
                            modifier = Modifier.padding(bottom = MarinerSpacing.md)
                        )
                    }
                    TvEmptyState(
                        title = stringResource(R.string.tvBrowse_emptyLibrariesTitle),
                        message = stringResource(R.string.tvBrowse_emptyLibrariesMessage),
                        actionText = stringResource(R.string.tvCommon_refresh),
                        onAction = onRefresh
                    )
                }
                return
            }
            val gridState = rememberLazyGridState()
            val rowFocus = remember(gridState) { TvGridRowFocus(gridState) }
            val requesters = remember { mutableMapOf<String, FocusRequester>() }
            var focusedLibraryId by rememberSaveable { mutableStateOf<String?>(null) }
            val libraryIds = state.libraries.map { it.id }
            val hasSavedFocus = focusedLibraryId?.let { it in libraryIds } == true
            LaunchedEffect(libraryIds.firstOrNull(), hasSavedFocus, libraryIds.size) {
                val targetId = focusedLibraryId?.takeIf { it in libraryIds }
                    ?: libraryIds.firstOrNull()
                if (targetId != null) {
                    requesters[targetId]?.requestFocus()
                }
            }
            Column(modifier = modifier) {
                LibraryHeader(
                    countLabel = stringResource(R.string.tvBrowse_loadingLibraries),
                    isRefreshing = state.isRefreshing,
                    onRefresh = onRefresh,
                    showLabel = false
                )
                state.refreshError?.let {
                    TvNoticeBanner(
                        message = it,
                        accent = MarinerPalette.Error,
                        modifier = Modifier.padding(horizontal = MarinerSpacing.lg)
                    )
                }
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = MarinerSpacing.minTouchTarget * 5),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    state = gridState,
                    contentPadding = PaddingValues(MarinerSpacing.lg),
                    verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
                    horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
                ) {
                    itemsIndexed(
                        items = state.libraries,
                        key = { index, library -> "${library.id}-$index" }
                    ) { index, library ->
                        val requester = remember(library.id) { FocusRequester() }
                        SideEffect { requesters[library.id] = requester }
                        DisposableEffect(rowFocus, index, requester) {
                            rowFocus.register(index, requester)
                            onDispose { rowFocus.unregister(index, requester) }
                        }
                        LibraryCard(
                            library = library,
                            modifier = Modifier
                                .focusRequester(requester)
                                .onKeyEvent { event ->
                                    rowFocus.handleHorizontalKey(event, index)
                                }
                                .onFocusChanged {
                                    if (it.isFocused) focusedLibraryId = library.id
                                },
                            onClick = { onOpenLibrary(library) }
                        )
                    }
                }
            }
        }
    }
}
