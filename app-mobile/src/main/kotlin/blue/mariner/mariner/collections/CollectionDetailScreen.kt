package blue.mariner.mariner.collections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerInlineError
import blue.mariner.mariner.core.design.MarinerMessage
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTextField
import blue.mariner.mariner.core.design.MarinerTopBar
import blue.mariner.mariner.discovery.DiscoveryEntryUi
import blue.mariner.mariner.discovery.DiscoveryMediaRow
import blue.mariner.mariner.discovery.DiscoveryRowAction
import blue.mariner.mariner.discovery.ListingError
import blue.mariner.mariner.discovery.ListingFooter
import blue.mariner.mariner.discovery.ListingLoading
import blue.mariner.mariner.discovery.dedupeKey
import blue.mariner.mariner.discovery.entryTitle
import blue.mariner.mariner.discovery.openEntry

@Composable
fun CollectionDetailRoute(
    collectionId: String,
    name: String,
    onBack: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    viewModel: CollectionDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(collectionId, name) { viewModel.onRouteEntered(collectionId, name) }
    LaunchedEffect(state.deleted) {
        if (state.deleted) onBack()
    }
    CollectionDetailScreen(
        state = state,
        fallbackName = name,
        onBack = onBack,
        onRetry = viewModel::retry,
        onRefresh = viewModel::refresh,
        onLoadMore = viewModel::loadMore,
        onRemove = viewModel::removeEntry,
        onOpenItem = onOpenItem,
        onOpenShow = onOpenShow,
        onRename = viewModel::rename,
        onDelete = viewModel::delete
    )
}

