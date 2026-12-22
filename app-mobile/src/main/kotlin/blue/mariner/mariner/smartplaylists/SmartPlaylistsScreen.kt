package blue.mariner.mariner.smartplaylists

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerInlineError
import blue.mariner.mariner.core.design.MarinerLoading
import blue.mariner.mariner.core.design.MarinerMessage
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTextField
import blue.mariner.mariner.core.design.MarinerTopBar

@Composable
fun SmartPlaylistsRoute(
    onBack: () -> Unit,
    onCreate: () -> Unit,
    onOpenPlaylist: (String, String) -> Unit,
    onEditPlaylist: (String, String) -> Unit,
    viewModel: SmartPlaylistsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.load() }
    SmartPlaylistsScreen(
        state = state,
        onBack = onBack,
        onRetry = viewModel::retry,
        onRefresh = viewModel::refresh,
        onCreate = onCreate,
        onOpenPlaylist = onOpenPlaylist,
        onEditPlaylist = onEditPlaylist,
        onRename = viewModel::rename,
        onDelete = viewModel::delete
    )
}

@Composable
fun SmartPlaylistsScreen(
    state: SmartPlaylistsUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onRefresh: () -> Unit,
    onCreate: () -> Unit,
    onOpenPlaylist: (String, String) -> Unit,
    onEditPlaylist: (String, String) -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var renameTarget by remember { mutableStateOf<SmartPlaylistUi?>(null) }
    var renameName by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<SmartPlaylistUi?>(null) }
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        MarinerTopBar(
            title = stringResource(R.string.smartPlaylists_title),
            backContentDescription = stringResource(R.string.common_back),
            onBack = onBack
        )
        when (val content = state.state) {
            SmartPlaylistsState.Loading -> SmartPlaylistListLoading(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is SmartPlaylistsState.Error -> SmartPlaylistListError(
                message = content.message,
                onRetry = onRetry,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is SmartPlaylistsState.Loaded -> SmartPlaylistsLoaded(
                state = state,
                loaded = content,
                onRefresh = onRefresh,
                onCreate = onCreate,
                onOpenPlaylist = onOpenPlaylist,
                onEditPlaylist = onEditPlaylist,
                onRenameClick = { playlist ->
                    renameTarget = playlist
                    renameName = playlist.name
                },
                onDeleteClick = { deleteTarget = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { if (!state.isMutating) renameTarget = null },
            title = { Text(text = stringResource(R.string.smartPlaylists_renameTitle)) },
            text = {
                MarinerTextField(
                    value = renameName,
                    onValueChange = { renameName = it },
                    label = stringResource(R.string.smartPlaylists_nameLabel),
                    placeholder = stringResource(R.string.smartPlaylists_namePlaceholder),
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
                            renameTarget = null
                            onRename(target.id, trimmed)
                        }
                    },
                    enabled = !state.isMutating && renameName.trim().isNotEmpty()
                )
            },
            dismissButton = {
                MarinerSecondaryButton(
                    text = stringResource(R.string.common_cancel),
                    onClick = { renameTarget = null },
                    enabled = !state.isMutating
                )
            }
        )
    }
    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { if (!state.isMutating) deleteTarget = null },
            title = { Text(text = stringResource(R.string.smartPlaylists_deleteConfirmTitle)) },
            text = {
                Text(
                    text = stringResource(
                        R.string.smartPlaylists_deleteConfirmMessage,
                        target.name
                    )
                )
            },
            confirmButton = {
                MarinerSecondaryButton(
                    text = stringResource(R.string.smartPlaylists_delete),
                    onClick = {
                        deleteTarget = null
                        onDelete(target.id)
                    },
                    enabled = !state.isMutating,
                    destructive = true
                )
            },
            dismissButton = {
                MarinerSecondaryButton(
                    text = stringResource(R.string.common_cancel),
                    onClick = { deleteTarget = null },
                    enabled = !state.isMutating
                )
            }
        )
    }
}

@Composable
private fun SmartPlaylistListLoading(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(
            space = MarinerSpacing.md,
            alignment = Alignment.CenterVertically
        )
    ) {
        MarinerLoading(
            contentDescription = stringResource(R.string.smartPlaylists_loadingAccessibility)
        )
        Text(
            text = stringResource(R.string.smartPlaylists_loading),
            style = MaterialTheme.typography.bodyLarge,
            color = MarinerPalette.OnSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun SmartPlaylistListError(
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
            title = stringResource(R.string.smartPlaylists_couldNotLoad),
            message = message,
            actionText = stringResource(R.string.common_tryAgain),
            onAction = onRetry
        )
    }
}

