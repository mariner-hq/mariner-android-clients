package blue.mariner.mariner.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerRemoteImage
import blue.mariner.mariner.core.design.MarinerSpacing
import kotlin.math.roundToInt

@Composable
internal fun HomeRecentlyAddedRow(
    row: HomeLibraryRowUi,
    posterWidth: Dp,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)) {
        Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)) {
            Text(
                text = row.title,
                style = MaterialTheme.typography.titleMedium,
                color = MarinerPalette.OnSurface
            )
            Text(
                text = row.typeLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MarinerPalette.PortLight
            )
        }
        val entryKeys = homeItemKeys("${row.libraryId}-entry", row.entries.map { it.id })
        LazyRow(horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)) {
            itemsIndexed(
                items = row.entries,
                key = { index, _ -> entryKeys[index] }
            ) { _, card ->
                HomePosterCard(
                    card = card,
                    width = posterWidth,
                    onOpenItem = onOpenItem,
                    onOpenShow = onOpenShow
                )
            }
        }
    }
}

@Composable
internal fun HomeWideCard(
    card: HomeCard,
    width: Dp,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit
) {
    val noPosterDescription = stringResource(R.string.home_noPosterDescription)
    val artworkDescription = if (card.hasArtwork) null else noPosterDescription
    val metadata = homeCardMetadata(card)
    val handleClick = cardClick(card, onOpenItem, onOpenShow)
    val shape = RoundedCornerShape(MarinerRadius.large)
    Column(
        modifier = Modifier
            .width(width)
            .testTag("home-wide-card")
            .then(if (handleClick != null) Modifier.cardClickable(handleClick) else Modifier),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        HomeArtwork(
            path = card.backdropPath ?: card.posterPath,
            contentDescription = artworkDescription,
            rendition = if (card.backdropPath != null) {
                MarinerImageRendition.Backdrop
            } else {
                MarinerImageRendition.Card
            },
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(shape)
        )
        Text(
            text = card.title,
            style = MaterialTheme.typography.titleMedium,
            color = MarinerPalette.OnSurface
        )
        card.subtitle?.let { subtitle ->
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MarinerPalette.OnSurfaceVariant
            )
        }
        metadata?.let { label ->
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MarinerPalette.OnSurfaceVariant
            )
        }
        card.progress?.let { progress ->
            HomeCardProgress(progress = progress)
        }
    }
}

@Composable
internal fun HomePosterCard(
    card: HomeCard,
    width: Dp = MarinerSpacing.minTouchTarget * 2.75f,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit
) {
    val noPosterDescription = stringResource(R.string.home_noPosterDescription)
    val artworkDescription = if (card.hasArtwork) null else noPosterDescription
    val metadata = homeCardMetadata(card)
    val handleClick = cardClick(card, onOpenItem, onOpenShow)
    val shape = RoundedCornerShape(MarinerRadius.medium)
    val usePortrait = card.posterPath != null || card.backdropPath == null
    Column(
        modifier = Modifier
            .width(width)
            .testTag("home-poster-card")
            .then(if (handleClick != null) Modifier.cardClickable(handleClick) else Modifier),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        HomeArtwork(
            path = if (usePortrait) {
                card.posterPath ?: card.backdropPath
            } else {
                card.backdropPath
            },
            contentDescription = artworkDescription,
            rendition = if (usePortrait) {
                MarinerImageRendition.Card
            } else {
                MarinerImageRendition.Backdrop
            },
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(if (usePortrait) 2f / 3f else 16f / 9f)
                .clip(shape)
        )
        Text(
            text = card.title,
            style = MaterialTheme.typography.titleMedium,
            color = MarinerPalette.OnSurface
        )
        card.subtitle?.let { subtitle ->
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MarinerPalette.OnSurfaceVariant
            )
        }
        metadata?.let { label ->
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MarinerPalette.OnSurfaceVariant
            )
        }
        card.progress?.let { progress ->
            HomeCardProgress(progress = progress)
        }
    }
}

@Composable
private fun HomeArtwork(
    path: String?,
    contentDescription: String?,
    rendition: MarinerImageRendition,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.background(MarinerPalette.MaritimeInner)) {
        MarinerRemoteImage(
            path = path,
            contentDescription = contentDescription,
            rendition = rendition,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun HomeCardProgress(progress: Float) {
    val clamped = progress.coerceIn(0f, 1f)
    val label = stringResource(
        R.string.home_progressPercentage,
        (clamped * 100f).roundToInt()
    )
    Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)) {
        LinearProgressIndicator(
            progress = { clamped },
            modifier = Modifier
                .fillMaxWidth()
                .height(MarinerSpacing.xs)
                .semantics { contentDescription = label },
            color = MarinerPalette.PortLight,
            trackColor = MarinerPalette.SurfaceContainerHigh
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MarinerPalette.PortLight
        )
    }
}

private fun cardClick(
    card: HomeCard,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit
): (() -> Unit)? = when (card.destination) {
    HomeCardDestination.Item -> ({ onOpenItem(card.id) })
    HomeCardDestination.Show -> ({ onOpenShow(card.id) })
    null -> null
}

private fun Modifier.cardClickable(onClick: () -> Unit): Modifier = this
    .clickable(role = Role.Button, onClick = onClick)
    .semantics(mergeDescendants = true) {}

@Composable
internal fun homeCardMetadata(card: HomeCard): String? {
    val seasonNumber = card.seasonNumber
    val episodeNumber = card.episodeNumber
    val episodeCount = card.episodeCount
    return when {
        seasonNumber != null && episodeNumber != null -> stringResource(
            R.string.home_seasonEpisode,
            seasonNumber,
            episodeNumber
        )
        episodeNumber != null -> stringResource(R.string.home_episode, episodeNumber)
        seasonNumber != null -> stringResource(R.string.home_season, seasonNumber)
        episodeCount != null -> stringResource(R.string.home_episodeCount, episodeCount)
        else -> null
    }
}

internal fun homeItemKeys(prefix: String, ids: List<String>): List<String> {
    val occurrences = HashMap<String, Int>()
    return ids.map { id ->
        val occurrence = occurrences.getOrDefault(id, 0)
        occurrences[id] = occurrence + 1
        "$prefix:$id:$occurrence"
    }
}
