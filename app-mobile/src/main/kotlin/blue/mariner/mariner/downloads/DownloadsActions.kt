package blue.mariner.mariner.downloads

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerIconGlyph
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSpacing

/** Visual weight for a Downloads action. */
internal enum class DownloadActionTone {
    Primary,
    Secondary,
    Destructive
}

/**
 * Compact icon-and-label action with a 48dp minimum target. Primary uses
 * the Port Light brand accent, secondary is quiet tonal fill and destructive
 * stays a plain error-tinted action without a heavy outline.
 */
@Composable
internal fun DownloadActionButton(
    text: String,
    icon: MarinerIcon?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    tone: DownloadActionTone = DownloadActionTone.Secondary,
    enabled: Boolean = true
) {
    val containerColor = when {
        !enabled -> MarinerPalette.SurfaceContainerLow
        tone == DownloadActionTone.Primary -> MarinerPalette.PortLightActionContainer
        tone == DownloadActionTone.Secondary -> MarinerPalette.SurfaceContainer
        else -> Color.Transparent
    }
    val contentColor = when {
        !enabled -> MarinerPalette.TextMuted
        tone == DownloadActionTone.Primary -> MarinerPalette.PortLightActionContent
        tone == DownloadActionTone.Destructive -> MarinerPalette.Error
        else -> MarinerPalette.TextFoam
    }
    val shape = RoundedCornerShape(MarinerRadius.medium)
    val label = description
    Box(
        modifier = modifier
            .heightIn(min = MarinerSpacing.minTouchTarget)
            .clip(shape)
            .background(containerColor, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {
                if (label != null) contentDescription = label
            }
            .padding(
                horizontal = if (tone == DownloadActionTone.Primary) {
                    MarinerSpacing.lg
                } else {
                    MarinerSpacing.md
                },
                vertical = MarinerSpacing.xs
            ),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
        ) {
            if (icon != null) {
                MarinerIconGlyph(
                    icon = icon,
                    modifier = Modifier.size(MarinerSpacing.lg),
                    tint = contentColor
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.titleMedium,
                color = contentColor
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DownloadActions(
    item: DownloadItemUi,
    busy: Boolean,
    expanded: Boolean,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onDetails: () -> Unit,
    onPlayLocal: () -> Unit,
    modifier: Modifier = Modifier
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        if (item.canPlayLocal) {
            DownloadActionButton(
                text = stringResource(R.string.downloads_actionPlay),
                icon = MarinerIcon.Play,
                onClick = onPlayLocal,
                description = stringResource(
                    R.string.downloads_actionPlayDescription,
                    item.title
                ),
                tone = DownloadActionTone.Primary,
                modifier = Modifier.widthIn(min = MarinerSpacing.minTouchTarget * 2.5f),
                enabled = !busy
            )
        }
        if (item.canCancel) {
            val local = item.cancelAction == DownloadCancelAction.LocalTransfer
            DownloadActionButton(
                text = stringResource(
                    if (local) {
                        R.string.downloads_actionCancelSave
                    } else {
                        R.string.downloads_actionCancel
                    }
                ),
                icon = MarinerIcon.Close,
                onClick = onCancel,
                description = stringResource(
                    if (local) {
                        R.string.downloads_actionCancelSaveDescription
                    } else {
                        R.string.downloads_actionCancelDescription
                    },
                    item.title
                ),
                tone = DownloadActionTone.Secondary,
                enabled = !busy
            )
        }
        if (item.canRetry) {
            val local = item.retryAction == DownloadRetryAction.LocalTransfer
            DownloadActionButton(
                text = stringResource(
                    if (local) {
                        R.string.downloads_actionRetrySave
                    } else {
                        R.string.downloads_actionRetry
                    }
                ),
                icon = MarinerIcon.Retry,
                onClick = onRetry,
                description = stringResource(
                    if (local) {
                        R.string.downloads_actionRetrySaveDescription
                    } else {
                        R.string.downloads_actionRetryDescription
                    },
                    item.title
                ),
                tone = DownloadActionTone.Secondary,
                enabled = !busy
            )
        }
        DownloadActionButton(
            text = stringResource(
                if (expanded) R.string.common_close else R.string.downloads_actionDetails
            ),
            icon = if (expanded) MarinerIcon.Close else null,
            onClick = onDetails,
            description = stringResource(
                if (expanded) {
                    R.string.downloads_actionHideDetailsDescription
                } else {
                    R.string.downloads_actionDetailsDescription
                },
                item.title
            ),
            tone = DownloadActionTone.Secondary
        )
    }
}

internal fun downloadStatusIcon(status: DownloadStatus): MarinerIcon = when (status) {
    DownloadStatus.Ready -> MarinerIcon.Check
    DownloadStatus.Queued,
    DownloadStatus.Waiting,
    DownloadStatus.Preparing -> MarinerIcon.Clock
    DownloadStatus.Downloading -> MarinerIcon.Downloads
    DownloadStatus.Failed,
    DownloadStatus.Expired -> MarinerIcon.Warning
    DownloadStatus.Cancelled,
    DownloadStatus.Deleting -> MarinerIcon.Close
}

internal fun downloadStatusColor(status: DownloadStatus): Color = when (status) {
    DownloadStatus.Ready -> MarinerPalette.PortLightForeground
    DownloadStatus.Waiting -> MarinerPalette.Warning
    DownloadStatus.Failed,
    DownloadStatus.Expired,
    DownloadStatus.Cancelled -> MarinerPalette.Error
    DownloadStatus.Queued,
    DownloadStatus.Preparing,
    DownloadStatus.Downloading -> MarinerPalette.TextFoam
    DownloadStatus.Deleting -> MarinerPalette.OnSurfaceVariant
}
