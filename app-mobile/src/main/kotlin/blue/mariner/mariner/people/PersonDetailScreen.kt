package blue.mariner.mariner.people

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerTopBar
import blue.mariner.mariner.discovery.DiscoveryFilterSheetActions
import blue.mariner.mariner.discovery.DiscoveryLayout
import blue.mariner.mariner.discovery.DiscoveryQueryRecovery
import blue.mariner.mariner.discovery.DiscoveryQuerySheets
import blue.mariner.mariner.discovery.DiscoverySortDraft
import blue.mariner.mariner.discovery.ListingError
import blue.mariner.mariner.discovery.ListingLoading
import blue.mariner.mariner.discovery.rememberSmartPlaylistUiMapper

@Composable
fun PersonDetailRoute(
    personId: String,
    name: String,
    onBack: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    viewModel: PersonDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(personId, name) { viewModel.load(personId, name) }
    PersonDetailScreen(
        state = state,
        fallbackName = name,
        onBack = onBack,
        onRetryAll = {
            viewModel.retryPerson()
            viewModel.retryCredits()
        },
        onRetryPerson = viewModel::retryPerson,
        onRetryCredits = viewModel::retryCredits,
        onLoadMoreCredits = viewModel::loadMoreCredits,
        onOpenItem = onOpenItem,
        onOpenShow = onOpenShow,
        onOpenFilters = viewModel::openFilters,
        filterActions = viewModel.filterActions,
        onClearFilters = viewModel::clearFilters,
        onResetQuery = viewModel::resetQuery,
        onRemoveFilterChip = viewModel::removeFilterChip,
        onApplySort = viewModel::applySort,
        onLayoutChange = viewModel::setLayout
    )
}

@Composable
fun PersonDetailScreen(
    state: PersonDetailUiState,
    fallbackName: String,
    onBack: () -> Unit,
    onRetryAll: () -> Unit,
    onRetryPerson: () -> Unit,
    onRetryCredits: () -> Unit,
    onLoadMoreCredits: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenFilters: () -> Unit = {},
    filterActions: DiscoveryFilterSheetActions = DiscoveryFilterSheetActions(),
    onClearFilters: () -> Unit = {},
    onResetQuery: () -> Unit = onClearFilters,
    onRemoveFilterChip: (String) -> Unit = {},
    onApplySort: (DiscoverySortDraft) -> Unit = {},
    onLayoutChange: (DiscoveryLayout) -> Unit = {}
) {
    val mapper = rememberSmartPlaylistUiMapper()
    var showSort by remember { mutableStateOf(false) }
    val displayName = state.displayName.ifBlank { fallbackName }.ifBlank {
        stringResource(R.string.detail_unknownPerson)
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        MarinerTopBar(
            title = if (state.presentation == PersonDetailPresentation.Content) {
                stringResource(R.string.people_title)
            } else {
                displayName
            },
            backContentDescription = stringResource(R.string.common_back),
            onBack = onBack
        )
        when (state.presentation) {
            PersonDetailPresentation.Loading -> ListingLoading(
                label = stringResource(R.string.people_detailLoading),
                description = stringResource(R.string.people_detailLoadingAccessibility),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            PersonDetailPresentation.Failed -> ListingError(
                title = stringResource(R.string.people_detailCouldNotLoad),
                message = state.standaloneErrorMessage
                    ?: stringResource(R.string.people_detailPersonLoadFailed),
                onRetry = onRetryAll,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                header = {
                    DiscoveryQueryRecovery(
                        query = state.query,
                        mapper = mapper,
                        onOpenFilters = onOpenFilters,
                        onOpenSort = { showSort = true },
                        onLayoutChange = onLayoutChange,
                        onRemoveFilterChip = onRemoveFilterChip,
                        onClearFilters = onClearFilters,
                        onResetQuery = onResetQuery
                    )
                }
            )
            PersonDetailPresentation.Content -> PersonDetailContent(
                state = state,
                displayName = displayName,
                mapper = mapper,
                onRetryPerson = onRetryPerson,
                onRetryCredits = onRetryCredits,
                onLoadMoreCredits = onLoadMoreCredits,
                onOpenItem = onOpenItem,
                onOpenShow = onOpenShow,
                onOpenFilters = onOpenFilters,
                onOpenSort = { showSort = true },
                onLayoutChange = onLayoutChange,
                onRemoveFilterChip = onRemoveFilterChip,
                onClearFilters = onClearFilters,
                onResetQuery = onResetQuery,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
    DiscoveryQuerySheets(
        query = state.query,
        mapper = mapper,
        filterActions = filterActions,
        showSort = showSort,
        onDismissSort = { showSort = false },
        onApplySort = onApplySort
    )
}
