package blue.mariner.mariner.collections

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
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
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerTextField
import blue.mariner.mariner.core.design.MarinerTopBar

@Composable
fun CollectionsRoute(
    onBack: () -> Unit,
    onOpenCollection: (String, String) -> Unit,
    viewModel: CollectionsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.load() }
    CollectionsScreen(
        state = state,
        onBack = onBack,
        onRetry = viewModel::retry,
        onRefresh = viewModel::refresh,
        onCreate = viewModel::create,
        onRename = viewModel::rename,
        onDelete = viewModel::delete,
        onOpenCollection = onOpenCollection
    )
}

@Composable
fun CollectionsScreen(
    state: CollectionsUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onRefresh: () -> Unit,
    onCreate: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (String) -> Unit,
    onOpenCollection: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    var showCreate by remember { mutableStateOf(false) }
    var createName by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<CollectionUi?>(null) }
    var renameName by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<CollectionUi?>(null) }
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        MarinerTopBar(
            title = stringResource(R.string.collections_title),
            backContentDescription = stringResource(R.string.common_back),
            onBack = onBack
        )
        when (val content = state.state) {
            CollectionsState.Loading -> CollectionsLoading(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is CollectionsState.Error -> CollectionsError(
                message = content.message,
                onRetry = onRetry,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is CollectionsState.Loaded -> CollectionsLoaded(
                state = state,
                loaded = content,
                onRefresh = onRefresh,
                onCreateClick = {
                    createName = ""
                    showCreate = true
                },
                onRenameClick = { collection ->
                    renameTarget = collection
                    renameName = collection.name
                },
                onDeleteClick = { deleteTarget = it },
                onOpenCollection = onOpenCollection,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
    if (showCreate) {
        CollectionNameDialog(
            title = stringResource(R.string.collections_create),
            confirmText = stringResource(R.string.collections_createAction),
            name = createName,
            busy = state.isMutating,
            onNameChange = { createName = it },
            onConfirm = {
                val trimmed = createName.trim()
                if (trimmed.isNotEmpty() && !state.isMutating) {
                    showCreate = false
                    onCreate(trimmed)
                }
            },
            onDismiss = { showCreate = false }
        )
    }
    renameTarget?.let { target ->
        CollectionNameDialog(
            title = stringResource(R.string.collections_renameTitle),
            confirmText = stringResource(R.string.common_save),
            name = renameName,
            busy = state.isMutating,
            onNameChange = { renameName = it },
            onConfirm = {
                val trimmed = renameName.trim()
                if (trimmed.isNotEmpty() && !state.isMutating) {
                    renameTarget = null
                    onRename(target.id, trimmed)
                }
            },
            onDismiss = { renameTarget = null }
        )
    }
    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { if (!state.isMutating) deleteTarget = null },
            title = { Text(text = stringResource(R.string.collections_deleteConfirmTitle)) },
            text = {
                Text(
                    text = stringResource(
                        R.string.collections_deleteConfirmMessage,
                        target.name
                    )
                )
            },
            confirmButton = {
                MarinerSecondaryButton(
                    text = stringResource(R.string.collections_delete),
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
private fun CollectionNameDialog(
    title: String,
    confirmText: String,
    name: String,
    busy: Boolean,
    onNameChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(text = title) },
        text = {
            MarinerTextField(
                value = name,
                onValueChange = onNameChange,
                label = stringResource(R.string.collections_nameLabel),
                placeholder = stringResource(R.string.collections_namePlaceholder),
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            MarinerPrimaryButton(
                text = confirmText,
                onClick = onConfirm,
                enabled = !busy && name.trim().isNotEmpty()
            )
        },
        dismissButton = {
            MarinerSecondaryButton(
                text = stringResource(R.string.common_cancel),
                onClick = onDismiss,
                enabled = !busy
            )
        }
    )
}
