package blue.mariner.mariner.tv.discovery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTextField
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.account.TvAvatarCatalog
import blue.mariner.mariner.tv.account.TvHeadshotAvatar
import blue.mariner.mariner.tv.components.TvActionButton
import blue.mariner.mariner.tv.components.TvEmptyState
import blue.mariner.mariner.tv.components.TvErrorState
import blue.mariner.mariner.tv.components.TvLoadingState
import blue.mariner.mariner.tv.components.TvNoticeBanner
import blue.mariner.mariner.tv.components.TvTopBar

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
                MarinerTextField(
                    value = state.query,
                    onValueChange = onQueryChange,
                    label = stringResource(R.string.tvSearch_fieldLabel),
                    placeholder = stringResource(R.string.tvSearch_fieldPlaceholder),
                    modifier = Modifier.weight(1f),
                    keyboardType = KeyboardType.Text,
                    imeAction = ImeAction.Search,
                    focusRequester = queryFocus,
                    onImeAction = onSubmit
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
            is TvSearchResultState.Success -> SearchSuccess(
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

@Composable
private fun SearchSuccess(
    result: TvSearchResultState.Success,
    fallbackFocus: FocusRequester,
    onLoadMore: () -> Unit,
    onSuggestionClick: (String) -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val separator = stringResource(R.string.tvCommon_listSeparator)
    val noArtwork = stringResource(R.string.tvCommon_noArtwork)
    val suggestionFocus = remember { FocusRequester() }
    val firstItemFocus = remember { FocusRequester() }
    val loadMoreFocus = remember { FocusRequester() }
    var loadMoreRequested by remember { mutableStateOf(false) }
    var initialized by remember { mutableStateOf(false) }
    var lastQuery by remember { mutableStateOf<String?>(null) }
    val hasLoadedResults = result.items.isNotEmpty() || result.people.isNotEmpty()
    val resultCount = if (result.total >
        0
    ) {
        result.total
    } else {
        (result.items.size + result.people.size).toLong()
    }
    val firstResultFocus = when {
        result.suggestion != null -> suggestionFocus
        result.items.isNotEmpty() -> firstItemFocus
        else -> fallbackFocus
    }
    LaunchedEffect(
        result.query,
        result.suggestion,
        result.items.size,
        result.people.size,
        result.isLoadingMore,
        result.loadMoreError,
        result.hasMore
    ) {
        val queryChanged = !initialized || lastQuery != result.query
        if (queryChanged) {
            initialized = true
            lastQuery = result.query
            loadMoreRequested = false
            firstResultFocus.requestFocus()
        } else if (result.isLoadingMore) {
            firstResultFocus.requestFocus()
        } else if (loadMoreRequested) {
            loadMoreRequested = false
            if (result.hasMore || result.loadMoreError != null) {
                loadMoreFocus.requestFocus()
            } else {
                firstResultFocus.requestFocus()
            }
        } else if (result.loadMoreError != null && result.hasMore) {
            loadMoreFocus.requestFocus()
        } else {
            firstResultFocus.requestFocus()
        }
    }
    if (!hasLoadedResults && result.suggestion == null) {
        TvEmptyState(
            title = stringResource(R.string.tvSearch_noResultsTitle),
            message = stringResource(R.string.tvSearch_noResultsMessage, result.query),
            modifier = modifier
        )
        return
    }
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(MarinerSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.lg)
    ) {
        result.suggestion?.let { suggestion ->
            TvActionButton(
                text = stringResource(R.string.tvSearch_suggestion, suggestion),
                onClick = { onSuggestionClick(suggestion) },
                modifier = Modifier.focusRequester(suggestionFocus),
                primary = false,
                onClickLabel = stringResource(R.string.tvSearch_suggestionAction, suggestion)
            )
        }
        if (hasLoadedResults) {
            Text(
                text = stringResource(R.string.tvSearch_resultCount, resultCount),
                style = MaterialTheme.typography.labelLarge,
                color = MarinerPalette.OnSurfaceVariant
            )
        }
        if (result.items.isNotEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                TvDetailSectionHeader(title = stringResource(R.string.tvSearch_items))
                result.items.forEachIndexed { index, item ->
                    val subtitle = listOfNotNull(item.subtitle, item.metadata)
                        .joinToString(separator)
                        .takeIf { it.isNotEmpty() }
                    TvDetailDestinationRow(
                        title = item.title,
                        subtitle = subtitle,
                        onClickLabel = stringResource(R.string.tvBrowse_openEntry, item.title),
                        onClick = {
                            when (item.kind) {
                                TvEntryKind.Show -> onOpenShow(item.id)
                                TvEntryKind.Item -> onOpenItem(item.id)
                            }
                        },
                        modifier = if (index == 0) {
                            Modifier.focusRequester(firstItemFocus)
                        } else {
                            Modifier
                        },
                        showArtwork = true,
                        artworkPath = item.artworkPath,
                        artworkDescription = if (item.hasArtwork) null else noArtwork
                    )
                }
            }
        }
        if (result.people.isNotEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                TvDetailSectionHeader(title = stringResource(R.string.tvSearch_people))
                Text(
                    text = stringResource(R.string.tvSearch_peopleReadOnly),
                    style = MaterialTheme.typography.bodySmall,
                    color = MarinerPalette.OnSurfaceVariant
                )
                result.people.forEach { person ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = MarinerSpacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
                    ) {
                        TvHeadshotAvatar(
                            initials = TvAvatarCatalog.initialsFor(person.name),
                            headshotPath = person.headshotPath,
                            modifier = Modifier.size(MarinerSpacing.minTouchTarget)
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
                        ) {
                            Text(
                                text = person.name,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MarinerPalette.OnSurface
                            )
                            person.subtitle?.let { subtitle ->
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MarinerPalette.OnSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
        result.loadMoreError?.let { message ->
            TvNoticeBanner(message = message, accent = MarinerPalette.Error)
        }
        if (result.hasMore) {
            TvActionButton(
                text = stringResource(
                    if (result.isLoadingMore) {
                        R.string.tvCommon_loadingMore
                    } else {
                        R.string.tvCommon_loadMore
                    }
                ),
                onClick = {
                    loadMoreRequested = true
                    onLoadMore()
                },
                modifier = Modifier.focusRequester(loadMoreFocus),
                enabled = !result.isLoadingMore,
                primary = false
            )
        } else if (hasLoadedResults) {
            Text(
                text = stringResource(R.string.tvSearch_endOfResults),
                style = MaterialTheme.typography.bodySmall,
                color = MarinerPalette.OnSurfaceVariant
            )
        }
    }
}
