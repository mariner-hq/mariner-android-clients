package blue.mariner.mariner.discovery

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerRemoteImage
import blue.mariner.mariner.core.design.MarinerSpacing
import kotlin.math.roundToInt

private val EpisodeArtworkWidth = MarinerSpacing.minTouchTarget * 3f
private val EpisodeCompactArtworkWidth = MarinerSpacing.minTouchTarget * 2f
private const val LARGE_TEXT_SCALE = 1.5f
private const val COMPACT_OVERVIEW_LINES = 1
private const val REGULAR_OVERVIEW_LINES = 3

/**
 * Artwork-led episode row used by season detail. Tapping the row opens the
 * verified episode detail route; no separate playback action is invented.
 * Artwork stacks above the copy at large text so labels keep full width.
 */
@Composable
internal fun DetailEpisodeRow(
    episode: EpisodeUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val largeText = LocalDensity.current.fontScale >= LARGE_TEXT_SCALE
    val compactRow = compact && !largeText
    val shape = RoundedCornerShape(MarinerRadius.medium)
    val cardModifier = modifier
        .fillMaxWidth()
        .heightIn(min = MarinerSpacing.minTouchTarget)
        .clip(shape)
        .clickable(role = Role.Button, onClick = onClick)
        .semantics(mergeDescendants = true) {}
        .padding(vertical = MarinerSpacing.xs)
        .testTag("season-detail-episode")
    Column(
        modifier = cardModifier,
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        if (largeText) {
            EpisodeArtwork(
                episode = episode,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
            )
            EpisodeCopy(episode, Modifier.fillMaxWidth())
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
                verticalAlignment = Alignment.CenterVertically
            ) {
                EpisodeArtwork(
                    episode = episode,
                    modifier = Modifier
                        .width(if (compactRow) EpisodeCompactArtworkWidth else EpisodeArtworkWidth)
                        .aspectRatio(16f / 9f)
                )
                EpisodeCopy(episode, Modifier.weight(1f))
            }
        }
        episode.subtitle?.trim()?.takeIf(String::isNotEmpty)?.let { overview ->
            Text(
                text = overview,
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.OnSurfaceVariant,
                maxLines = when {
                    largeText -> Int.MAX_VALUE
                    compactRow -> COMPACT_OVERVIEW_LINES
                    else -> REGULAR_OVERVIEW_LINES
                },
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun EpisodeArtwork(episode: EpisodeUi, modifier: Modifier = Modifier) {
    val backdrop = episode.backdropPath?.trim()?.takeIf(String::isNotEmpty)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(MarinerRadius.small))
            .background(MarinerPalette.MaritimeInner)
            .testTag("season-detail-episode-artwork")
    ) {
        MarinerRemoteImage(
            path = episode.artworkPath,
            contentDescription = null,
            rendition = if (backdrop != null) {
                MarinerImageRendition.Backdrop
            } else {
                MarinerImageRendition.Card
            },
            modifier = Modifier.fillMaxSize()
        )
        episode.watchProgress?.let { progress ->
            LinearProgressIndicator(
                progress = { progress },
                color = MarinerPalette.PortLight,
                trackColor = MarinerPalette.SurfaceContainerHigh,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(MarinerSpacing.xs)
                    .clearAndSetSemantics {}
            )
        }
    }
}

@Composable
private fun EpisodeCopy(episode: EpisodeUi, modifier: Modifier) {
    val separator = stringResource(R.string.common_listSeparator)
    val episodeLabel = episode.episodeNumber?.let {
        stringResource(R.string.detail_episodeNumber, it)
    }?.takeIf { it != episode.title }
    val watched = episode.watchProgress?.let {
        stringResource(R.string.home_progressPercentage, (it * 100).roundToInt())
    }
    val metadataLine = (episode.metadata + listOfNotNull(watched))
        .map(String::trim)
        .filter(String::isNotEmpty)
        .joinToString(separator)
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
    ) {
        episodeLabel?.let { label ->
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MarinerPalette.OnSurfaceVariant
            )
        }
        Text(
            text = episode.title,
            style = MaterialTheme.typography.titleLarge,
            color = MarinerPalette.OnSurface
        )
        if (metadataLine.isNotEmpty()) {
            Text(
                text = metadataLine,
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.OnSurfaceVariant
            )
        }
    }
}
