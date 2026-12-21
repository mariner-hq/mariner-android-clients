package blue.mariner.mariner.downloads

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing

@Composable
internal fun SectionHeading(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleLarge,
        color = MarinerPalette.OnSurface,
        modifier = Modifier.semantics { heading() }
    )
}

@Composable
internal fun QueuedDownloadCard(item: DownloadItemUi, title: String, onOpenDownloads: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(MarinerRadius.medium),
        color = MarinerPalette.SurfaceContainerLow,
        border = BorderStroke(MarinerSpacing.xs / 2, MarinerPalette.PortLight)
    ) {
        Column(
            modifier = Modifier.padding(MarinerSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            Text(
                text = stringResource(R.string.downloads_optionsQueuedTitle),
                style = MaterialTheme.typography.titleMedium,
                color = MarinerPalette.PortLight,
                modifier = Modifier.semantics {
                    heading()
                    liveRegion = LiveRegionMode.Polite
                }
            )
            Text(
                text = stringResource(R.string.downloads_optionsQueuedMessage, title),
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.OnSurface
            )
            Text(
                text = item.statusLabel,
                style = MaterialTheme.typography.labelLarge,
                color = MarinerPalette.PortLight
            )
            OpenDownloadsButton(onOpenDownloads)
        }
    }
}

@Composable
internal fun ExistingDownloadCard(item: DownloadItemUi, onOpenDownloads: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(MarinerRadius.medium),
        color = MarinerPalette.SurfaceContainerLow,
        border = BorderStroke(MarinerSpacing.xs / 2, MarinerPalette.OutlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(MarinerSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            Text(
                text = stringResource(R.string.downloads_optionsExistingTitle),
                style = MaterialTheme.typography.titleMedium,
                color = MarinerPalette.OnSurface,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                text = stringResource(R.string.downloads_optionsExistingActive),
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.OnSurfaceVariant
            )
            Text(
                text = item.statusLabel,
                style = MaterialTheme.typography.labelLarge,
                color = MarinerPalette.PortLight
            )
            item.metadata.forEach { line ->
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodySmall,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
            OpenDownloadsButton(onOpenDownloads)
        }
    }
}

@Composable
internal fun ExistingInactiveCard(item: DownloadItemUi) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(MarinerRadius.medium),
        color = MarinerPalette.SurfaceContainerLow,
        border = BorderStroke(MarinerSpacing.xs / 2, MarinerPalette.OutlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(MarinerSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
        ) {
            Text(
                text = item.statusLabel,
                style = MaterialTheme.typography.labelLarge,
                color = MarinerPalette.Error
            )
            item.errorLabel?.let { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MarinerPalette.Error
                )
            }
        }
    }
}

@Composable
internal fun OpenDownloadsButton(onOpenDownloads: () -> Unit) {
    val description = stringResource(R.string.downloads_optionsOpenDownloadsDescription)
    MarinerSecondaryButton(
        text = stringResource(R.string.downloads_optionsOpenDownloads),
        onClick = onOpenDownloads,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = description }
    )
}

@Composable
internal fun OriginalInfoSection(original: DownloadOriginalUi) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
    ) {
        SectionHeading(stringResource(R.string.downloads_optionsOriginal))
        original.details.forEach { line ->
            Text(
                text = line,
                style = MaterialTheme.typography.bodySmall,
                color = MarinerPalette.OnSurfaceVariant
            )
        }
        Text(
            text = stringResource(R.string.downloads_optionsOriginalNote),
            style = MaterialTheme.typography.bodySmall,
            color = MarinerPalette.TextMuted
        )
    }
}

@Composable
internal fun DownloadOptionRow(
    label: String,
    details: String,
    selected: Boolean,
    enabled: Boolean,
    selectDescription: String,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(MarinerRadius.medium)
    val description = selectDescription
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MarinerSpacing.minTouchTarget)
            .clip(shape)
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onClick
            )
            .semantics { contentDescription = description },
        shape = shape,
        color = if (selected) {
            MarinerPalette.SurfaceContainerHigh
        } else {
            MarinerPalette.SurfaceContainerLow
        },
        border = BorderStroke(
            width = MarinerSpacing.xs / 2,
            color = if (selected) MarinerPalette.PortLight else MarinerPalette.OutlineVariant
        )
    ) {
        Row(
            modifier = Modifier.padding(MarinerSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            RadioButton(
                selected = selected,
                onClick = null,
                enabled = enabled,
                colors = RadioButtonDefaults.colors(
                    selectedColor = MarinerPalette.PortLight,
                    unselectedColor = MarinerPalette.Outline,
                    disabledSelectedColor = MarinerPalette.TextMuted,
                    disabledUnselectedColor = MarinerPalette.OutlineVariant
                )
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MarinerPalette.OnSurface
                )
                Text(
                    text = details,
                    style = MaterialTheme.typography.bodySmall,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
        }
    }
}
