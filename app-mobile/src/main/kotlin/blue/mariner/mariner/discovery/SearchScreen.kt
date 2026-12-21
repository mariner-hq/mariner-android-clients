package blue.mariner.mariner.discovery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerListRow
import blue.mariner.mariner.core.design.MarinerMessage
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTextField
import blue.mariner.mariner.core.design.MarinerTopBar

@Composable
fun SearchRoute(
    onBack: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    viewModel: SearchViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    SearchScreen(
        state = state,
        onQueryChange = viewModel::onQueryChange,
        onSubmit = viewModel::submit,
        onRetry = viewModel::retry,
        onBack = onBack,
        onOpenItem = onOpenItem,
        onOpenShow = onOpenShow
    )
}

@Composable
fun SearchScreen(
    state: SearchUiState,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        MarinerTopBar(
            title = stringResource(R.string.search_title),
            backContentDescription = stringResource(R.string.common_back),
            onBack = onBack
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = MarinerSpacing.lg, vertical = MarinerSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            MarinerTextField(
                value = state.query,
                onValueChange = onQueryChange,
                label = stringResource(R.string.search_fieldLabel),
                placeholder = stringResource(R.string.search_fieldPlaceholder),
                modifier = Modifier.fillMaxWidth(),
                keyboardType = KeyboardType.Text,
                imeAction = ImeAction.Search,
                onImeAction = onSubmit
            )
            MarinerPrimaryButton(
                text = stringResource(R.string.search_submit),
                onClick = onSubmit,
                modifier = Modifier.fillMaxWidth(),
                enabled = state.result !is SearchResultState.Loading
            )
        }
        when (val result = state.result) {
            SearchResultState.Idle -> SearchIdle(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            SearchResultState.Loading -> DetailLoadingState(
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
                query = state.query.trim(),
                result = result,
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
    query: String,
    result: SearchResultState.Success,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val separator = stringResource(R.string.common_listSeparator)
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(MarinerSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xl)
    ) {
        result.suggestion?.let { suggestion ->
            item {
                Text(
                    text = stringResource(R.string.search_suggestion, suggestion),
                    style = MaterialTheme.typography.titleMedium,
                    color = MarinerPalette.PortLight
                )
            }
        }
        if (result.items.isNotEmpty()) {
            item {
                DetailSectionTitle(title = stringResource(R.string.search_items))
            }
            items(
                items = result.items,
                key = { "${it.kind}-${it.id}" }
            ) { item ->
                val subtitle = listOfNotNull(item.subtitle, item.metadata)
                    .joinToString(separator)
                    .takeIf { it.isNotEmpty() }
                MarinerListRow(
                    title = item.title,
                    subtitle = subtitle,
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
            items(
                items = result.people,
                key = { "person-${it.id}" }
            ) { person ->
                MarinerListRow(
                    title = person.name,
                    subtitle = person.subtitle
                )
            }
        }
        if (result.items.isEmpty() && result.people.isEmpty()) {
            item {
                MarinerMessage(
                    title = stringResource(R.string.search_noResultsTitle),
                    message = stringResource(R.string.search_noResultsMessage, query)
                )
            }
        }
    }
}
