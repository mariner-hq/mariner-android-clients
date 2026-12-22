package blue.mariner.mariner.collections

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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerInlineError
import blue.mariner.mariner.core.design.MarinerLoading
import blue.mariner.mariner.core.design.MarinerMessage
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTextField
import blue.mariner.mariner.core.design.MarinerTopBar
import blue.mariner.mariner.discovery.DiscoveryActionRow
import blue.mariner.mariner.discovery.DiscoveryEntryKind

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
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(collectionId, name) { viewModel.load(collectionId, name) }
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) viewModel.onForeground()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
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
    onRemove: (blue.mariner.mariner.discovery.DiscoveryEntryUi) -> Unit,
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
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        MarinerTopBar(
            title = displayName,
            backContentDescription = stringResource(R.string.common_back),
            onBack = onBack,
            actionText = stringResource(R.string.collections_rename),
            onAction = {
                renameName = displayName
                showRename = true
            }
        )
        when (val content = state.state) {
            CollectionDetailState.Loading -> CollectionDetailLoading(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is CollectionDetailState.Error -> CollectionDetailError(
                message = content.message,
                onRetry = onRetry,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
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
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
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
private fun CollectionDetailLoading(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(
            space = MarinerSpacing.md,
            alignment = Alignment.CenterVertically
        )
    ) {
        MarinerLoading(
            contentDescription = stringResource(R.string.collections_detailLoadingAccessibility)
        )
        Text(
            text = stringResource(R.string.collections_detailLoading),
            style = MaterialTheme.typography.bodyLarge,
            color = MarinerPalette.OnSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun CollectionDetailError(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        MarinerMessage(
            title = stringResource(R.string.collections_detailCouldNotLoad),
            message = message,
            actionText = stringResource(R.string.common_tryAgain),
            onAction = onRetry
        )
    }
}

@Composable
private fun CollectionDetailLoaded(
    state: CollectionDetailUiState,
    loaded: CollectionDetailState.Loaded,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onRemove: (blue.mariner.mariner.discovery.DiscoveryEntryUi) -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    onDeleteClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val separator = stringResource(R.string.common_listSeparator)
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(MarinerSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
                ) {
                    Text(
                        text = stringResource(R.string.common_itemCount, loaded.total),
                        style = MaterialTheme.typography.bodySmall,
                        color = MarinerPalette.OnSurfaceVariant,
                        modifier = Modifier.weight(1f)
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
                key = { "${it.kind.name}-${it.id}" }
            ) { entry ->
                val subtitle = listOfNotNull(entry.subtitle, entry.metadata)
                    .joinToString(separator)
                    .takeIf { it.isNotEmpty() }
                val isRemoving = state.removingEntryIds.contains(entry.id)
                val displayTitle = entry.title.ifBlank {
                    stringResource(R.string.detail_untitled)
                }
                DiscoveryActionRow(
                    title = displayTitle,
                    subtitle = subtitle,
                    hasArtwork = entry.hasArtwork,
                    openDescription = stringResource(
                        R.string.collections_openDescription,
                        displayTitle
                    ),
                    onClick = {
                        when (entry.kind) {
                            DiscoveryEntryKind.Item -> onOpenItem(entry.id)
                            DiscoveryEntryKind.Show -> onOpenShow(entry.id)
                        }
                    },
                    actionText = stringResource(
                        if (isRemoving) {
                            R.string.collections_removingItem
                        } else {
                            R.string.collections_removeItem
                        }
                    ),
                    actionDescription = stringResource(
                        R.string.collections_removeItemDescription,
                        displayTitle
                    ),
                    actionEnabled = !isRemoving && !state.isMutating,
                    onAction = { onRemove(entry) },
                    errorMessage = state.removeErrors[entry.id]
                )
            }
        }
        item {
            CollectionDetailFooter(loaded = loaded, onLoadMore = onLoadMore)
        }
    }
}

@Composable
private fun MutationErrorText(message: String) {
    Text(
        text = message,
        style = MaterialTheme.typography.bodySmall,
        color = MarinerPalette.Error,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    )
}

@Composable
private fun CollectionDetailFooter(loaded: CollectionDetailState.Loaded, onLoadMore: () -> Unit) {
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
                text = stringResource(R.string.collections_detailEndOfList),
                style = MaterialTheme.typography.bodySmall,
                color = MarinerPalette.OnSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}
