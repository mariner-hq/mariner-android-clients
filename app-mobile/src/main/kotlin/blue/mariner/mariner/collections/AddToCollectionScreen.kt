package blue.mariner.mariner.collections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerLoading
import blue.mariner.mariner.core.design.MarinerMessage
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTextField
import blue.mariner.mariner.core.design.MarinerTopBar
import blue.mariner.mariner.discovery.DiscoveryActionRow

@Composable
fun AddToCollectionRoute(
    targetKind: CollectionTargetKind,
    targetId: String,
    targetTitle: String,
    onBack: () -> Unit,
    viewModel: AddToCollectionViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(targetKind, targetId, targetTitle) {
        viewModel.load(targetKind, targetId, targetTitle)
    }
    AddToCollectionScreen(
        state = state,
        fallbackTitle = targetTitle,
        onBack = onBack,
        onRetry = viewModel::retry,
        onNewNameChange = viewModel::onNewNameChange,
        onCreateAndAdd = viewModel::createAndAdd,
        onToggle = viewModel::toggle
    )
}

@Composable
fun AddToCollectionScreen(
    state: AddToCollectionUiState,
    fallbackTitle: String,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onNewNameChange: (String) -> Unit,
    onCreateAndAdd: () -> Unit,
    onToggle: (CollectionUi) -> Unit,
    modifier: Modifier = Modifier
) {
    val targetTitle = state.target?.title?.takeIf(String::isNotBlank) ?: fallbackTitle
    val targetKindLabel = when (state.target?.kind) {
        CollectionTargetKind.Show -> stringResource(R.string.addToCollection_targetShow)
        CollectionTargetKind.Item, null -> stringResource(R.string.addToCollection_targetItem)
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        MarinerTopBar(
            title = stringResource(R.string.addToCollection_title),
            backContentDescription = stringResource(R.string.common_back),
            onBack = onBack
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = MarinerSpacing.lg, vertical = MarinerSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            Text(
                text = stringResource(
                    R.string.collections_rowDescription,
                    targetTitle,
                    targetKindLabel
                ),
                style = MaterialTheme.typography.titleMedium,
                color = MarinerPalette.OnSurface
            )
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                MarinerTextField(
                    value = state.newName,
                    onValueChange = onNewNameChange,
                    label = stringResource(R.string.addToCollection_newNameLabel),
                    enabled = !state.isCreating,
                    modifier = Modifier.fillMaxWidth()
                )
                MarinerPrimaryButton(
                    text = stringResource(R.string.addToCollection_createAndAdd),
                    onClick = onCreateAndAdd,
                    enabled = state.newName.trim().isNotEmpty() && !state.isCreating,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (state.isCreating) {
                val description = stringResource(R.string.addToCollection_busy)
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(MarinerSpacing.xs)
                        .semantics { contentDescription = description },
                    color = MarinerPalette.PortLight,
                    trackColor = MarinerPalette.SurfaceContainerHigh
                )
            }
            state.mutationError?.let { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MarinerPalette.Error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
        }
        when (val content = state.state) {
            AddToCollectionState.Loading -> AddToCollectionLoading(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is AddToCollectionState.Error -> AddToCollectionError(
                message = content.message,
                onRetry = onRetry,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is AddToCollectionState.Loaded -> AddToCollectionLoaded(
                state = state,
                loaded = content,
                onToggle = onToggle,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
}

@Composable
private fun AddToCollectionLoading(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(
            space = MarinerSpacing.md,
            alignment = Alignment.CenterVertically
        )
    ) {
        MarinerLoading(
            contentDescription = stringResource(R.string.addToCollection_loadingAccessibility)
        )
        Text(
            text = stringResource(R.string.addToCollection_loading),
            style = MaterialTheme.typography.bodyLarge,
            color = MarinerPalette.OnSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun AddToCollectionError(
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
            title = stringResource(R.string.addToCollection_couldNotLoad),
            message = message,
            actionText = stringResource(R.string.common_tryAgain),
            onAction = onRetry
        )
    }
}

@Composable
private fun AddToCollectionLoaded(
    state: AddToCollectionUiState,
    loaded: AddToCollectionState.Loaded,
    onToggle: (CollectionUi) -> Unit,
    modifier: Modifier = Modifier
) {
    val targetTitle = state.target?.title.orEmpty()
    val displayTarget = targetTitle.ifBlank { stringResource(R.string.detail_untitled) }
    if (loaded.collections.isEmpty()) {
        Column(
            modifier = modifier
                .verticalScroll(rememberScrollState())
                .padding(MarinerSpacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            MarinerMessage(
                title = stringResource(R.string.addToCollection_emptyTitle),
                message = stringResource(R.string.addToCollection_emptyMessage)
            )
        }
        return
    }
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(MarinerSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        items(
            items = loaded.collections,
            key = { "add-collection-${it.id}" }
        ) { collection ->
            val inCollection = collection.containsTarget == true
            val isBusy = state.busyCollectionIds.contains(collection.id)
            val status = stringResource(
                if (inCollection) {
                    R.string.addToCollection_inCollection
                } else {
                    R.string.addToCollection_notInCollection
                }
            )
            DiscoveryActionRow(
                title = collection.name,
                subtitle = collection.itemCountLabel,
                metadata = status,
                openDescription = null,
                onClick = null,
                actionText = stringResource(
                    when {
                        isBusy && inCollection -> R.string.addToCollection_removing
                        isBusy -> R.string.addToCollection_adding
                        inCollection -> R.string.addToCollection_remove
                        else -> R.string.addToCollection_add
                    }
                ),
                actionDescription = stringResource(
                    if (inCollection) {
                        R.string.addToCollection_removeDescription
                    } else {
                        R.string.addToCollection_addDescription
                    },
                    displayTarget,
                    collection.name
                ),
                actionEnabled = !isBusy && !state.isCreating,
                onAction = { onToggle(collection) },
                errorMessage = state.collectionErrors[collection.id]
            )
        }
    }
}
