package blue.mariner.mariner.downloads

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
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
        onSelectMode = viewModel::selectMode,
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
    onSelectMode: (DownloadMode) -> Unit,
    onSelectTier: (String) -> Unit,
    onSelectCodec: (String) -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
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
                onSelectMode = onSelectMode,
                onSelectTier = onSelectTier,
                onSelectCodec = onSelectCodec,
                onSubmit = onSubmit,
                modifier = Modifier
                    .widthIn(max = MarinerSpacing.maxContentWidth)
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
    onSelectMode: (DownloadMode) -> Unit,
    onSelectTier: (String) -> Unit,
    onSelectCodec: (String) -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val displayTitle = state.title.trim().ifEmpty { stringResource(R.string.detail_untitled) }
    BoxWithConstraints(modifier) {
        // Keep warnings and recovery messages in reading order with their action.
        val pinSubmit = options.mode == DownloadMode.Prepared &&
            options.hasPrepared &&
            state.existing == null &&
            state.queued == null &&
            !state.pendingPurge &&
            state.submitError == null &&
            LocalDensity.current.fontScale < 1.5f &&
            maxHeight >= MarinerSpacing.minTouchTarget * 6
        Column(Modifier.fillMaxSize()) {
            DownloadOptionsBody(
                state = state,
                options = options,
                displayTitle = displayTitle,
                onOpenDownloads = onOpenDownloads,
                onSelectMode = onSelectMode,
                onSelectTier = onSelectTier,
                onSelectCodec = onSelectCodec,
                onSubmit = onSubmit,
                pinSubmit = pinSubmit,
                modifier = Modifier.weight(1f).fillMaxWidth()
            )
            if (pinSubmit) {
                DownloadSubmit(
                    displayTitle = displayTitle,
                    original = false,
                    submitting = state.isSubmitting,
                    onSubmit = onSubmit,
                    modifier = Modifier.padding(
                        horizontal = MarinerSpacing.lg,
                        vertical = MarinerSpacing.sm
                    )
                )
            }
        }
    }
}

@Composable
private fun DownloadOptionsBody(
    state: DownloadOptionsUiState,
    options: DownloadOptionsContent,
    displayTitle: String,
    onOpenDownloads: () -> Unit,
    onSelectMode: (DownloadMode) -> Unit,
    onSelectTier: (String) -> Unit,
    onSelectCodec: (String) -> Unit,
    onSubmit: () -> Unit,
    pinSubmit: Boolean,
    modifier: Modifier
) {
    val scroll = rememberScrollState()
    Column(
        modifier = modifier
            .verticalScroll(scroll)
            .padding(horizontal = MarinerSpacing.lg, vertical = MarinerSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        val queued = state.queued
        val existing = state.existing
        if (state.submitError != null &&
            !state.pendingPurge &&
            queued == null &&
            !state.existingLocked &&
            options.available(options.mode, existing)
        ) {
            LaunchedEffect(state.submitError) { scroll.scrollTo(0) }
            MarinerInlineError(
                message = state.submitError,
                retryText = stringResource(R.string.common_tryAgain),
                onRetry = onSubmit
            )
        }
        Text(
            text = displayTitle,
            style = MaterialTheme.typography.headlineMedium,
            color = MarinerPalette.TextFoam,
            modifier = Modifier.semantics { heading() }
        )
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
                    if (options.originalDetails != null) {
                        Text(
                            text = stringResource(R.string.downloads_originalBlocked),
                            color = MarinerPalette.OnSurface
                        )
                        OpenDownloadsButton(onOpenDownloads)
                    }
                }
                if (options.hasChoices) {
                    DownloadOptionsForm(
                        state = state,
                        options = options,
                        displayTitle = displayTitle,
                        onSelectMode = onSelectMode,
                        onSelectTier = onSelectTier,
                        onSelectCodec = onSelectCodec,
                        pinSubmit = pinSubmit,
                        onSubmit = onSubmit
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
private fun DownloadModeSelector(
    state: DownloadOptionsUiState,
    options: DownloadOptionsContent,
    onSelectMode: (DownloadMode) -> Unit
) {
    val details = options.originalDetails ?: return
    val original = options.mode == DownloadMode.Original
    DownloadChoiceGroup {
        if (options.hasPrepared) {
            val prepared = stringResource(R.string.downloads_prepared)
            val note = stringResource(R.string.downloads_preparedNote)
            DownloadOptionRow(
                label = prepared,
                details = note,
                selected = !original,
                enabled = !state.isSubmitting,
                onClick = { onSelectMode(DownloadMode.Prepared) }
            )
        }
        val label = stringResource(R.string.downloads_original)
        DownloadOptionRow(
            label = label,
            details = details,
            selected = original,
            enabled = !state.isSubmitting &&
                options.available(DownloadMode.Original, state.existing),
            onClick = { onSelectMode(DownloadMode.Original) }
        )
    }
}

@Composable
private fun DownloadOptionsForm(
    state: DownloadOptionsUiState,
    options: DownloadOptionsContent,
    displayTitle: String,
    onSelectMode: (DownloadMode) -> Unit,
    onSelectTier: (String) -> Unit,
    onSelectCodec: (String) -> Unit,
    pinSubmit: Boolean,
    onSubmit: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        val original = options.mode == DownloadMode.Original
        DownloadModeSelector(state, options, onSelectMode)
        if (original) {
            Text(
                text = stringResource(R.string.downloads_originalNote),
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.OnSurfaceVariant
            )
        }
        if (!original && options.tiers.isNotEmpty()) {
            SectionHeading(stringResource(R.string.downloads_optionsTiers))
            DownloadChoiceGroup {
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
        }
        if (!original && options.codecs.isNotEmpty()) {
            SectionHeading(stringResource(R.string.downloads_optionsCodecs))
            DownloadChoiceGroup {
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
        }
        if (!options.available(options.mode, state.existing)) return@Column
        if (!pinSubmit && state.submitError == null) {
            DownloadSubmit(displayTitle, original, state.isSubmitting, onSubmit)
        }
    }
}

@Composable
private fun DownloadSubmit(
    displayTitle: String,
    original: Boolean,
    submitting: Boolean,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val submitDescription = stringResource(
        if (original) {
            R.string.downloads_saveOriginalDescription
        } else {
            R.string.downloads_optionsSubmitDescription
        },
        displayTitle
    )
    MarinerPrimaryButton(
        text = stringResource(
            if (original) R.string.downloads_saveOriginal else R.string.downloads_optionsSubmit
        ),
        onClick = onSubmit,
        enabled = !submitting,
        loading = submitting,
        useBrandAccent = true,
        modifier = modifier.fillMaxWidth().semantics { contentDescription = submitDescription }
    )
}