@Composable
fun CollectionDetailScreen(
    state: CollectionDetailUiState,
    fallbackName: String,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onRemove: (DiscoveryEntryUi) -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    onRename: (String) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showRename by remember { mutableStateOf(false) }
    var renameName by remember { mutableStateOf("") }
    var showDelete by remember { mutableStateOf(false) }
    val displayName = state.collectionName.ifBlank { fallbackName }.ifBlank {
        stringResource(R.string.collections_title)
    }
    val header: @Composable () -> Unit = {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            Text(
                text = displayName,
                style = MaterialTheme.typography.titleLarge,
                color = MarinerPalette.OnSurface,
                modifier = Modifier.semantics { heading() }
            )
            MarinerSecondaryButton(
                text = stringResource(R.string.collections_rename),
                enabled = !state.isMutating,
                onClick = {
                    renameName = displayName
                    showRename = true
                }
            )
        }
    }
    Column(
        modifier = modifier.fillMaxSize().safeDrawingPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        MarinerTopBar(
            title = stringResource(R.string.collections_title),
            backContentDescription = stringResource(R.string.common_back),
            onBack = onBack
        )
        val body = Modifier.widthIn(max = MarinerSpacing.maxContentWidth).fillMaxWidth().weight(1f)
        when (val content = state.state) {
            CollectionDetailState.Loading -> Column(
                modifier = body.verticalScroll(rememberScrollState()).padding(MarinerSpacing.lg)
            ) {
                header()
                ListingLoading(
                    label = stringResource(R.string.collections_detailLoading),
                    description = stringResource(R.string.collections_detailLoadingAccessibility),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            is CollectionDetailState.Error -> ListingError(
                title = stringResource(R.string.collections_detailCouldNotLoad),
                message = content.message,
                onRetry = onRetry,
                modifier = body,
                header = header
            )
            is CollectionDetailState.Loaded -> CollectionDetailLoaded(
                state = state,
                loaded = content,
                onRefresh = onRefresh,
                onLoadMore = onLoadMore,
                onRemove = onRemove,
                onOpenItem = onOpenItem,
                onOpenShow = onOpenShow,
                onDeleteClick = { showDelete = true },
                modifier = body,
                header = header
            )
        }
    }
    if (showRename) {
        AlertDialog(
            onDismissRequest = { if (!state.isMutating) showRename = false },
            title = { Text(text = stringResource(R.string.collections_renameTitle)) },
            text = {
                MarinerTextField(
                    value = renameName,
                    onValueChange = { renameName = it },
                    label = stringResource(R.string.collections_nameLabel),
                    placeholder = stringResource(R.string.collections_namePlaceholder),
                    enabled = !state.isMutating,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                MarinerPrimaryButton(
                    text = stringResource(R.string.common_save),
                    onClick = {
                        val trimmed = renameName.trim()
                        if (trimmed.isNotEmpty() && !state.isMutating) {
                            showRename = false
                            onRename(trimmed)
                        }
                    },
                    enabled = !state.isMutating && renameName.trim().isNotEmpty()
                )
            },
            dismissButton = {
                MarinerSecondaryButton(
                    text = stringResource(R.string.common_cancel),
                    onClick = { showRename = false },
                    enabled = !state.isMutating
                )
            }
        )
    }
    if (showDelete) {
        AlertDialog(
            onDismissRequest = { if (!state.isMutating) showDelete = false },
            title = { Text(text = stringResource(R.string.collections_deleteConfirmTitle)) },
            text = {
                Text(
                    text = stringResource(
                        R.string.collections_deleteConfirmMessage,
                        displayName
                    )
                )
            },
            confirmButton = {
                MarinerSecondaryButton(
                    text = stringResource(R.string.collections_delete),
                    onClick = {
                        showDelete = false
                        onDelete()
                    },
                    enabled = !state.isMutating,
                    destructive = true
                )
            },
            dismissButton = {
                MarinerSecondaryButton(
                    text = stringResource(R.string.common_cancel),
                    onClick = { showDelete = false },
                    enabled = !state.isMutating
                )
            }
        )
    }
}

@Composable
private fun CollectionDetailLoaded(
    state: CollectionDetailUiState,
    loaded: CollectionDetailState.Loaded,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onRemove: (DiscoveryEntryUi) -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    onDeleteClick: () -> Unit,
    header: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(MarinerSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        item(key = "collection-heading") { header() }
        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
                    horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
                ) {
                    Text(
                        text = stringResource(R.string.common_itemCount, loaded.total),
                        style = MaterialTheme.typography.bodySmall,
                        color = MarinerPalette.OnSurfaceVariant,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                    val refreshDescription =
                        stringResource(R.string.collections_detailRefreshDescription)
                    MarinerSecondaryButton(
                        text = stringResource(R.string.collections_detailRefresh),
                        onClick = onRefresh,
                        enabled = !loaded.isRefreshing,
                        modifier = Modifier.semantics {
                            contentDescription = refreshDescription
                        }
                    )
                }
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
                ) {
                    if (state.isMutating) {
                        Text(
                            text = stringResource(R.string.collections_busy),
                            style = MaterialTheme.typography.bodySmall,
                            color = MarinerPalette.OnSurfaceVariant
                        )
                    }
                    state.mutationError?.let { MutationErrorText(it) }
                }
                MarinerSecondaryButton(
                    text = stringResource(R.string.collections_delete),
                    onClick = onDeleteClick,
                    enabled = !state.isMutating,
                    destructive = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        if (loaded.isRefreshing) {
            item {
                val description = stringResource(R.string.collections_detailLoadingAccessibility)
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
        if (loaded.entries.isEmpty()) {
            item {
                MarinerMessage(
                    title = stringResource(R.string.collections_detailEmptyTitle),
                    message = stringResource(R.string.collections_detailEmptyMessage)
                )
            }
        } else {
            items(
                items = loaded.entries,
                key = { it.dedupeKey }
            ) { entry ->
                val isRemoving = entry.id in state.removingEntryIds
                Column {
                    DiscoveryMediaRow(entry, R.string.collections_openDescription) {
                        openEntry(entry, onOpenItem, onOpenShow)
                    }
                    DiscoveryRowAction(
                        actionText = stringResource(
                            if (isRemoving) {
                                R.string.collections_removingItem
                            } else {
                                R.string.collections_removeItem
                            }
                        ),
                        actionDescription = stringResource(
                            R.string.collections_removeItemDescription,
                            entryTitle(entry)
                        ),
                        actionEnabled = !isRemoving && !state.isMutating,
                        onAction = { onRemove(entry) },
                        errorMessage = state.removeErrors[entry.id]
                    )
                }
            }
        }
        item {
            ListingFooter(
                hasMore = loaded.hasMore,
                isLoadingMore = loaded.isLoadingMore,
                loadMoreError = loaded.loadMoreError,
                endLabel = stringResource(R.string.collections_detailEndOfList),
                onLoadMore = onLoadMore
            )
        }
    }
}
