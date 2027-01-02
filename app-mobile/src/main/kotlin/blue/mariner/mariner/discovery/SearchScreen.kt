package blue.mariner.mariner.discovery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerInlineError
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTopBar

@Composable
fun SearchRoute(
    onBack: (() -> Unit)? = null,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    onOpenPerson: ((String, String) -> Unit)? = null,
    reselectToken: Long = 0L,
    viewModel: SearchViewModel = hiltViewModel(),
    onOpenGenres: (() -> Unit)? = null,
    onOpenPeople: (() -> Unit)? = null,
    onOpenCollections: (() -> Unit)? = null
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) { viewModel.resume() }
    SearchScreen(
        state = state,
        onQueryChange = viewModel::onQueryChange,
        onScopeChange = viewModel::onScopeChange,
        onClearQuery = viewModel::clearQuery,
        onSubmit = viewModel::submit,
        onRetry = viewModel::retry,
        onLoadMore = viewModel::loadMore,
        onSuggestionClick = viewModel::onSuggestionClick,
        onBack = onBack,
        onOpenItem = onOpenItem,
        onOpenShow = onOpenShow,
        onOpenPerson = onOpenPerson,
        onOpenGenres = onOpenGenres,
        onOpenPeople = onOpenPeople,
        onOpenCollections = onOpenCollections,
        reselectToken = reselectToken
    )
}

private val searchResultIdentitySaver = Saver<Long, Any>(
    save = { identity -> identity },
    restore = { saved -> (saved as? Long)?.takeIf { it > 0L } ?: 0L }
)

@Composable
fun SearchScreen(
    state: SearchUiState,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onSuggestionClick: (String) -> Unit,
    onBack: (() -> Unit)?,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenPerson: ((String, String) -> Unit)? = null,
    reselectToken: Long = 0L,
    onScopeChange: (SearchScope) -> Unit = {},
    onClearQuery: () -> Unit = {},
    onOpenGenres: (() -> Unit)? = null,
    onOpenPeople: (() -> Unit)? = null,
    onOpenCollections: (() -> Unit)? = null
) {
    val gridState = rememberLazyGridState()
    val presentation = state.presentation()
    var handledReselect by rememberSaveable { mutableLongStateOf(reselectToken) }
    LaunchedEffect(reselectToken) {
        if (reselectToken != handledReselect) {
            handledReselect = reselectToken
            if (presentation is SearchPresentation.Results) {
                gridState.scrollToItem(0)
            }
        }
    }
    var handledResultId by rememberSaveable(stateSaver = searchResultIdentitySaver) {
        mutableLongStateOf(0L)
    }
    var pendingResultReset by rememberSaveable { mutableStateOf(false) }
    val resultId = (state.result as? SearchResultState.Success)?.resultId ?: 0L
    val queryBlank = state.query.trim().isEmpty()
    LaunchedEffect(resultId, queryBlank) {
        if (queryBlank) {
            if (handledResultId != 0L) pendingResultReset = true
            return@LaunchedEffect
        }
        if (resultId == 0L) return@LaunchedEffect
        if (pendingResultReset ||
            (handledResultId != 0L && handledResultId != resultId)
        ) {
            gridState.scrollToItem(0)
        }
        pendingResultReset = false
        handledResultId = resultId
    }
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MarinerPalette.Background)
            .safeDrawingPadding()
    ) {
        val compactControls = maxHeight < CompactSearchControlsHeight
        val horizontalPadding = SearchLayoutMetrics.horizontalPadding(maxWidth)
        val inlineScope = compactControls && maxWidth >= MarinerSpacing.minTouchTarget * 9
        Column(modifier = Modifier.fillMaxSize()) {
            if (!compactControls) {
                MarinerTopBar(
                    modifier = Modifier.padding(horizontal = horizontalPadding - MarinerSpacing.sm),
                    title = stringResource(R.string.search_title),
                    backContentDescription = if (onBack != null) {
                        stringResource(R.string.common_back)
                    } else {
                        null
                    },
                    onBack = onBack
                )
            }
            SearchControls(
                state = state,
                horizontalPadding = horizontalPadding,
                inlineScope = inlineScope,
                onQueryChange = onQueryChange,
                onSubmit = onSubmit,
                onScopeChange = onScopeChange,
                onClearQuery = onClearQuery
            )
            (state.result as? SearchResultState.Success)?.refreshError?.let { message ->
                MarinerInlineError(
                    message = message,
                    retryText = stringResource(R.string.common_tryAgain),
                    onRetry = onRetry,
                    modifier = Modifier.padding(horizontal = horizontalPadding)
                )
            }
            when (presentation) {
                SearchPresentation.Discovery -> SearchDiscoveryState(
                    onOpenGenres = onOpenGenres,
                    onOpenPeople = onOpenPeople,
                    onOpenCollections = onOpenCollections,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = horizontalPadding)
                        .weight(1f)
                        .testTag("search-discovery")
                )
                SearchPresentation.Loading -> DetailLoadingState(
                    contentDescription = stringResource(R.string.search_loadingAccessibility),
                    message = stringResource(R.string.search_loading),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
                is SearchPresentation.Failed -> DetailErrorState(
                    title = stringResource(R.string.search_errorTitle),
                    message = presentation.message,
                    retryText = stringResource(R.string.common_tryAgain),
                    onRetry = onRetry,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
                is SearchPresentation.Results -> SearchResultsGrid(
                    presentation = presentation,
                    listState = gridState,
                    compact = compactControls,
                    onLoadMore = onLoadMore,
                    onSuggestionClick = onSuggestionClick,
                    onOpenItem = onOpenItem,
                    onOpenShow = onOpenShow,
                    onOpenPerson = onOpenPerson,
                    onScopeChange = onScopeChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
                is SearchPresentation.Empty -> SearchEmptyState(
                    result = presentation.result,
                    onSuggestionClick = onSuggestionClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
                is SearchPresentation.TabEmpty -> SearchTabEmptyState(
                    presentation = presentation,
                    onSuggestionClick = onSuggestionClick,
                    onScopeChange = onScopeChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
                is SearchPresentation.FilteredEmptyYet -> SearchFilteredEmptyState(
                    presentation = presentation,
                    onSuggestionClick = onSuggestionClick,
                    onLoadMore = onLoadMore,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
            }
        }
    }
}
