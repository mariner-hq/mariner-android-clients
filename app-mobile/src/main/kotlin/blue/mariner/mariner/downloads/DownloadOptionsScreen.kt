package blue.mariner.mariner.downloads

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTopBar
import blue.mariner.mariner.discovery.ListingError
import blue.mariner.mariner.discovery.ListingLoading

@Composable
fun DownloadOptionsRoute(
    itemId: String,
    title: String,
    onBack: () -> Unit,
    onOpenDownloads: () -> Unit,
    viewModel: DownloadOptionsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(itemId, title) { viewModel.load(itemId, title) }
    DownloadOptionsScreen(
        state = state,
        onBack = onBack,
        onRetry = viewModel::retry,
        onOpenDownloads = onOpenDownloads,
        onSelectTier = viewModel::selectTier,
        onSelectCodec = viewModel::selectCodec,
        onSubmit = viewModel::submit
    )
}

@Composable
fun DownloadOptionsScreen(
    state: DownloadOptionsUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onOpenDownloads: () -> Unit,
    onSelectTier: (String) -> Unit,
    onSelectCodec: (String) -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        MarinerTopBar(
            title = stringResource(R.string.downloads_optionsTitle),
            backContentDescription = stringResource(R.string.common_back),
            onBack = onBack
        )
        when (val content = state.displayState) {
            DownloadOptionsState.Loading -> ListingLoading(
                label = stringResource(R.string.downloads_optionsLoading),
                description = stringResource(R.string.downloads_optionsLoadingAccessibility),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is DownloadOptionsState.Error -> ListingError(
                title = stringResource(R.string.downloads_optionsCouldNotLoad),
                message = content.message,
                onRetry = onRetry,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is DownloadOptionsState.Loaded -> DownloadOptionsLoaded(
                state = state,
                options = content.options,
                onOpenDownloads = onOpenDownloads,
                onSelectTier = onSelectTier,
                onSelectCodec = onSelectCodec,
                onSubmit = onSubmit,
                onRetry = onRetry,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
}

@Composable
private fun DownloadOptionsLoaded(
    state: DownloadOptionsUiState,
    options: DownloadOptionsContent,
    onOpenDownloads: () -> Unit,
    onSelectTier: (String) -> Unit,
    onSelectCodec: (String) -> Unit,
    onSubmit: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val displayTitle = state.title.trim().ifEmpty { stringResource(R.string.detail_untitled) }
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(MarinerSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xl)
    ) {
        Text(
            text = displayTitle,
            style = MaterialTheme.typography.headlineMedium,
            color = MarinerPalette.TextFoam,
            modifier = Modifier.semantics { heading() }
        )
        val queued = state.queued
        val existing = state.existing
        when {
            state.pendingPurge -> {
                MarinerMessage(
                    title = stringResource(R.string.downloads_pendingDeletionTitle),
                    message = stringResource(R.string.downloads_errorCleanupPending)
                )
                OpenDownloadsButton(onOpenDownloads)
            }
            queued != null -> QueuedDownloadCard(
                item = queued,
                title = displayTitle,
                onOpenDownloads = onOpenDownloads
            )
            existing != null && state.existingLocked ->
                ExistingDownloadCard(item = existing, onOpenDownloads = onOpenDownloads)
            else -> {
                if (existing != null) {
                    ExistingInactiveCard(item = existing)
                }
                if (options.hasChoices) {
                    DownloadOptionsForm(
                        state = state,
                        options = options,
                        displayTitle = displayTitle,
                        onSelectTier = onSelectTier,
                        onSelectCodec = onSelectCodec,
                        onSubmit = onSubmit
                    )
                } else if (options.originalOnly) {
                    MarinerMessage(
                        title = stringResource(R.string.downloads_optionsUnavailableTitle),
                        message = stringResource(R.string.downloads_optionsOriginalOnly)
                    )
                } else {
                    MarinerMessage(
                        title = stringResource(R.string.downloads_optionsUnavailableTitle),
                        message = stringResource(R.string.downloads_optionsNoOptions)
                    )
                }
            }
        }
    }
}

@Composable
private fun DownloadOptionsForm(
    state: DownloadOptionsUiState,
    options: DownloadOptionsContent,
    displayTitle: String,
    onSelectTier: (String) -> Unit,
    onSelectCodec: (String) -> Unit,
    onSubmit: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        if (options.tiers.isNotEmpty()) {
            SectionHeading(stringResource(R.string.downloads_optionsTiers))
            options.tiers.forEach { tier ->
                DownloadOptionRow(
                    label = tier.name,
                    details = tier.details,
                    selected = tier.name == options.selectedTierName,
                    enabled = !state.isSubmitting,
                    selectDescription = stringResource(
                        R.string.downloads_optionsSelectTier,
                        tier.name
                    ),
                    onClick = { onSelectTier(tier.name) }
                )
            }
        }
        if (options.codecs.isNotEmpty()) {
            SectionHeading(stringResource(R.string.downloads_optionsCodecs))
            options.codecs.forEach { codec ->
                DownloadOptionRow(
                    label = codec.label,
                    details = codec.details,
                    selected = codec.videoCodec == options.selectedCodecVideo,
                    enabled = !state.isSubmitting,
                    selectDescription = stringResource(
                        R.string.downloads_optionsSelectCodec,
                        codec.label
                    ),
                    onClick = { onSelectCodec(codec.videoCodec) }
                )
            }
        }
        state.submitError?.let { message ->
            MarinerInlineError(
                message = message,
                retryText = stringResource(R.string.common_tryAgain),
                onRetry = onSubmit
            )
        }
        val submitDescription = stringResource(
            R.string.downloads_optionsSubmitDescription,
            displayTitle
        )
        MarinerPrimaryButton(
            text = stringResource(R.string.downloads_optionsSubmit),
            onClick = onSubmit,
            enabled = !state.isSubmitting,
            loading = state.isSubmitting,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = submitDescription }
        )
    }
}
