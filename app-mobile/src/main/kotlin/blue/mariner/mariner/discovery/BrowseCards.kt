package blue.mariner.mariner.discovery

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerRemoteImage
import blue.mariner.mariner.core.design.MarinerSpacing

private val BrowseArtworkEdgeWidth = MarinerSpacing.xs / 4f

/** Artwork frame with the shared scoped remote loader and Port Light fallback. */
@Composable
internal fun BrowseArtwork(
    entry: DiscoveryEntryUi,
    aspectRatio: Float,
    modifier: Modifier = Modifier
) {
    val posterPath = entry.posterPath?.trim()?.takeIf(String::isNotEmpty)
    val backdropPath = entry.backdropPath?.trim()?.takeIf(String::isNotEmpty)
    val artworkPath = posterPath ?: backdropPath
    val rendition = if (posterPath != null) {
        MarinerImageRendition.Card
    } else {
        MarinerImageRendition.Backdrop
    }
    val artworkDescription = if (!entry.hasArtwork) {
        stringResource(R.string.home_noPosterDescription)
    } else {
        null
    }
    val shape = RoundedCornerShape(MarinerRadius.medium)
    Box(
        modifier = modifier
            .aspectRatio(aspectRatio)
            .clip(shape)
            .background(MarinerPalette.MaritimeInner)
            .border(
                BorderStroke(
                    width = BrowseArtworkEdgeWidth,
                    color = MarinerPalette.OnSurface.copy(alpha = 0.10f)
                ),
                shape
            )
            .testTag("browse-entry-artwork")
    ) {
        MarinerRemoteImage(
            path = artworkPath,
            contentDescription = artworkDescription,
            rendition = rendition,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun browseMetadata(entry: DiscoveryEntryUi): String? {
    val separator = stringResource(R.string.common_listSeparator)
    return listOfNotNull(entry.subtitle, entry.metadata)
        .mapNotNull { value -> value.trim().takeIf(String::isNotEmpty) }
        .distinct()
        .joinToString(separator)
        .takeIf(String::isNotEmpty)
}

@Composable
private fun browseEntryTitle(entry: DiscoveryEntryUi): String =
    entry.title.trim().takeIf(String::isNotEmpty) ?: stringResource(R.string.detail_untitled)

private fun openEntry(
    entry: DiscoveryEntryUi,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit
) {
    when (entry.kind) {
        DiscoveryEntryKind.Show -> onOpenShow(entry.id)
        DiscoveryEntryKind.Item -> onOpenItem(entry.id)
    }
}

/** Poster-shaped adaptive grid card with wrapped title and metadata below art. */
@Composable
internal fun BrowsePosterCard(
    entry: DiscoveryEntryUi,
    aspectRatio: Float,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val title = browseEntryTitle(entry)
    val metadata = browseMetadata(entry)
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
        BrowseArtwork(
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
                style = MaterialTheme.typography.bodySmall,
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
    val title = browseEntryTitle(entry)
    val metadata = browseMetadata(entry)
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
        BrowseArtwork(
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
                    style = MaterialTheme.typography.bodySmall,
                    color = MarinerPalette.TextMuted
                )
            }
        }
    }
}

/** Compact list row with portrait thumbnail and canvas captions. */
@Composable
internal fun BrowseListRow(
    entry: DiscoveryEntryUi,
    aspectRatio: Float,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val title = browseEntryTitle(entry)
    val metadata = browseMetadata(entry)
    val openLabel = stringResource(R.string.browse_openDescription, title)
    val shape = RoundedCornerShape(MarinerRadius.medium)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = MarinerSpacing.minTouchTarget)
            .testTag("browse-list-row")
            .clip(shape)
            .clickable(
                role = Role.Button,
                onClickLabel = openLabel,
                onClick = { openEntry(entry, onOpenItem, onOpenShow) }
            )
            .semantics(mergeDescendants = true) {}
            .padding(vertical = MarinerSpacing.sm),
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BrowseArtwork(
            entry = entry,
            aspectRatio = aspectRatio,
            modifier = Modifier.width(MarinerSpacing.minTouchTarget + MarinerSpacing.sm)
        )
        Column(
            modifier = Modifier.weight(1f),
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
                    style = MaterialTheme.typography.bodySmall,
                    color = MarinerPalette.TextMuted
                )
            }
        }
    }
}
