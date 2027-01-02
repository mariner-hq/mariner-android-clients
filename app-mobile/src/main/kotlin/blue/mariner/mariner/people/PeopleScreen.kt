package blue.mariner.mariner.people

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerInlineError
import blue.mariner.mariner.core.design.MarinerMessage
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTopBar
import blue.mariner.mariner.discovery.DirectoryGrid
import blue.mariner.mariner.discovery.ListingFooter
import blue.mariner.mariner.discovery.ListingLoading
import blue.mariner.mariner.discovery.ListingPagination
import blue.mariner.mariner.discovery.footerAnchor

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
                ListingLoading(
                    label = stringResource(R.string.people_loading),
                    description = stringResource(R.string.people_loadingAccessibility),
                    modifier = Modifier.fillMaxWidth()
                )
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
    val grid = rememberLazyGridState()
    ListingPagination(
        enabled = loaded.hasMore &&
            !loaded.isLoadingMore &&
            !loaded.isRefreshing &&
            loaded.loadMoreError == null &&
            loaded.refreshError == null,
        boundary = loaded.nextOffset.toLong(),
        onLoadMore = onLoadMore,
        footerAnchor = grid::footerAnchor
    )
    DirectoryGrid(modifier, grid) {
        item(key = "people-controls", span = { GridItemSpan(maxLineSpan) }) {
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
        item(key = "people-refresh", span = { GridItemSpan(maxLineSpan) }) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                itemVerticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.common_itemCount, loaded.total),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.OnSurfaceVariant
                )
                PeopleRefreshButton(isRefreshing = loaded.isRefreshing, onRefresh = onRefresh)
            }
        }
        if (loaded.isRefreshing) {
            item(span = { GridItemSpan(maxLineSpan) }) {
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
            item(span = { GridItemSpan(maxLineSpan) }) {
                MarinerInlineError(
                    message = message,
                    retryText = stringResource(R.string.common_tryAgain),
                    onRetry = onRefresh
                )
            }
        }
        if (loaded.people.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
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
        item(span = { GridItemSpan(maxLineSpan) }) {
            ListingFooter(
                hasMore = loaded.hasMore,
                isLoadingMore = loaded.isLoadingMore,
                isRefreshing = loaded.isRefreshing,
                loadMoreError = loaded.loadMoreError,
                endLabel = stringResource(R.string.people_endOfList),
                onLoadMore = onLoadMore
            )
        }
    }
}

@Composable
private fun PersonListRow(person: PeopleItemUi, onClick: () -> Unit) {
    val openDescription = stringResource(R.string.people_openDescription, person.name)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClickLabel = openDescription, onClick = onClick)
            .padding(vertical = MarinerSpacing.xs),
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
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.OnSurfaceVariant
            )
        }
    }
}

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
