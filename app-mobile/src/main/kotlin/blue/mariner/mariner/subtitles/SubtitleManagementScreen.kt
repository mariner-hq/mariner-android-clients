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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
            .safeDrawingPadding()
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
        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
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
        item {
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
            items(tracks, key = { it.id }) { track ->
                ServerTrackCard(track = track, onRequestDelete = onRequestDelete)
            }
        }
        state.pendingDeleteTrack?.let { pending ->
            item(key = "delete-confirm") {
                DeleteConfirmationCard(
                    track = pending,
                    isDeleting = state.deletingTrackId != null,
                    error = state.deleteError,
                    onCancel = onCancelDelete,
                    onConfirm = onConfirmDelete
                )
            }
        }
        item(key = "search-header") {
            MarinerSectionHeader(title = stringResource(R.string.subtitles_searchTitle))
        }
        item(key = "search-actions") {
            SearchSection(
                state = state,
                onSearch = onSearch,
                onPreview = onPreview,
                onDownload = onDownload
            )
        }
        state.preview.let { preview ->
            if (preview !is SubtitlePreviewState.Closed) {
                item(key = "preview") {
                    SubtitlePreviewPanel(state = preview, onClose = onClosePreview)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchSection(
    state: SubtitleManagementUiState,
    onSearch: () -> Unit,
    onPreview: (PlaybackSubtitleCandidate) -> Unit,
    onDownload: (PlaybackSubtitleCandidate) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)) {
        when (val search = state.search) {
            SubtitleSearchState.Idle -> {
                MarinerPrimaryButton(
                    text = stringResource(R.string.subtitles_searchAction),
                    onClick = onSearch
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
                    style = MaterialTheme.typography.bodySmall,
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
                SearchResultsList(
                    state = state,
                    candidates = search.candidates,
                    onPreview = onPreview,
                    onDownload = onDownload
                )
            }
        }
        state.downloadSucceeded.let { succeeded ->
            if (succeeded) {
                Text(
                    text = stringResource(R.string.subtitles_downloadSuccess),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.PortLight,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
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
                    style = MaterialTheme.typography.bodySmall,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SearchResultsList(
    state: SubtitleManagementUiState,
    candidates: List<PlaybackSubtitleCandidate>,
    onPreview: (PlaybackSubtitleCandidate) -> Unit,
    onDownload: (PlaybackSubtitleCandidate) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)) {
        candidates.forEach { candidate ->
            val isDownloading = state.downloadingCandidateKey == candidate.key
            CandidateCard(
                candidate = candidate,
                isDownloading = isDownloading,
                actionsEnabled = state.downloadingCandidateKey == null &&
                    state.deletingTrackId == null,
                onPreview = onPreview,
                onDownload = onDownload,
                modifier = Modifier.semantics(mergeDescendants = false) {}
            )
        }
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
        modifier = Modifier.fillMaxWidth(),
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
                style = MaterialTheme.typography.bodyMedium,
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
                    style = MaterialTheme.typography.bodySmall,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
            if (isDeleting) {
                Text(
                    text = stringResource(R.string.subtitles_deleteBusy),
                    style = MaterialTheme.typography.bodySmall,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
            val confirmDescription = stringResource(R.string.subtitles_deleteConfirmTitle)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                MarinerPrimaryButton(
                    text = if (isDeleting) {
                        stringResource(R.string.subtitles_deleteBusy)
                    } else {
                        stringResource(R.string.subtitles_delete)
                    },
                    onClick = onConfirm,
                    enabled = !isDeleting,
                    loading = isDeleting,
                    modifier = Modifier.semantics { contentDescription = confirmDescription }
                )
                MarinerSecondaryButton(
                    text = stringResource(R.string.common_cancel),
                    onClick = onCancel,
                    enabled = !isDeleting
                )
            }
        }
    }
}
