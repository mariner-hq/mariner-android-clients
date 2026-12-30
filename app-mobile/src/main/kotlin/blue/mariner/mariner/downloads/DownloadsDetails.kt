package blue.mariner.mariner.downloads

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSpacing

/**
 * Expandable details section for one download row. It exposes the complete
 * localized metadata list (including subtitle and device) without duplicating
 * row status controls, and keeps deletion as a quiet destructive action that
 * still routes through the explicit confirmation dialog.
 */
@Composable
internal fun DownloadDetailsPanel(
    item: DownloadItemUi,
    busy: Boolean,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val details = if (item.metadata.isNotEmpty()) item.metadata else item.rowDetails
    val heading = stringResource(R.string.downloads_detailsTitle)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("download-details-panel"),
        shape = RoundedCornerShape(MarinerRadius.medium),
        color = MarinerPalette.SurfaceContainerLow
    ) {
        Column(
            modifier = Modifier.padding(MarinerSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            Text(
                text = heading,
                style = MaterialTheme.typography.titleMedium,
                color = MarinerPalette.TextFoam,
                modifier = Modifier.semantics { heading() }
            )
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val minimum = MarinerSpacing.minTouchTarget * 7 * LocalDensity.current.fontScale
                val columns = if (maxWidth >= minimum) 2 else 1
                Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)) {
                    details.chunked(columns).forEach { facts ->
                        Row(horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)) {
                            facts.forEach { line ->
                                Text(
                                    text = line,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MarinerPalette.OnSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
            if (item.canDelete) {
                val deleteLabel = if (item.title.isBlank()) {
                    stringResource(R.string.downloads_actionDelete)
                } else {
                    stringResource(R.string.downloads_actionDeleteDescription, item.title)
                }
                DownloadActionButton(
                    text = deleteLabel,
                    icon = MarinerIcon.Delete,
                    onClick = onDelete,
                    description = deleteLabel,
                    tone = DownloadActionTone.Destructive,
                    enabled = !busy,
                    modifier = Modifier.padding(top = MarinerSpacing.xs)
                )
            }
        }
    }
}
