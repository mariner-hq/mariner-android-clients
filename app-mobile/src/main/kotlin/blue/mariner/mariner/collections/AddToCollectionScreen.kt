package blue.mariner.mariner.collections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerMessage
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTextField
import blue.mariner.mariner.core.design.MarinerTopBar
import blue.mariner.mariner.discovery.DiscoveryActionRow
import blue.mariner.mariner.discovery.DiscoveryRowAction
import blue.mariner.mariner.discovery.ListingLoading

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
        LazyColumn(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .widthIn(max = MarinerSpacing.maxContentWidth)
                .fillMaxSize(),
            contentPadding = PaddingValues(MarinerSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            item(key = "target") {
                Text(
                    text = stringResource(
                        R.string.collections_rowDescription,
                        targetTitle,
                        targetKindLabel
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    color = MarinerPalette.OnSurface,
                    modifier = Modifier.semantics { heading() }
                )
            }
            item(key = "name") {
                MarinerTextField(
                    value = state.newName,
                    onValueChange = onNewNameChange,
                    label = stringResource(R.string.addToCollection_newNameLabel),
                    enabled = !state.isCreating,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            item(key = "create") {
                MarinerPrimaryButton(
                    text = stringResource(R.string.addToCollection_createAndAdd),
                    onClick = onCreateAndAdd,
                    enabled = state.newName.trim().isNotEmpty() && !state.isCreating,
                    modifier = Modifier.fillMaxWidth()
                )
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
                state.mutationError?.let { MutationErrorText(it) }
            }
            when (val content = state.state) {
                AddToCollectionState.Loading -> item {
                    ListingLoading(
                        label = stringResource(R.string.addToCollection_loading),
                        description = stringResource(R.string.addToCollection_loadingAccessibility),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                is AddToCollectionState.Error -> item {
                    MarinerMessage(
                        title = stringResource(R.string.addToCollection_couldNotLoad),
                        message = content.message,
                        actionText = stringResource(R.string.common_tryAgain),
                        onAction = onRetry,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                is AddToCollectionState.Loaded -> {
                    if (content.collections.isEmpty()) {
                        item {
                            MarinerMessage(
                                title = stringResource(R.string.addToCollection_emptyTitle),
                                message = stringResource(R.string.addToCollection_emptyMessage),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    items(content.collections, key = { "add-collection-${it.id}" }) { collection ->
                        MembershipRow(collection, targetTitle, state, onToggle)
                    }
                }
            }
        }
    }
}

@Composable
private fun MembershipRow(
    collection: CollectionUi,
    targetTitle: String,
    state: AddToCollectionUiState,
    onToggle: (CollectionUi) -> Unit
) {
    val displayTarget = targetTitle.ifBlank { stringResource(R.string.detail_untitled) }
    val inCollection = collection.containsTarget == true
    val isBusy = collection.id in state.busyCollectionIds
    val status = if (inCollection) {
        R.string.addToCollection_inCollection
    } else {
        R.string.addToCollection_notInCollection
    }
    DiscoveryActionRow(
        title = collection.name,
        categoryIcon = MarinerIcon.Collections,
        subtitle = collection.itemCountLabel,
        metadata = stringResource(status)
    ) {
        DiscoveryRowAction(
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
