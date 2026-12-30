package blue.mariner.mariner.subtitles

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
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
import blue.mariner.mariner.core.design.MarinerSectionHeader
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTopBar
import blue.mariner.mariner.playback.PlaybackSubtitleCandidate

@Composable
fun SubtitleManagementRoute(
    itemId: String,
    title: String,
    onBack: () -> Unit,
    viewModel: SubtitleManagementViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(itemId, title) { viewModel.load(itemId, title) }
    SubtitleManagementScreen(
        state = state,
        onBack = onBack,
        onRetryTracks = viewModel::retryTracks,
        onSearch = viewModel::search,
        onPreview = viewModel::preview,
        onClosePreview = viewModel::closePreview,
        onDownload = viewModel::download,
        onRequestDelete = viewModel::requestDelete,
        onCancelDelete = viewModel::cancelDelete,
        onConfirmDelete = viewModel::confirmDelete
    )
}

@Composable
fun SubtitleManagementScreen(
    state: SubtitleManagementUiState,
    onBack: () -> Unit,
    onRetryTracks: () -> Unit,
    onSearch: () -> Unit,
    onPreview: (PlaybackSubtitleCandidate) -> Unit,
    onClosePreview: () -> Unit,
    onDownload: (PlaybackSubtitleCandidate) -> Unit,
    onRequestDelete: (SubtitleTrackUi) -> Unit,
    onCancelDelete: () -> Unit,
    onConfirmDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        MarinerTopBar(
            title = stringResource(R.string.subtitles_title),
            backContentDescription = stringResource(R.string.common_back),
            onBack = onBack
        )
        when (val tracks = state.tracks) {
            SubtitleTracksState.Loading -> SubtitleLoadingState(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is SubtitleTracksState.Error -> MarinerMessage(
                title = stringResource(R.string.subtitles_couldNotLoad),
                message = tracks.message,
                actionText = stringResource(R.string.common_tryAgain),
                onAction = onRetryTracks,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            is SubtitleTracksState.Loaded -> SubtitleLoadedContent(
                state = state,
                tracks = tracks.tracks,
                onSearch = onSearch,
                onPreview = onPreview,
                onClosePreview = onClosePreview,
                onDownload = onDownload,
                onRequestDelete = onRequestDelete,
                onCancelDelete = onCancelDelete,
                onConfirmDelete = onConfirmDelete,
                modifier = Modifier
                    .widthIn(max = MarinerSpacing.maxContentWidth)
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
}

@Composable
private fun SubtitleLoadingState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        MarinerLoading(
            contentDescription = stringResource(R.string.subtitles_loadingAccessibility)
        )
        Text(
            text = stringResource(R.string.subtitles_loading),
            style = MaterialTheme.typography.bodyLarge,
            color = MarinerPalette.OnSurfaceVariant
        )
    }
}

@Composable
private fun SubtitleLoadedContent(
    state: SubtitleManagementUiState,
    tracks: List<SubtitleTrackUi>,
    onSearch: () -> Unit,
    onPreview: (PlaybackSubtitleCandidate) -> Unit,
    onClosePreview: () -> Unit,
    onDownload: (PlaybackSubtitleCandidate) -> Unit,
    onRequestDelete: (SubtitleTrackUi) -> Unit,
    onCancelDelete: () -> Unit,
    onConfirmDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(MarinerSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.lg)
    ) {
        item(key = "tracks-header") {
            if (state.title.isNotBlank()) {
                Text(
                    text = state.title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MarinerPalette.OnSurface,
                    modifier = Modifier.padding(bottom = MarinerSpacing.lg).semantics { heading() }
                )
            }
            MarinerSectionHeader(title = stringResource(R.string.subtitles_serverTracksTitle))
        }
        if (tracks.isEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.subtitles_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
        } else {
            items(tracks, key = { "track:${it.id}" }) { track ->
                val pending = state.pendingDeleteTrack?.takeIf { it.id == track.id }
                ServerTrackRow(
                    track = track,
                    onRequestDelete = if (pending == null) onRequestDelete else null
                )
                if (pending != null) {
                    DeleteConfirmationCard(
                        track = pending,
                        isDeleting = state.deletingTrackId != null,
                        error = state.deleteError,
                        onCancel = onCancelDelete,
                        onConfirm = onConfirmDelete
                    )
                }
            }
        }
        item(key = "search-actions") {
            MarinerSectionHeader(title = stringResource(R.string.subtitles_searchTitle))
            SearchSection(
                state = state,
                onSearch = onSearch,
                onPreview = onPreview,
                onClosePreview = onClosePreview,
                onDownload = onDownload
            )
        }
    }
}

@Composable
private fun SearchSection(
    state: SubtitleManagementUiState,
    onSearch: () -> Unit,
    onPreview: (PlaybackSubtitleCandidate) -> Unit,
    onClosePreview: () -> Unit,
    onDownload: (PlaybackSubtitleCandidate) -> Unit
) {
    Column(
        modifier = Modifier.padding(top = MarinerSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        when (val search = state.search) {
            SubtitleSearchState.Idle -> {
                MarinerPrimaryButton(
                    text = stringResource(R.string.subtitles_searchAction),
                    onClick = onSearch,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            SubtitleSearchState.Loading -> {
                MarinerLoading(
                    contentDescription = stringResource(R.string.subtitles_searchLoading)
                )
                Text(
                    text = stringResource(R.string.subtitles_searchLoading),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
            is SubtitleSearchState.Error -> {
                MarinerInlineError(
                    message = search.message,
                    retryText = stringResource(R.string.subtitles_searchAgain),
                    onRetry = onSearch
                )
                Text(
                    text = stringResource(R.string.subtitles_searchFailed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.Error
                )
            }
            SubtitleSearchState.Empty -> {
                Text(
                    text = stringResource(R.string.subtitles_searchEmpty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.OnSurfaceVariant
                )
                MarinerSecondaryButton(
                    text = stringResource(R.string.subtitles_searchAgain),
                    onClick = onSearch
                )
            }
            is SubtitleSearchState.Loaded -> {
                MarinerSecondaryButton(
                    text = stringResource(R.string.subtitles_searchAgain),
                    onClick = onSearch
                )
            }
        }
        if (state.downloadSucceeded) {
            Text(
                text = stringResource(R.string.subtitles_downloadSuccess),
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.PortLightForeground,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
        state.downloadError?.let { error ->
            Column(
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
            ) {
                Text(
                    text = stringResource(R.string.subtitles_downloadFailed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.Error
                )
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
        }
        SearchResultsList(state, onPreview, onClosePreview, onDownload)
    }
}

@Composable
private fun SearchResultsList(
    state: SubtitleManagementUiState,
    onPreview: (PlaybackSubtitleCandidate) -> Unit,
    onClosePreview: () -> Unit,
    onDownload: (PlaybackSubtitleCandidate) -> Unit
) {
    val candidates = (state.search as? SubtitleSearchState.Loaded)?.candidates.orEmpty()
    val previewKey = when (val preview = state.preview) {
        SubtitlePreviewState.Closed -> null
        is SubtitlePreviewState.Loading -> preview.candidateKey
        is SubtitlePreviewState.Loaded -> preview.candidateKey
        is SubtitlePreviewState.Error -> preview.candidateKey
    }
    val previewIndex = candidates.indexOfFirst { it.key == previewKey }
    candidates.forEachIndexed { index, candidate ->
        val isDownloading = state.downloadingCandidateKey == candidate.key
        CandidateCard(
            candidate = candidate,
            isDownloading = isDownloading,
            actionsEnabled = state.downloadingCandidateKey == null &&
                state.deletingTrackId == null,
            onPreview = onPreview,
            onDownload = onDownload
        )
        if (index == previewIndex) {
            SubtitlePreviewPanel(state = state.preview, onClose = onClosePreview)
        }
    }
    if (previewIndex == -1 && previewKey != null) {
        SubtitlePreviewPanel(state = state.preview, onClose = onClosePreview)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DeleteConfirmationCard(
    track: SubtitleTrackUi,
    isDeleting: Boolean,
    error: String?,
    onCancel: () -> Unit,
    onConfirm: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(top = MarinerSpacing.sm),
        shape = RoundedCornerShape(MarinerRadius.medium),
        color = MarinerPalette.SurfaceContainer
    ) {
        Column(
            modifier = Modifier.padding(MarinerSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            Text(
                text = stringResource(R.string.subtitles_deleteConfirmTitle),
                style = MaterialTheme.typography.titleMedium,
                color = MarinerPalette.OnSurface,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                text = stringResource(R.string.subtitles_deleteConfirmMessage, track.label),
                style = MaterialTheme.typography.bodyLarge,
                color = MarinerPalette.OnSurfaceVariant
            )
            if (error != null) {
                Text(
                    text = stringResource(R.string.subtitles_deleteFailed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.Error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
            if (isDeleting) {
                Text(
                    text = stringResource(R.string.subtitles_deleteBusy),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
            val confirmDescription = stringResource(R.string.subtitles_deleteConfirmTitle)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                MarinerSecondaryButton(
                    text = stringResource(R.string.common_cancel),
                    onClick = onCancel,
                    enabled = !isDeleting
                )
                MarinerSecondaryButton(
                    text = if (isDeleting) {
                        stringResource(R.string.subtitles_deleteBusy)
                    } else {
                        stringResource(R.string.subtitles_delete)
                    },
                    onClick = onConfirm,
                    enabled = !isDeleting,
                    destructive = true,
                    modifier = Modifier.semantics { contentDescription = confirmDescription }
                )
            }
        }
    }
}
