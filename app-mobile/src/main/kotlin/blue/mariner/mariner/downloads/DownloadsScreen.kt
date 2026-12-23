package blue.mariner.mariner.downloads

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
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
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTopBar

@Composable
fun DownloadsRoute(
    onBack: (() -> Unit)? = null,
    onPlayLocal: (String, String) -> Unit,
    reselectToken: Long = 0L,
    viewModel: DownloadsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.onForeground()
                Lifecycle.Event.ON_STOP -> viewModel.onBackground()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        viewModel.onForeground()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.onBackground()
        }
    }
    val play = state.playRequest
    LaunchedEffect(play) {
        if (play != null) {
            onPlayLocal(play.itemId, play.title)
            viewModel.consumePlayRequest()
        }
    }
    DownloadsScreen(
        state = state,
        onBack = onBack,
        onRefresh = viewModel::refresh,
        onRetry = viewModel::retry,
        onCancel = viewModel::cancel,
        onRetryItem = viewModel::retryItem,
        onDelete = viewModel::requestDelete,
        onConfirmDelete = viewModel::confirmDelete,
        onDismissDelete = viewModel::dismissDelete,
        onPlayLocal = viewModel::playLocal,
        onDismissActionError = viewModel::clearActionError,
        reselectToken = reselectToken
    )
}

