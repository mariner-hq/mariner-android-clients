package blue.mariner.mariner.downloads

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.discovery.BreadthArtworkPlaceholder

@Composable
internal fun DownloadItemCard(
    item: DownloadItemUi,
    busy: Boolean,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onDelete: () -> Unit,
    onPlayLocal: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(MarinerRadius.medium),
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
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
                verticalAlignment = Alignment.Top
            ) {
                BreadthArtworkPlaceholder(
                    hasArtwork = !item.posterPath.isNullOrBlank(),
                    artworkPath = item.posterPath,
                    modifier = Modifier.size(
                        width = MarinerSpacing.minTouchTarget,
                        height = MarinerSpacing.minTouchTarget * 1.5f
                    )
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MarinerPalette.OnSurface
                    )
                    Text(
                        text = item.statusLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = statusColor(item.status)
                    )
                    DownloadProgressBar(item)
                    item.metadata.forEach { line ->
                        Text(
                            text = line,
                            style = MaterialTheme.typography.bodySmall,
                            color = MarinerPalette.OnSurfaceVariant
                        )
                    }
                    item.errorLabel?.let { message ->
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MarinerPalette.Error,
                            modifier = Modifier.semantics {
                                liveRegion = LiveRegionMode.Polite
                            }
                        )
                    }
                    if (busy) {
                        Text(
                            text = stringResource(R.string.downloads_busy),
                            style = MaterialTheme.typography.labelMedium,
                            color = MarinerPalette.PortLight,
                            modifier = Modifier.semantics {
                                liveRegion = LiveRegionMode.Polite
                            }
                        )
                    }
                }
            }
            DownloadActions(
                item = item,
                busy = busy,
                onCancel = onCancel,
                onRetry = onRetry,
                onDelete = onDelete,
                onPlayLocal = onPlayLocal
            )
        }
    }
}

@Composable
private fun DownloadProgressBar(item: DownloadItemUi) {
    val progress = item.progress
    val label = item.progressAccessibleLabel
    if (progress != null) {
        val description =
            label ?: stringResource(R.string.downloads_progressIndeterminateAccessibility)
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(MarinerSpacing.xs)
                .semantics { contentDescription = description },
            color = MarinerPalette.PortLight,
            trackColor = MarinerPalette.SurfaceContainerHigh
        )
    } else if (item.showIndeterminateProgress) {
        val description = stringResource(R.string.downloads_progressIndeterminateAccessibility)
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

@Composable
private fun DownloadActions(
    item: DownloadItemUi,
    busy: Boolean,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onDelete: () -> Unit,
    onPlayLocal: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
    ) {
        if (item.canPlayLocal) {
            val description = stringResource(R.string.downloads_actionPlayDescription, item.title)
            MarinerPrimaryButton(
                text = stringResource(R.string.downloads_actionPlay),
                onClick = onPlayLocal,
                enabled = !busy,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = description }
            )
        }
        if (item.canCancel) {
            val local = item.cancelAction == DownloadCancelAction.LocalTransfer
            val description = stringResource(
                if (local) {
                    R.string.downloads_actionCancelSaveDescription
                } else {
                    R.string.downloads_actionCancelDescription
                },
                item.title
            )
            MarinerSecondaryButton(
                text = stringResource(
                    if (local) {
                        R.string.downloads_actionCancelSave
                    } else {
                        R.string.downloads_actionCancel
                    }
                ),
                onClick = onCancel,
                enabled = !busy,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = description }
            )
        }
        if (item.canRetry) {
            val local = item.retryAction == DownloadRetryAction.LocalTransfer
            val description = stringResource(
                if (local) {
                    R.string.downloads_actionRetrySaveDescription
                } else {
                    R.string.downloads_actionRetryDescription
                },
                item.title
            )
            MarinerSecondaryButton(
                text = stringResource(
                    if (local) {
                        R.string.downloads_actionRetrySave
                    } else {
                        R.string.downloads_actionRetry
                    }
                ),
                onClick = onRetry,
                enabled = !busy,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = description }
            )
        }
        if (item.canDelete) {
            val description = stringResource(
                R.string.downloads_actionDeleteDescription,
                item.title
            )
            MarinerSecondaryButton(
                text = stringResource(R.string.downloads_actionDelete),
                onClick = onDelete,
                enabled = !busy,
                destructive = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = description }
            )
        }
    }
}

private fun statusColor(status: DownloadStatus): androidx.compose.ui.graphics.Color =
    when (status) {
        DownloadStatus.Ready -> MarinerPalette.PortLight
        DownloadStatus.Failed,
        DownloadStatus.Expired,
        DownloadStatus.Cancelled -> MarinerPalette.Error
        else -> MarinerPalette.OnSurfaceVariant
    }
