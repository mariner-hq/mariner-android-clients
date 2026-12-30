package blue.mariner.mariner.discovery

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing

/** Poster-shaped adaptive grid card with wrapped title and metadata below art. */
@Composable
internal fun BrowsePosterCard(
    entry: DiscoveryEntryUi,
    aspectRatio: Float,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val title = entryTitle(entry)
    val metadata = entryMetadata(entry)
    val openLabel = stringResource(R.string.browse_openDescription, title)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = MarinerSpacing.minTouchTarget)
            .testTag("browse-poster-card")
            .clickable(
                role = Role.Button,
                onClickLabel = openLabel,
                onClick = { openEntry(entry, onOpenItem, onOpenShow) }
            )
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
    ) {
        EntryArtwork(
            entry = entry,
            aspectRatio = aspectRatio,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MarinerPalette.TextFoam
        )
        metadata?.let { text ->
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.TextMuted
            )
        }
    }
}

/** Full-width accessibility card with bounded artwork beside wrapped copy. */
@Composable
internal fun BrowseAccessibleCard(
    entry: DiscoveryEntryUi,
    aspectRatio: Float,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val title = entryTitle(entry)
    val metadata = entryMetadata(entry)
    val openLabel = stringResource(R.string.browse_openDescription, title)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = MarinerSpacing.minTouchTarget)
            .testTag("browse-accessible-card")
            .clickable(
                role = Role.Button,
                onClickLabel = openLabel,
                onClick = { openEntry(entry, onOpenItem, onOpenShow) }
            )
            .semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
        verticalAlignment = Alignment.Top
    ) {
        EntryArtwork(
            entry = entry,
            aspectRatio = aspectRatio,
            modifier = Modifier.width(MarinerSpacing.minTouchTarget * 2.25f)
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(top = MarinerSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MarinerPalette.TextFoam
            )
            metadata?.let { text ->
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.TextMuted
                )
            }
        }
    }
}
