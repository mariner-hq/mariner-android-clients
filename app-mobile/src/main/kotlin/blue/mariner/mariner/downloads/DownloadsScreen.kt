package blue.mariner.mariner.downloads

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerInlineError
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
    reselectToken: Long = 0L,
    initialDetailsItemId: String? = null
) {
    val gridState = rememberLazyGridState()
    var handledReselect by rememberSaveable { mutableLongStateOf(reselectToken) }
    var expandedDetailsId by rememberSaveable { mutableStateOf(initialDetailsItemId) }
    val loadedItems = (state.content as? DownloadsContentState.Loaded)?.items
    LaunchedEffect(loadedItems, expandedDetailsId) {
        val expandedId = expandedDetailsId
        if (expandedId != null && loadedItems?.none { it.itemId == expandedId } == true) {
            expandedDetailsId = null
        }
    }
    LaunchedEffect(reselectToken) {
        if (reselectToken != handledReselect) {
            handledReselect = reselectToken
            gridState.scrollToItem(0)
        }
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MarinerPalette.Background)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
        ) {
            val fontScale = LocalDensity.current.fontScale
            val viewportWidth = maxWidth
            val compactHeight = DownloadsLayoutMetrics.isCompactHeight(maxHeight, fontScale)
            Column(modifier = Modifier.fillMaxSize()) {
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
                    actionText = if (showRefresh) {
                        stringResource(R.string.downloads_refresh)
                    } else {
                        null
                    },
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
                        onDelete = { itemId ->
                            expandedDetailsId = null
                            onDelete(itemId)
                        },
                        onPlayLocal = onPlayLocal,
                        onDismissActionError = onDismissActionError,
                        expandedDetailsId = expandedDetailsId,
                        onToggleDetails = { itemId ->
                            expandedDetailsId = if (expandedDetailsId == itemId) {
                                null
                            } else {
                                itemId
                            }
                        },
                        gridState = gridState,
                        viewportWidth = viewportWidth,
                        compactHeight = compactHeight,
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
private fun DownloadsLoaded(
    state: DownloadsUiState,
    items: List<DownloadItemUi>,
    onRefresh: () -> Unit,
    onCancel: (String) -> Unit,
    onRetryItem: (String) -> Unit,
    onDelete: (String) -> Unit,
    onPlayLocal: (String) -> Unit,
    onDismissActionError: () -> Unit,
    expandedDetailsId: String?,
    onToggleDetails: (String) -> Unit,
    gridState: LazyGridState,
    viewportWidth: Dp,
    compactHeight: Boolean,
    modifier: Modifier = Modifier
) {
    val fontScale = LocalDensity.current.fontScale
    val accessible = DownloadsLayoutMetrics.usesAccessibleLayout(fontScale)
    val horizontalPadding = DownloadsLayoutMetrics.horizontalPadding(viewportWidth)
    val gap = DownloadsLayoutMetrics.gridGap(viewportWidth)
    val columns = DownloadsLayoutMetrics.columns(
        viewportWidth = viewportWidth,
        horizontalPadding = horizontalPadding,
        gap = gap,
        fontScale = fontScale
    )
    val savedCount = items.count { it.canPlayLocal }
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        state = gridState,
        modifier = modifier.testTag("downloads-grid"),
        contentPadding = PaddingValues(
            start = horizontalPadding,
            end = horizontalPadding,
            top = if (compactHeight) MarinerSpacing.xs else MarinerSpacing.sm,
            bottom = MarinerSpacing.xxl
        ),
        horizontalArrangement = Arrangement.spacedBy(gap),
        verticalArrangement = Arrangement.spacedBy(
            if (compactHeight) MarinerSpacing.md else MarinerSpacing.xxl
        )
    ) {
        if (state.isRefreshing) {
            item(
                key = "downloads-refreshing",
                span = { GridItemSpan(maxLineSpan) }
            ) {
                RefreshingBar()
            }
        }
        state.refreshError?.let { message ->
            item(
                key = "downloads-refresh-error",
                span = { GridItemSpan(maxLineSpan) }
            ) {
                MarinerInlineError(
                    message = message,
                    retryText = stringResource(R.string.common_tryAgain),
                    onRetry = onRefresh
                )
            }
        }
        state.actionError?.let { message ->
            item(
                key = "downloads-action-error",
                span = { GridItemSpan(maxLineSpan) }
            ) {
                MarinerInlineError(
                    message = message,
                    retryText = stringResource(R.string.common_dismiss),
                    onRetry = onDismissActionError
                )
            }
        }
        item(
            key = "downloads-summary",
            span = { GridItemSpan(maxLineSpan) }
        ) {
            DownloadsSummary(
                savedCount = savedCount,
                totalCount = items.size
            )
        }
        items(
            items = items,
            key = { it.itemId }
        ) { item ->
            DownloadItemCard(
                item = item,
                busy = item.itemId in state.busyItemIds,
                compactHeight = compactHeight,
                accessible = accessible,
                expanded = item.itemId == expandedDetailsId,
                onCancel = { onCancel(item.itemId) },
                onRetry = { onRetryItem(item.itemId) },
                onDelete = { onDelete(item.itemId) },
                onDetails = { onToggleDetails(item.itemId) },
                onPlayLocal = { onPlayLocal(item.itemId) }
            )
        }
    }
}

@Composable
private fun DownloadsSummary(savedCount: Int, totalCount: Int, modifier: Modifier = Modifier) {
    Text(
        text = stringResource(
            R.string.downloads_summaryFormat,
            savedCount,
            totalCount
        ),
        style = MaterialTheme.typography.bodyMedium,
        color = MarinerPalette.OnSurfaceVariant,
        modifier = modifier
            .testTag("downloads-summary")
            .semantics { heading() }
    )
}