@Composable
fun DownloadsScreen(
    state: DownloadsUiState,
    onBack: (() -> Unit)?,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    onCancel: (String) -> Unit,
    onRetryItem: (String) -> Unit,
    onDelete: (String) -> Unit,
    onConfirmDelete: () -> Unit,
    onDismissDelete: () -> Unit,
    onPlayLocal: (String) -> Unit,
    onDismissActionError: () -> Unit,
    modifier: Modifier = Modifier,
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
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        val showRefresh = !state.isRefreshing &&
            state.content != DownloadsContentState.Loading
        MarinerTopBar(
            title = stringResource(R.string.downloads_title),
            backContentDescription = if (onBack != null) {
                stringResource(R.string.common_back)
            } else {
                null
            },
            onBack = onBack,
            actionText = if (showRefresh) stringResource(R.string.downloads_refresh) else null,
            onAction = if (showRefresh) onRefresh else null
        )
        when (val content = state.content) {
            DownloadsContentState.Loading -> DownloadsLoading(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is DownloadsContentState.Error -> DownloadsError(
                message = content.message,
                onRetry = onRetry,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is DownloadsContentState.Loaded -> DownloadsLoaded(
                state = state,
                items = content.items,
                onRefresh = onRefresh,
                onCancel = onCancel,
                onRetryItem = onRetryItem,
                onDelete = onDelete,
                onPlayLocal = onPlayLocal,
                onDismissActionError = onDismissActionError,
                listState = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            DownloadsContentState.Empty -> DownloadsEmpty(
                state = state,
                onRefresh = onRefresh,
                onDismissActionError = onDismissActionError,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            DownloadsContentState.PendingDeletion -> DownloadsPendingDeletion(
                onRetry = onRetry,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
    state.pendingDelete?.let { pending ->
        DownloadsDeleteDialog(
            pending = pending,
            onConfirm = onConfirmDelete,
            onDismiss = onDismissDelete
        )
    }
}

@Composable
private fun DownloadsLoading(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(
            space = MarinerSpacing.md,
            alignment = Alignment.CenterVertically
        )
    ) {
        MarinerLoading(contentDescription = stringResource(R.string.downloads_loadingAccessibility))
        Text(
            text = stringResource(R.string.downloads_loading),
            style = MaterialTheme.typography.bodyLarge,
            color = MarinerPalette.OnSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun DownloadsError(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        MarinerMessage(
            title = stringResource(R.string.downloads_couldNotLoad),
            message = message,
            actionText = stringResource(R.string.common_tryAgain),
            onAction = onRetry
        )
    }
}

@Composable
private fun DownloadsLoaded(
    state: DownloadsUiState,
    items: List<DownloadItemUi>,
    onRefresh: () -> Unit,
    onCancel: (String) -> Unit,
    onRetryItem: (String) -> Unit,
    onDelete: (String) -> Unit,
    onPlayLocal: (String) -> Unit,
    onDismissActionError: () -> Unit,
    listState: LazyListState,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        state = listState,
        modifier = modifier,
        contentPadding = PaddingValues(MarinerSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        if (state.isRefreshing) {
            item {
                RefreshingBar()
            }
        }
        state.refreshError?.let { message ->
            item {
                MarinerInlineError(
                    message = message,
                    retryText = stringResource(R.string.common_tryAgain),
                    onRetry = onRefresh
                )
            }
        }
        state.actionError?.let { message ->
            item {
                MarinerInlineError(
                    message = message,
                    retryText = stringResource(R.string.common_dismiss),
                    onRetry = onDismissActionError
                )
            }
        }
        items(items, key = { it.itemId }) { item ->
            DownloadItemCard(
                item = item,
                busy = item.itemId in state.busyItemIds,
                onCancel = { onCancel(item.itemId) },
                onRetry = { onRetryItem(item.itemId) },
                onDelete = { onDelete(item.itemId) },
                onPlayLocal = { onPlayLocal(item.itemId) }
            )
        }
    }
}

@Composable
private fun DownloadsEmpty(
    state: DownloadsUiState,
    onRefresh: () -> Unit,
    onDismissActionError: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (state.isRefreshing) {
            RefreshingBar()
        }
        state.refreshError?.let { message ->
            MarinerInlineError(
                message = message,
                retryText = stringResource(R.string.common_tryAgain),
                onRetry = onRefresh
            )
        }
        state.actionError?.let { message ->
            MarinerInlineError(
                message = message,
                retryText = stringResource(R.string.common_dismiss),
                onRetry = onDismissActionError
            )
        }
        MarinerMessage(
            title = stringResource(R.string.downloads_emptyTitle),
            message = stringResource(R.string.downloads_emptyMessage)
        )
    }
}

@Composable
private fun DownloadsPendingDeletion(onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        MarinerMessage(
            title = stringResource(R.string.downloads_pendingDeletionTitle),
            message = stringResource(R.string.downloads_pendingDeletionMessage),
            actionText = stringResource(R.string.common_tryAgain),
            onAction = onRetry
        )
    }
}

@Composable
private fun RefreshingBar() {
    val description = stringResource(R.string.downloads_loadingAccessibility)
    LinearProgressIndicator(
        modifier = Modifier
            .fillMaxWidth()
            .height(MarinerSpacing.xs)
            .semantics { contentDescription = description },
        color = MarinerPalette.PortLight,
        trackColor = MarinerPalette.SurfaceContainerHigh
    )
}

@Composable
private fun DownloadsDeleteDialog(
    pending: DownloadDeleteConfirmation,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val confirmLabel = stringResource(R.string.downloads_deleteConfirm)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MarinerPalette.SurfaceContainerHigh,
        titleContentColor = MarinerPalette.OnSurface,
        textContentColor = MarinerPalette.OnSurfaceVariant,
        title = {
            Text(
                text = stringResource(R.string.downloads_deleteTitle),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Text(
                text = stringResource(R.string.downloads_deleteMessage, pending.title),
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                modifier = Modifier
                    .heightIn(min = MarinerSpacing.minTouchTarget)
                    .semantics { contentDescription = confirmLabel },
                colors = ButtonDefaults.textButtonColors(contentColor = MarinerPalette.Error)
            ) {
                Text(
                    text = confirmLabel,
                    style = MaterialTheme.typography.labelLarge
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = MarinerSpacing.minTouchTarget),
                colors = ButtonDefaults.textButtonColors(contentColor = MarinerPalette.PortLight)
            ) {
                Text(
                    text = stringResource(R.string.common_cancel),
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    )
}
