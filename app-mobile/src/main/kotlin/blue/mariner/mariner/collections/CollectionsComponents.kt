package blue.mariner.mariner.collections

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerInlineError
import blue.mariner.mariner.core.design.MarinerLoading
import blue.mariner.mariner.core.design.MarinerMessage
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.discovery.BreadthArtworkPlaceholder

@Composable
internal fun CollectionsLoading(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(
            space = MarinerSpacing.md,
            alignment = Alignment.CenterVertically
        )
    ) {
        MarinerLoading(
            contentDescription = stringResource(R.string.collections_loadingAccessibility)
        )
        Text(
            text = stringResource(R.string.collections_loading),
            style = MaterialTheme.typography.bodyLarge,
            color = MarinerPalette.OnSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
internal fun CollectionsError(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        MarinerMessage(
            title = stringResource(R.string.collections_couldNotLoad),
            message = message,
            actionText = stringResource(R.string.common_tryAgain),
            onAction = onRetry
        )
    }
}

@Composable
internal fun CollectionsLoaded(
    state: CollectionsUiState,
    loaded: CollectionsState.Loaded,
    onRefresh: () -> Unit,
    onCreateClick: () -> Unit,
    onRenameClick: (CollectionUi) -> Unit,
    onDeleteClick: (CollectionUi) -> Unit,
    onOpenCollection: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (loaded.collections.isEmpty() && !loaded.isRefreshing && loaded.refreshError == null) {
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
                title = stringResource(R.string.collections_emptyTitle),
                message = stringResource(R.string.collections_emptyMessage)
            )
            MarinerPrimaryButton(
                text = stringResource(R.string.collections_create),
                onClick = onCreateClick,
                enabled = !state.isMutating
            )
            state.mutationError?.let { MutationErrorText(it) }
            CollectionsRefreshButton(isRefreshing = loaded.isRefreshing, onRefresh = onRefresh)
        }
        return
    }
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(MarinerSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        item {
            CollectionHeader(
                state = state,
                loaded = loaded,
                onCreateClick = onCreateClick,
                onRefresh = onRefresh
            )
        }
        if (loaded.isRefreshing) {
            item {
                val description = stringResource(R.string.collections_loadingAccessibility)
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
        if (loaded.collections.isEmpty()) {
            item {
                MarinerMessage(
                    title = stringResource(R.string.collections_emptyTitle),
                    message = stringResource(R.string.collections_emptyMessage)
                )
            }
        } else {
            items(
                items = loaded.collections,
                key = { "collection-${it.id}" }
            ) { collection ->
                CollectionRow(
                    collection = collection,
                    busy = state.isMutating,
                    onOpen = { onOpenCollection(collection.id, collection.name) },
                    onRename = { onRenameClick(collection) },
                    onDelete = { onDeleteClick(collection) }
                )
            }
        }
    }
}

@Composable
private fun CollectionHeader(
    state: CollectionsUiState,
    loaded: CollectionsState.Loaded,
    onCreateClick: () -> Unit,
    onRefresh: () -> Unit
) {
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
                text = stringResource(R.string.collections_create),
                onClick = onCreateClick,
                enabled = !state.isMutating,
                modifier = Modifier.weight(1f)
            )
            CollectionsRefreshButton(isRefreshing = loaded.isRefreshing, onRefresh = onRefresh)
        }
        if (state.isMutating) {
            Text(
                text = stringResource(R.string.collections_busy),
                style = MaterialTheme.typography.bodySmall,
                color = MarinerPalette.OnSurfaceVariant
            )
        }
        state.mutationError?.let { MutationErrorText(it) }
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
private fun CollectionsRefreshButton(isRefreshing: Boolean, onRefresh: () -> Unit) {
    val description = stringResource(R.string.collections_refreshDescription)
    MarinerSecondaryButton(
        text = stringResource(R.string.collections_refresh),
        onClick = onRefresh,
        enabled = !isRefreshing,
        modifier = Modifier.semantics { contentDescription = description }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CollectionRow(
    collection: CollectionUi,
    busy: Boolean,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val rowDescription = stringResource(
        R.string.collections_rowDescription,
        collection.name,
        collection.itemCountLabel
    )
    val renameLabel = stringResource(R.string.collections_rename)
    val deleteLabel = stringResource(R.string.collections_delete)
    val renameDescription = stringResource(
        R.string.collections_rowDescription,
        collection.name,
        renameLabel
    )
    val deleteDescription = stringResource(
        R.string.collections_rowDescription,
        collection.name,
        deleteLabel
    )
    androidx.compose.material3.Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(
            blue.mariner.mariner.core.design.MarinerRadius.medium
        ),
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = MarinerSpacing.minTouchTarget)
                    .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onOpen)
                    .semantics(mergeDescendants = true) {
                        contentDescription = rowDescription
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
            ) {
                BreadthArtworkPlaceholder(
                    hasArtwork = false,
                    modifier = Modifier.padding(MarinerSpacing.xs)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
                ) {
                    Text(
                        text = collection.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MarinerPalette.OnSurface
                    )
                    Text(
                        text = collection.itemCountLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MarinerPalette.OnSurfaceVariant
                    )
                }
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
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
