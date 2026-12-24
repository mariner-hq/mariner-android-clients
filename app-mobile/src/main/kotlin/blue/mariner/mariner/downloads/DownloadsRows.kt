package blue.mariner.mariner.downloads

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerIconGlyph
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.PortLightMark
import kotlin.math.roundToInt

/**
 * Compact, unboxed offline library row. A refined Port Light tile anchors a
 * bold title, concise quality/size/expiry summary, one purposeful status
 * indicator, slim progress and quiet actions. No remote artwork is requested.
 */
@Composable
internal fun DownloadItemCard(
    item: DownloadItemUi,
    busy: Boolean,
    compactHeight: Boolean,
    accessible: Boolean,
    expanded: Boolean,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onDelete: () -> Unit,
    onDetails: () -> Unit,
    onPlayLocal: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tileWidth = DownloadsLayoutMetrics.tileWidth(compactHeight, accessible)
    val tileHeight = DownloadsLayoutMetrics.tileHeight(tileWidth)
    val progressLabel = item.progress?.let { fraction ->
        val percent = (fraction.coerceIn(0f, 1f) * 100f).roundToInt()
        stringResource(R.string.downloads_progressPercent, percent)
    }
    val summaryText = item.summary.joinToString(
        stringResource(R.string.downloads_detailsSeparator)
    )
    val titleStyle = if (compactHeight) {
        MaterialTheme.typography.titleMedium
    } else {
        MaterialTheme.typography.titleLarge
    }.copy(fontWeight = FontWeight.Bold)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("download-item-card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(
                if (compactHeight) MarinerSpacing.sm else MarinerSpacing.md
            ),
            verticalAlignment = Alignment.Top
        ) {
            DownloadArtworkTile(
                width = tileWidth,
                height = tileHeight
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(
                    if (compactHeight) MarinerSpacing.xs else MarinerSpacing.sm
                )
            ) {
                Text(
                    text = item.title,
                    style = titleStyle,
                    color = MarinerPalette.TextFoam
                )
                if (summaryText.isNotEmpty()) {
                    Text(
                        text = summaryText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MarinerPalette.TextMuted
                    )
                }
                DownloadStatusLine(item)
                item.waitingLabel?.takeIf { it.isNotBlank() }?.let { message ->
                    DownloadWaitingNotice(message)
                }
                item.errorLabel?.takeIf { it.isNotBlank() }?.let { message ->
                    DownloadErrorNotice(message)
                }
                DownloadProgress(item = item, progressLabel = progressLabel)
                if (busy) {
                    DownloadBusyIndicator()
                }
                DownloadActions(
                    item = item,
                    busy = busy,
                    expanded = expanded,
                    onCancel = onCancel,
                    onRetry = onRetry,
                    onDetails = onDetails,
                    onPlayLocal = onPlayLocal,
                    modifier = Modifier.padding(
                        top = if (compactHeight) MarinerSpacing.xs else MarinerSpacing.sm
                    )
                )
            }
        }
        if (expanded) {
            DownloadDetailsPanel(
                item = item,
                busy = busy,
                onDelete = onDelete,
                modifier = Modifier.padding(top = MarinerSpacing.sm)
            )
        }
    }
}

@Composable
private fun DownloadArtworkTile(
    width: androidx.compose.ui.unit.Dp,
    height: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier
) {
    val description = stringResource(R.string.home_noPosterDescription)
    Surface(
        modifier = modifier
            .size(width = width, height = height)
            .testTag("download-artwork-tile"),
        shape = RoundedCornerShape(MarinerRadius.medium),
        color = MarinerPalette.SurfaceContainerLow,
        border = BorderStroke(
            width = MarinerSpacing.xs / 2f,
            color = MarinerPalette.OutlineVariant.copy(alpha = 0.32f)
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        listOf(
                            MarinerPalette.MaritimeInner,
                            MarinerPalette.SurfaceContainerLowest
                        )
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            PortLightMark(
                modifier = Modifier
                    .size(width * 0.62f)
                    .alpha(0.74f),
                contentDescription = description
            )
        }
    }
}

@Composable
private fun DownloadStatusLine(item: DownloadItemUi, modifier: Modifier = Modifier) {
    val tint = downloadStatusColor(item.status)
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.xs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MarinerIconGlyph(
            icon = downloadStatusIcon(item.status),
            modifier = Modifier.size(MarinerSpacing.lg),
            tint = tint
        )
        Text(
            text = item.statusLabel,
            style = MaterialTheme.typography.labelLarge,
            color = tint
        )
    }
}

@Composable
private fun DownloadProgress(item: DownloadItemUi, progressLabel: String?) {
    val progress = item.progress
    val indeterminateDescription = stringResource(
        R.string.downloads_progressIndeterminateAccessibility
    )
    when {
        progress != null -> {
            val description = item.progressAccessibleLabel ?: indeterminateDescription
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .weight(1f)
                        .height(MarinerSpacing.xs)
                        .semantics { contentDescription = description },
                    color = MarinerPalette.PortLightForeground,
                    trackColor = MarinerPalette.SurfaceContainerHigh
                )
                progressLabel?.let { label ->
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MarinerPalette.OnSurfaceVariant
                    )
                }
            }
        }
        item.showIndeterminateProgress -> {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(MarinerSpacing.xs)
                    .semantics { contentDescription = indeterminateDescription },
                color = MarinerPalette.PortLightForeground,
                trackColor = MarinerPalette.SurfaceContainerHigh
            )
        }
    }
}

@Composable
private fun DownloadBusyIndicator(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(MarinerSpacing.lg),
            color = MarinerPalette.PortLightForeground,
            trackColor = MarinerPalette.SurfaceContainerHigh,
            strokeWidth = MarinerSpacing.xs / 2f
        )
        Text(
            text = stringResource(R.string.downloads_busy),
            style = MaterialTheme.typography.labelMedium,
            color = MarinerPalette.PortLightForeground,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
    }
}

@Composable
private fun DownloadWaitingNotice(message: String, modifier: Modifier = Modifier) {
    Text(
        text = message,
        style = MaterialTheme.typography.bodySmall,
        color = MarinerPalette.Warning,
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite }
    )
}

@Composable
private fun DownloadErrorNotice(message: String, modifier: Modifier = Modifier) {
    Text(
        text = message,
        style = MaterialTheme.typography.bodySmall,
        color = MarinerPalette.Error,
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite }
    )
}
