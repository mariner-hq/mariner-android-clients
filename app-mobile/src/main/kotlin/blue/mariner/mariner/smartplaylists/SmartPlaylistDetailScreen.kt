package blue.mariner.mariner.smartplaylists

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.ui.semantics.heading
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
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTopBar
import blue.mariner.mariner.discovery.DiscoveryActionRow
import blue.mariner.mariner.discovery.DiscoveryEntryKind

@Composable
fun SmartPlaylistDetailRoute(
    playlistId: String,
    name: String,
    onBack: () -> Unit,
    onEdit: (String, String) -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    viewModel: SmartPlaylistDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(playlistId, name) { viewModel.load(playlistId, name) }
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
    SmartPlaylistDetailScreen(
        state = state,
        fallbackName = name,
        onBack = onBack,
        onRetry = viewModel::retry,
        onRefresh = viewModel::refresh,
        onLoadMore = viewModel::loadMore,
        onEdit = { displayName -> onEdit(playlistId, displayName) },
        onDelete = viewModel::delete,
        onOpenItem = onOpenItem,
        onOpenShow = onOpenShow
    )
}

@Composable
fun SmartPlaylistDetailScreen(
    state: SmartPlaylistDetailUiState,
    fallbackName: String,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onEdit: (String) -> Unit,
    onDelete: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var showDelete by remember { mutableStateOf(false) }
    val loadedHeader = (state.state as? SmartPlaylistDetailState.Loaded)?.header
    val displayName = loadedHeader?.name?.ifBlank { null }
        ?: state.title.ifBlank { fallbackName }.ifBlank {
            stringResource(R.string.smartPlaylists_title)
        }
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        MarinerTopBar(
            title = displayName,
            backContentDescription = stringResource(R.string.common_back),
            onBack = onBack
        )
        when (val content = state.state) {
            SmartPlaylistDetailState.Loading -> SmartPlaylistDetailLoading(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is SmartPlaylistDetailState.Error -> SmartPlaylistDetailError(
                message = content.message,
                onRetry = onRetry,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is SmartPlaylistDetailState.Loaded -> SmartPlaylistDetailLoaded(
                state = state,
                loaded = content,
                onRefresh = onRefresh,
                onLoadMore = onLoadMore,
                onEdit = { onEdit(displayName) },
                onDeleteClick = { showDelete = true },
                onOpenItem = onOpenItem,
                onOpenShow = onOpenShow,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
    if (showDelete) {
        AlertDialog(
            onDismissRequest = { if (!state.isMutating) showDelete = false },
            title = { Text(text = stringResource(R.string.smartPlaylists_deleteConfirmTitle)) },
            text = {
                Text(
                    text = stringResource(
                        R.string.smartPlaylists_deleteConfirmMessage,
                        displayName
                    )
                )
            },
            confirmButton = {
                MarinerSecondaryButton(
                    text = stringResource(R.string.smartPlaylists_delete),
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
private fun SmartPlaylistDetailLoading(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(
            space = MarinerSpacing.md,
            alignment = Alignment.CenterVertically
        )
    ) {
        MarinerLoading(
            contentDescription = stringResource(R.string.smartPlaylists_detailLoadingAccessibility)
        )
        Text(
            text = stringResource(R.string.smartPlaylists_detailLoading),
            style = MaterialTheme.typography.bodyLarge,
            color = MarinerPalette.OnSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun SmartPlaylistDetailError(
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
            title = stringResource(R.string.smartPlaylists_detailCouldNotLoad),
            message = message,
            actionText = stringResource(R.string.common_tryAgain),
            onAction = onRetry
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SmartPlaylistDetailLoaded(
    state: SmartPlaylistDetailUiState,
    loaded: SmartPlaylistDetailState.Loaded,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onEdit: () -> Unit,
    onDeleteClick: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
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
                Text(
                    text = loaded.header.name,
                    style = MaterialTheme.typography.titleLarge,
                    color = MarinerPalette.TextFoam,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    text = stringResource(R.string.smartPlaylists_autoUpdating),
                    style = MaterialTheme.typography.labelMedium,
                    color = MarinerPalette.PortLight
                )
                Text(
                    text = loaded.header.autoUpdatingNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = MarinerPalette.OnSurfaceVariant
                )
                Text(
                    text = loaded.header.summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.OnSurface
                )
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
                        stringResource(R.string.smartPlaylists_detailRefreshDescription)
                    MarinerSecondaryButton(
                        text = stringResource(R.string.smartPlaylists_detailRefresh),
                        onClick = onRefresh,
                        enabled = !loaded.isRefreshing,
                        modifier = Modifier.semantics {
                            contentDescription = refreshDescription
                        }
                    )
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
                    verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
                ) {
                    MarinerSecondaryButton(
                        text = stringResource(R.string.smartPlaylists_edit),
                        onClick = onEdit,
                        enabled = !state.isMutating
                    )
                    val deleteDescription = stringResource(
                        R.string.smartPlaylists_deleteDescription,
                        loaded.header.name
                    )
                    MarinerSecondaryButton(
                        text = stringResource(R.string.smartPlaylists_delete),
                        onClick = onDeleteClick,
                        enabled = !state.isMutating,
                        destructive = true,
                        modifier = Modifier.semantics {
                            contentDescription = deleteDescription
                        }
                    )
                }
                if (state.isMutating) {
                    Text(
                        text = stringResource(R.string.smartPlaylists_busy),
                        style = MaterialTheme.typography.bodySmall,
                        color = MarinerPalette.OnSurfaceVariant
                    )
                }
                state.mutationError?.let { error ->
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MarinerPalette.Error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
            }
        }
        if (loaded.isRefreshing) {
            item {
                val description =
                    stringResource(R.string.smartPlaylists_detailLoadingAccessibility)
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
                    title = stringResource(R.string.smartPlaylists_detailEmptyTitle),
                    message = stringResource(R.string.smartPlaylists_detailEmptyMessage)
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
                val title = entry.title.ifBlank {
                    stringResource(R.string.detail_untitled)
                }
                DiscoveryActionRow(
                    title = title,
                    subtitle = subtitle,
                    hasArtwork = entry.hasArtwork,
                    openDescription = stringResource(
                        R.string.smartPlaylists_openDescription,
                        title
                    ),
                    onClick = {
                        when (entry.kind) {
                            DiscoveryEntryKind.Item -> onOpenItem(entry.id)
                            DiscoveryEntryKind.Show -> onOpenShow(entry.id)
                        }
                    }
                )
            }
        }
        item {
            SmartPlaylistDetailFooter(loaded = loaded, onLoadMore = onLoadMore)
        }
    }
}

@Composable
private fun SmartPlaylistDetailFooter(
    loaded: SmartPlaylistDetailState.Loaded,
    onLoadMore: () -> Unit
) {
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
                text = stringResource(R.string.smartPlaylists_detailEndOfList),
                style = MaterialTheme.typography.bodySmall,
                color = MarinerPalette.OnSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}
