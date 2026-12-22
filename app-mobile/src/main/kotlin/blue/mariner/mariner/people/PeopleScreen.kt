package blue.mariner.mariner.people

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerInlineError
import blue.mariner.mariner.core.design.MarinerLoading
import blue.mariner.mariner.core.design.MarinerMessage
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTopBar

@Composable
fun PeopleRoute(
    onBack: () -> Unit,
    onOpenPerson: (String, String) -> Unit,
    viewModel: PeopleViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.load() }
    PeopleScreen(
        state = state,
        onBack = onBack,
        onRetry = viewModel::retry,
        onRefresh = viewModel::refresh,
        onLoadMore = viewModel::loadMore,
        onOpenPerson = onOpenPerson,
        onSortChange = viewModel::setSort,
        onDirectionChange = viewModel::setDirection,
        onRoleInputChange = viewModel::onRoleInputChange,
        onApplyRoles = viewModel::applyRoles,
        onClearRoles = viewModel::clearRoles
    )
}

@Composable
fun PeopleScreen(
    state: PeopleUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenPerson: (String, String) -> Unit,
    modifier: Modifier = Modifier,
    onSortChange: (PeopleSortOption) -> Unit = {},
    onDirectionChange: (PeopleSortDirection) -> Unit = {},
    onRoleInputChange: (String) -> Unit = {},
    onApplyRoles: () -> Unit = {},
    onClearRoles: () -> Unit = {}
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        MarinerTopBar(
            title = stringResource(R.string.people_title),
            backContentDescription = stringResource(R.string.common_back),
            onBack = onBack
        )
        when (val content = state.state) {
            PeopleState.Loading -> Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(top = MarinerSpacing.sm)
            ) {
                PeopleFilterControls(
                    controls = state.controls,
                    onSortChange = onSortChange,
                    onDirectionChange = onDirectionChange,
                    onRoleInputChange = onRoleInputChange,
                    onApplyRoles = onApplyRoles,
                    onClearRoles = onClearRoles,
                    modifier = Modifier.padding(horizontal = MarinerSpacing.lg)
                )
                PeopleLoading(modifier = Modifier.fillMaxWidth())
            }
            is PeopleState.Error -> Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(top = MarinerSpacing.sm)
            ) {
                PeopleFilterControls(
                    controls = state.controls,
                    onSortChange = onSortChange,
                    onDirectionChange = onDirectionChange,
                    onRoleInputChange = onRoleInputChange,
                    onApplyRoles = onApplyRoles,
                    onClearRoles = onClearRoles,
                    modifier = Modifier.padding(horizontal = MarinerSpacing.lg)
                )
                PeopleError(
                    message = content.message,
                    onRetry = onRetry,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            is PeopleState.Loaded -> PeopleLoaded(
                loaded = content,
                controls = state.controls,
                onRefresh = onRefresh,
                onLoadMore = onLoadMore,
                onOpenPerson = onOpenPerson,
                onSortChange = onSortChange,
                onDirectionChange = onDirectionChange,
                onRoleInputChange = onRoleInputChange,
                onApplyRoles = onApplyRoles,
                onClearRoles = onClearRoles,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
}

@Composable
private fun PeopleLoading(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(
            space = MarinerSpacing.md,
            alignment = Alignment.CenterVertically
        )
    ) {
        MarinerLoading(contentDescription = stringResource(R.string.people_loadingAccessibility))
        Text(
            text = stringResource(R.string.people_loading),
            style = MaterialTheme.typography.bodyLarge,
            color = MarinerPalette.OnSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun PeopleError(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        MarinerMessage(
            title = stringResource(R.string.people_couldNotLoad),
            message = message,
            actionText = stringResource(R.string.common_tryAgain),
            onAction = onRetry
        )
    }
}

@Composable
private fun PeopleLoaded(
    loaded: PeopleState.Loaded,
    controls: PeopleControlUi,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenPerson: (String, String) -> Unit,
    onSortChange: (PeopleSortOption) -> Unit,
    onDirectionChange: (PeopleSortDirection) -> Unit,
    onRoleInputChange: (String) -> Unit,
    onApplyRoles: () -> Unit,
    onClearRoles: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (loaded.people.isEmpty() && !loaded.isRefreshing && loaded.refreshError == null) {
        Column(
            modifier = modifier
                .verticalScroll(rememberScrollState())
                .padding(MarinerSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(
                space = MarinerSpacing.md,
                alignment = Alignment.CenterVertically
            )
        ) {
            PeopleFilterControls(
                controls = controls,
                onSortChange = onSortChange,
                onDirectionChange = onDirectionChange,
                onRoleInputChange = onRoleInputChange,
                onApplyRoles = onApplyRoles,
                onClearRoles = onClearRoles,
                modifier = Modifier.fillMaxWidth()
            )
            if (controls.isFiltered) {
                MarinerMessage(
                    title = stringResource(R.string.people_noMatchesTitle),
                    message = stringResource(R.string.people_noMatchesMessage),
                    actionText = stringResource(R.string.browse_clearFilters),
                    onAction = onClearRoles
                )
            } else {
                MarinerMessage(
                    title = stringResource(R.string.people_emptyTitle),
                    message = stringResource(R.string.people_emptyMessage)
                )
                PeopleRefreshButton(isRefreshing = loaded.isRefreshing, onRefresh = onRefresh)
            }
        }
        return
    }
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(MarinerSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        item(key = "people-controls") {
            PeopleFilterControls(
                controls = controls,
                onSortChange = onSortChange,
                onDirectionChange = onDirectionChange,
                onRoleInputChange = onRoleInputChange,
                onApplyRoles = onApplyRoles,
                onClearRoles = onClearRoles,
                modifier = Modifier.fillMaxWidth()
            )
        }
        item(key = "people-refresh") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End
            ) {
                PeopleRefreshButton(isRefreshing = loaded.isRefreshing, onRefresh = onRefresh)
            }
        }
        if (loaded.isRefreshing) {
            item {
                val description = stringResource(R.string.people_loadingAccessibility)
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(MarinerSpacing.xs)
                        .semantics { contentDescription = description },
                    color = MarinerPalette.PortLight,
                    trackColor = MarinerPalette.SurfaceContainerHigh
                )
            }
        }
        loaded.refreshError?.let { message ->
            item {
                MarinerInlineError(
                    message = message,
                    retryText = stringResource(R.string.common_tryAgain),
                    onRetry = onRefresh
                )
            }
        }
        if (loaded.people.isEmpty()) {
            item {
                if (controls.isFiltered) {
                    MarinerMessage(
                        title = stringResource(R.string.people_noMatchesTitle),
                        message = stringResource(R.string.people_noMatchesMessage),
                        actionText = stringResource(R.string.browse_clearFilters),
                        onAction = onClearRoles
                    )
                } else {
                    MarinerMessage(
                        title = stringResource(R.string.people_emptyTitle),
                        message = stringResource(R.string.people_emptyMessage)
                    )
                }
            }
        } else {
            items(
                items = loaded.people,
                key = { "person-${it.id}" }
            ) { person ->
                PersonListRow(
                    person = person,
                    onClick = { onOpenPerson(person.id, person.name) }
                )
            }
        }
        item {
            PeopleFooter(loaded = loaded, onLoadMore = onLoadMore)
        }
    }
}

@Composable
private fun PersonListRow(person: PeopleItemUi, onClick: () -> Unit) {
    val openDescription = stringResource(R.string.people_openDescription, person.name)
    androidx.compose.material3.Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickablePerson(onClickLabel = openDescription, onClick = onClick)
            .semantics(mergeDescendants = true) {},
        shape = androidx.compose.foundation.shape.RoundedCornerShape(
            blue.mariner.mariner.core.design.MarinerRadius.medium
        ),
        color = MarinerPalette.SurfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(
            width = MarinerSpacing.xs / 2,
            color = MarinerPalette.OutlineVariant
        )
    ) {
        Row(
            modifier = Modifier.padding(MarinerSpacing.md),
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PersonInitialsAvatar(
                initials = person.initials,
                headshotPath = person.headshotPath
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
            ) {
                Text(
                    text = person.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MarinerPalette.OnSurface
                )
                Text(
                    text = person.creditCountLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
        }
    }
}

private fun Modifier.clickablePerson(onClickLabel: String, onClick: () -> Unit): Modifier =
    this.clickable(
        role = androidx.compose.ui.semantics.Role.Button,
        onClickLabel = onClickLabel,
        onClick = onClick
    )

@Composable
private fun PeopleRefreshButton(isRefreshing: Boolean, onRefresh: () -> Unit) {
    val description = stringResource(R.string.people_refreshDescription)
    MarinerSecondaryButton(
        text = stringResource(R.string.people_refresh),
        onClick = onRefresh,
        enabled = !isRefreshing,
        modifier = Modifier.semantics { contentDescription = description }
    )
}

@Composable
private fun PeopleFooter(loaded: PeopleState.Loaded, onLoadMore: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = MarinerSpacing.md),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        when {
            loaded.loadMoreError != null -> MarinerInlineError(
                message = loaded.loadMoreError,
                retryText = stringResource(R.string.common_tryAgain),
                onRetry = onLoadMore
            )
            loaded.hasMore -> MarinerSecondaryButton(
                text = stringResource(
                    if (loaded.isLoadingMore) {
                        R.string.common_loadingMore
                    } else {
                        R.string.common_loadMore
                    }
                ),
                onClick = onLoadMore,
                modifier = Modifier.fillMaxWidth(),
                enabled = !loaded.isLoadingMore
            )
            else -> Text(
                text = stringResource(R.string.people_endOfList),
                style = MaterialTheme.typography.bodySmall,
                color = MarinerPalette.OnSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}
