package blue.mariner.mariner.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerRemoteImage
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.playbackMediaColors
import kotlin.math.roundToInt

private const val THUMBNAIL_SCRIM_ALPHA = 0.74f
private const val THUMBNAIL_TRACK_ALPHA = 0.4f

@Composable
internal fun HomeRecentlyAddedRow(
    row: HomeLibraryRowUi,
    posterWidth: Dp,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)) {
        Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)) {
            Text(
                text = row.title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MarinerPalette.TextFoam
            )
            if (!row.title.trim().equals(row.typeLabel, ignoreCase = true)) {
                Text(
                    text = row.typeLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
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
    onOpenShow: (String) -> Unit,
    onPlay: (String, String) -> Unit
) {
    val noPosterDescription = stringResource(R.string.home_noPosterDescription)
    val artworkDescription = if (card.hasArtwork) null else noPosterDescription
    val metadata = homeWideCardMetadata(card)
    val handleClick = cardClick(card, onOpenItem, onOpenShow)
    val shape = RoundedCornerShape(MarinerRadius.medium)
    val playDescription = if (card.hasResumeProgress) {
        stringResource(R.string.home_resumeItem, card.title)
    } else {
        stringResource(R.string.playback_playItem, card.title)
    }
    Box(
        modifier = Modifier
            .width(width)
            .testTag("home-wide-card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (handleClick != null) {
                        Modifier
                            .clickable(role = Role.Button, onClick = handleClick)
                            .semantics(mergeDescendants = true) {}
                    } else {
                        Modifier
                    }
                ),
            verticalArrangement = Arrangement.spacedBy(HomeLayoutMetrics.cardTextSpacing)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(shape)
                    .background(MarinerPalette.MaritimeInner)
            ) {
                HomeArtwork(
                    path = card.backdropPath ?: card.posterPath,
                    contentDescription = artworkDescription,
                    rendition = if (card.backdropPath != null) {
                        MarinerImageRendition.Backdrop
                    } else {
                        MarinerImageRendition.Card
                    },
                    modifier = Modifier.fillMaxSize()
                )
                card.progress?.let { progress ->
                    HomeArtworkProgress(
                        progress = progress,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                    )
                }
            }
            Text(
                text = card.title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.SemiBold
                ),
                color = MarinerPalette.TextFoam
            )
            metadata?.let { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
        }
        if (card.isPlayable) {
            val media = playbackMediaColors()
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(MarinerSpacing.minTouchTarget)
                    .testTag("home-wide-card-play")
                    .clickable(role = Role.Button) {
                        onPlay(card.id, card.title)
                    }
                    .semantics { contentDescription = playDescription },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(MarinerSpacing.xxl + MarinerSpacing.sm)
                        .clip(CircleShape)
                        .background(media.scrim.copy(alpha = 0.78f)),
                    contentAlignment = Alignment.Center
                ) {
                    HomePlayIcon(tint = media.content)
                }
            }
        }
    }
}

@Composable
private fun homeWideCardMetadata(card: HomeCard): String? {
    val separator = stringResource(R.string.common_listSeparator)
    val contextLabel = homeCardMetadata(card)
    val remaining = homeRemainingMinutes(card)?.let { minutes ->
        stringResource(R.string.home_minutesLeft, minutes)
    }
    return distinctCaptions(card.title, card.subtitle, contextLabel, remaining)
        .joinToString(separator)
        .takeIf(String::isNotEmpty)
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
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(if (usePortrait) 2f / 3f else 16f / 9f)
                .clip(shape)
                .background(MarinerPalette.MaritimeInner)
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
                modifier = Modifier.fillMaxSize()
            )
            card.progress?.let { progress ->
                HomeArtworkProgress(
                    progress = progress,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                )
            }
        }
        HomeCardCaptions(
            title = card.title,
            subtitle = card.subtitle,
            metadata = metadata
        )
    }
}

@Composable
private fun HomeCardCaptions(title: String, subtitle: String?, metadata: String?) {
    Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs / 2f)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MarinerPalette.TextFoam
        )
        distinctCaptions(title, subtitle, metadata).forEach { label ->
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.OnSurfaceVariant
            )
        }
    }
}

internal fun distinctCaptions(title: String, vararg labels: String?): List<String> =
    labels.mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }
        .filterNot { it.equals(title.trim(), ignoreCase = true) }
        .distinctBy { it.lowercase() }

@Composable
private fun HomeArtworkProgress(progress: Float, modifier: Modifier = Modifier) {
    val clamped = progress.coerceIn(0f, 1f)
    val label = stringResource(
        R.string.home_progressPercentage,
        (clamped * 100f).roundToInt()
    )
    Box(
        modifier = modifier
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        MarinerPalette.OverlayScrim.copy(alpha = THUMBNAIL_SCRIM_ALPHA)
                    )
                )
            )
            .padding(
                start = MarinerSpacing.sm,
                end = MarinerSpacing.sm,
                top = MarinerSpacing.lg,
                bottom = MarinerSpacing.sm
            )
    ) {
        HomeProgressLine(
            progress = clamped,
            contentDescription = label,
            modifier = Modifier.fillMaxWidth(),
            trackColor = MarinerPalette.OnMedia.copy(alpha = THUMBNAIL_TRACK_ALPHA),
            progressColor = MarinerPalette.PortLight
        )
    }
}

@Composable
private fun HomeArtwork(
    path: String?,
    contentDescription: String?,
    rendition: MarinerImageRendition,
    modifier: Modifier = Modifier
) {
    MarinerRemoteImage(
        path = path,
        contentDescription = contentDescription,
        rendition = rendition,
        modifier = modifier
    )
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