@Composable
private fun SmartPlaylistsLoaded(
    state: SmartPlaylistsUiState,
    loaded: SmartPlaylistsState.Loaded,
    onRefresh: () -> Unit,
    onCreate: () -> Unit,
    onOpenPlaylist: (String, String) -> Unit,
    onEditPlaylist: (String, String) -> Unit,
    onRenameClick: (SmartPlaylistUi) -> Unit,
    onDeleteClick: (SmartPlaylistUi) -> Unit,
    modifier: Modifier = Modifier
) {
    if (loaded.playlists.isEmpty() && !loaded.isRefreshing && loaded.refreshError == null) {
        Column(
            modifier = modifier
                .verticalScroll(rememberScrollState())
                .padding(MarinerSpacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(
                space = MarinerSpacing.md,
                alignment = Alignment.CenterVertically
            )
        ) {
            MarinerMessage(
                title = stringResource(R.string.smartPlaylists_emptyTitle),
                message = stringResource(R.string.smartPlaylists_emptyMessage)
            )
            MarinerPrimaryButton(
                text = stringResource(R.string.smartPlaylists_create),
                onClick = onCreate,
                enabled = !state.isMutating
            )
            state.mutationError?.let { SmartPlaylistMutationError(it) }
            SmartPlaylistRefreshButton(isRefreshing = loaded.isRefreshing, onRefresh = onRefresh)
        }
        return
    }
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
                    horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
                ) {
                    MarinerPrimaryButton(
                        text = stringResource(R.string.smartPlaylists_create),
                        onClick = onCreate,
                        enabled = !state.isMutating,
                        modifier = Modifier.weight(1f)
                    )
                    SmartPlaylistRefreshButton(
                        isRefreshing = loaded.isRefreshing,
                        onRefresh = onRefresh
                    )
                }
                if (state.isMutating) {
                    Text(
                        text = stringResource(R.string.smartPlaylists_busy),
                        style = MaterialTheme.typography.bodySmall,
                        color = MarinerPalette.OnSurfaceVariant
                    )
                }
                state.mutationError?.let { SmartPlaylistMutationError(it) }
            }
        }
        if (loaded.isRefreshing) {
            item {
                val description = stringResource(R.string.smartPlaylists_loadingAccessibility)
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
        if (loaded.playlists.isEmpty()) {
            item {
                MarinerMessage(
                    title = stringResource(R.string.smartPlaylists_emptyTitle),
                    message = stringResource(R.string.smartPlaylists_emptyMessage)
                )
            }
        } else {
            items(
                items = loaded.playlists,
                key = { "smart-playlist-${it.id}" }
            ) { playlist ->
                SmartPlaylistRow(
                    playlist = playlist,
                    busy = state.isMutating,
                    onOpen = { onOpenPlaylist(playlist.id, playlist.name) },
                    onEdit = { onEditPlaylist(playlist.id, playlist.name) },
                    onRename = { onRenameClick(playlist) },
                    onDelete = { onDeleteClick(playlist) }
                )
            }
        }
    }
}

@Composable
private fun SmartPlaylistMutationError(message: String) {
    Text(
        text = message,
        style = MaterialTheme.typography.bodySmall,
        color = MarinerPalette.Error,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    )
}

@Composable
private fun SmartPlaylistRefreshButton(isRefreshing: Boolean, onRefresh: () -> Unit) {
    val description = stringResource(R.string.smartPlaylists_refreshDescription)
    MarinerSecondaryButton(
        text = stringResource(R.string.smartPlaylists_refresh),
        onClick = onRefresh,
        enabled = !isRefreshing,
        modifier = Modifier.semantics { contentDescription = description }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SmartPlaylistRow(
    playlist: SmartPlaylistUi,
    busy: Boolean,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val openLabel = stringResource(R.string.smartPlaylists_openDescription, playlist.name)
    val rowDescription = stringResource(
        R.string.smartPlaylists_rowDescription,
        playlist.name,
        playlist.summary
    )
    val editLabel = stringResource(R.string.smartPlaylists_edit)
    val renameLabel = stringResource(R.string.smartPlaylists_rename)
    val deleteLabel = stringResource(R.string.smartPlaylists_delete)
    val editDescription = stringResource(
        R.string.smartPlaylists_editDescription,
        playlist.name
    )
    val renameDescription = stringResource(
        R.string.smartPlaylists_renameDescription,
        playlist.name
    )
    val deleteDescription = stringResource(
        R.string.smartPlaylists_deleteDescription,
        playlist.name
    )
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(MarinerRadius.medium),
        color = MarinerPalette.SurfaceContainerLow,
        border = BorderStroke(
            width = MarinerSpacing.xs / 2,
            color = MarinerPalette.OutlineVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(MarinerSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = MarinerSpacing.minTouchTarget)
                    .clickable(role = Role.Button, onClickLabel = openLabel, onClick = onOpen)
                    .semantics(mergeDescendants = true) {
                        contentDescription = rowDescription
                    }
                    .padding(MarinerSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
            ) {
                Text(
                    text = playlist.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MarinerPalette.OnSurface
                )
                if (playlist.autoUpdating) {
                    Text(
                        text = stringResource(R.string.smartPlaylists_autoUpdating),
                        style = MaterialTheme.typography.labelMedium,
                        color = MarinerPalette.PortLight
                    )
                }
                Text(
                    text = playlist.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                MarinerSecondaryButton(
                    text = editLabel,
                    onClick = onEdit,
                    enabled = !busy,
                    modifier = Modifier.semantics { contentDescription = editDescription }
                )
                MarinerSecondaryButton(
                    text = renameLabel,
                    onClick = onRename,
                    enabled = !busy,
                    modifier = Modifier.semantics { contentDescription = renameDescription }
                )
                MarinerSecondaryButton(
                    text = deleteLabel,
                    onClick = onDelete,
                    enabled = !busy,
                    destructive = true,
                    modifier = Modifier.semantics { contentDescription = deleteDescription }
                )
            }
        }
    }
}
