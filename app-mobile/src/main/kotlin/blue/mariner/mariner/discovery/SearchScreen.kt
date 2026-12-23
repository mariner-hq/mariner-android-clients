package blue.mariner.mariner.discovery

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerInlineError
import blue.mariner.mariner.core.design.MarinerListRow
import blue.mariner.mariner.core.design.MarinerMessage
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTopBar
import blue.mariner.mariner.people.PersonInitialsAvatar

private val CompactSearchControlsHeight = MarinerSpacing.minTouchTarget * 4f

@Composable
fun SearchRoute(
    onBack: (() -> Unit)? = null,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    onOpenPerson: ((String, String) -> Unit)? = null,
    reselectToken: Long = 0L,
    viewModel: SearchViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    SearchScreen(
        state = state,
        onQueryChange = viewModel::onQueryChange,
        onSubmit = viewModel::submit,
        onRetry = viewModel::retry,
        onLoadMore = viewModel::loadMore,
        onSuggestionClick = viewModel::onSuggestionClick,
        onBack = onBack,
        onOpenItem = onOpenItem,
        onOpenShow = onOpenShow,
        onOpenPerson = onOpenPerson,
        reselectToken = reselectToken
    )
}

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
    reselectToken: Long = 0L
) {
    val listState = rememberLazyListState()
    var handledReselect by rememberSaveable { mutableLongStateOf(reselectToken) }
    LaunchedEffect(reselectToken) {
        if (reselectToken != handledReselect) {
            handledReselect = reselectToken
            listState.scrollToItem(0)
        }
    }
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        val compactControls = maxHeight < CompactSearchControlsHeight
        Column(modifier = Modifier.fillMaxSize()) {
            if (!compactControls) {
                MarinerTopBar(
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
                compact = compactControls,
                onQueryChange = onQueryChange,
                onSubmit = onSubmit
            )
            when (val result = state.result) {
                SearchResultState.Idle -> SearchIdle(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
                is SearchResultState.Loading -> DetailLoadingState(
                    contentDescription = stringResource(R.string.search_loadingAccessibility),
                    message = stringResource(R.string.search_loading),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
                is SearchResultState.Error -> DetailErrorState(
                    title = stringResource(R.string.search_errorTitle),
                    message = result.message,
                    retryText = stringResource(R.string.common_tryAgain),
                    onRetry = onRetry,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
                is SearchResultState.Success -> SearchSuccess(
                    result = result,
                    listState = listState,
                    onLoadMore = onLoadMore,
                    onSuggestionClick = onSuggestionClick,
                    onOpenItem = onOpenItem,
                    onOpenShow = onOpenShow,
                    onOpenPerson = onOpenPerson,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
            }
        }
    }
}

@Composable
private fun SearchIdle(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        MarinerMessage(
            title = stringResource(R.string.search_initialTitle),
            message = stringResource(R.string.search_initialMessage)
        )
    }
}

@Composable
private fun SearchSuccess(
    result: SearchResultState.Success,
    listState: LazyListState,
    onLoadMore: () -> Unit,
    onSuggestionClick: (String) -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    onOpenPerson: ((String, String) -> Unit)?,
    modifier: Modifier = Modifier
) {
    val separator = stringResource(R.string.common_listSeparator)
    val hasLoadedResults = result.items.isNotEmpty() || result.people.isNotEmpty()
    val resultCount = if (result.total > 0) {
        result.total
    } else {
        (result.items.size + result.people.size).toLong()
    }
    LazyColumn(
        state = listState,
        modifier = modifier,
        contentPadding = PaddingValues(MarinerSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xl)
    ) {
        result.suggestion?.let { suggestion ->
            item {
                MarinerListRow(
                    title = stringResource(R.string.search_suggestion, suggestion),
                    onClickLabel = stringResource(R.string.search_suggestionAction, suggestion),
                    onClick = { onSuggestionClick(suggestion) }
                )
            }
        }
        if (hasLoadedResults) {
            item {
                Text(
                    text = stringResource(R.string.search_resultCount, resultCount),
                    style = MaterialTheme.typography.labelLarge,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
        }
        if (result.items.isNotEmpty()) {
            item {
                DetailSectionTitle(title = stringResource(R.string.search_items))
            }
            itemsIndexed(
                items = result.items,
                key = { index, item -> "${item.dedupeKey}-$index" }
            ) { _, item ->
                SearchEntryRow(
                    item = item,
                    separator = separator,
                    onClick = {
                        when (item.kind) {
                            DiscoveryEntryKind.Show -> onOpenShow(item.id)
                            DiscoveryEntryKind.Item -> onOpenItem(item.id)
                        }
                    }
                )
            }
        }
        if (result.people.isNotEmpty()) {
            item {
                DetailSectionTitle(title = stringResource(R.string.search_people))
            }
            itemsIndexed(
                items = result.people,
                key = { index, person -> "person-${person.id}-$index" }
            ) { _, person ->
                val openPerson = onOpenPerson
                SearchPersonRow(
                    person = person,
                    onClickLabel = openPerson?.let {
                        stringResource(R.string.search_openPerson, person.name)
                    },
                    onClick = openPerson?.let { callback ->
                        { callback(person.id, person.name) }
                    }
                )
            }
        }
        if (!hasLoadedResults) {
            item {
                MarinerMessage(
                    title = stringResource(R.string.search_noResultsTitle),
                    message = stringResource(R.string.search_noResultsMessage, result.query)
                )
            }
        } else {
            item {
                SearchFooter(result = result, onLoadMore = onLoadMore)
            }
        }
    }
}

@Composable
private fun SearchEntryRow(item: DiscoveryEntryUi, separator: String, onClick: () -> Unit) {
    val subtitle = listOfNotNull(item.subtitle, item.metadata)
        .joinToString(separator)
        .takeIf { it.isNotEmpty() }
    val shape = RoundedCornerShape(MarinerRadius.medium)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MarinerSpacing.minTouchTarget)
            .clip(shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {}
            .padding(vertical = MarinerSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        BreadthArtworkPlaceholder(
            hasArtwork = item.hasArtwork,
            artworkPath = item.artworkPath,
            modifier = Modifier.size(MarinerSpacing.minTouchTarget)
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
        ) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyLarge,
                color = MarinerPalette.OnSurface
            )
            subtitle?.let { text ->
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SearchPersonRow(person: PersonUi, onClickLabel: String?, onClick: (() -> Unit)?) {
    val shape = RoundedCornerShape(MarinerRadius.medium)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MarinerSpacing.minTouchTarget)
            .clip(shape)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        role = Role.Button,
                        onClickLabel = onClickLabel,
                        onClick = onClick
                    )
                } else {
                    Modifier
                }
            )
            .semantics(mergeDescendants = true) {}
            .padding(vertical = MarinerSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        PersonInitialsAvatar(
            initials = initialsFor(person.name),
            headshotPath = person.headshotPath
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
            person.subtitle?.let { text ->
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SearchFooter(result: SearchResultState.Success, onLoadMore: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = MarinerSpacing.md),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        when {
            result.loadMoreError != null -> MarinerInlineError(
                message = result.loadMoreError,
                retryText = stringResource(R.string.common_tryAgain),
                onRetry = onLoadMore
            )
            result.hasMore -> MarinerSecondaryButton(
                text = stringResource(
                    if (result.isLoadingMore) {
                        R.string.common_loadingMore
                    } else {
                        R.string.common_loadMore
                    }
                ),
                onClick = onLoadMore,
                modifier = Modifier.fillMaxWidth(),
                enabled = !result.isLoadingMore
            )
            else -> Text(
                text = stringResource(R.string.search_endOfResults),
                style = MaterialTheme.typography.bodySmall,
                color = MarinerPalette.OnSurfaceVariant
            )
        }
    }
}
