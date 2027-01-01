package blue.mariner.mariner.tv.discovery

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerRemoteImage
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvFocusableSurface
import blue.mariner.mariner.tv.components.TvWideArtwork

/** Focusable row for search destinations with optional artwork (preserved). */
@Composable
internal fun TvDetailDestinationRow(
    title: String,
    subtitle: String?,
    onClickLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showArtwork: Boolean = false,
    artworkPath: String? = null,
    artworkDescription: String? = null
) {
    TvFocusableSurface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        onClickLabel = onClickLabel
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = MarinerSpacing.minTouchTarget)
                .padding(horizontal = MarinerSpacing.md, vertical = MarinerSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            if (showArtwork) {
                Surface(
                    modifier = Modifier
                        .width(MarinerSpacing.minTouchTarget * 1.75f)
                        .aspectRatio(16f / 9f),
                    shape = RoundedCornerShape(MarinerRadius.small),
                    color = MarinerPalette.MaritimeInner,
                    border = BorderStroke(
                        MarinerSpacing.xs / 2,
                        MarinerPalette.OutlineVariant
                    )
                ) {
                    MarinerRemoteImage(
                        path = artworkPath,
                        contentDescription = artworkDescription,
                        rendition = MarinerImageRendition.Card,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
            ) {
                Text(
                    text = title,
                    style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                    color = MarinerPalette.OnSurface
                )
                subtitle?.let {
                    Text(
                        text = it,
                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                        color = MarinerPalette.OnSurfaceVariant
                    )
                }
            }
        }
    }
}

/** One artwork-led season row in the lazily composed TV show detail list. */
@Composable
internal fun TvDetailSeasonRow(
    season: TvSeasonUi,
    onClick: () -> Unit,
    onClickLabel: String,
    metrics: TvDetailLayoutMetrics,
    modifier: Modifier = Modifier
) {
    val cleanPoster = season.posterPath?.trim()?.takeIf(String::isNotEmpty)
    val cleanBackdrop = season.backdropPath?.trim()?.takeIf(String::isNotEmpty)
    val artworkPath = cleanPoster ?: cleanBackdrop
    val rendition = if (cleanPoster == null && cleanBackdrop != null) {
        MarinerImageRendition.Backdrop
    } else {
        MarinerImageRendition.Card
    }
    TvFocusableSurface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        onClickLabel = onClickLabel,
        containerColor = MarinerPalette.Background,
        shape = RoundedCornerShape(MarinerRadius.medium),
        idleBorder = null
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = MarinerSpacing.minTouchTarget)
                .padding(MarinerSpacing.sm)
                .testTag(TV_DETAIL_SEASON_ROW_TEST_TAG),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(metrics.posterGap)
        ) {
            Surface(
                modifier = Modifier
                    .width(metrics.seasonPosterWidth)
                    .height(metrics.seasonPosterHeight),
                shape = RoundedCornerShape(MarinerRadius.small),
                color = MarinerPalette.MaritimeInner
            ) {
                MarinerRemoteImage(
                    path = artworkPath,
                    contentDescription = null,
                    rendition = rendition,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
            ) {
                Text(
                    text = season.title,
                    style = metrics.typography.rowTitle,
                    color = MarinerPalette.OnSurface
                )
                season.subtitle?.trim()?.takeIf(String::isNotEmpty)?.let { subtitle ->
                    Text(
                        text = subtitle,
                        style = metrics.typography.heroMetadata,
                        color = MarinerPalette.OnSurfaceVariant
                    )
                }
                season.overview?.trim()?.takeIf(String::isNotEmpty)?.let { overview ->
                    Text(
                        text = overview,
                        style = metrics.typography.rowBody,
                        color = MarinerPalette.OnSurfaceVariant,
                        maxLines = if (metrics.isLargeText) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/** One artwork-led episode row in the lazily composed TV season detail list. */
@Composable
internal fun TvDetailEpisodeRow(
    episode: TvEpisodeUi,
    onClick: () -> Unit,
    onClickLabel: String,
    metrics: TvDetailLayoutMetrics,
    modifier: Modifier = Modifier
) {
    val cleanBackdrop = episode.backdropPath?.trim()?.takeIf(String::isNotEmpty)
    val rendition = if (cleanBackdrop != null) {
        MarinerImageRendition.Backdrop
    } else {
        MarinerImageRendition.Card
    }
    val missingLabel = stringResource(R.string.tvDetail_missingBadge)
    TvFocusableSurface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        onClickLabel = onClickLabel,
        containerColor = MarinerPalette.Background,
        shape = RoundedCornerShape(MarinerRadius.medium),
        idleBorder = null
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = MarinerSpacing.minTouchTarget)
                .padding(MarinerSpacing.sm)
                .testTag(TV_DETAIL_EPISODE_ROW_TEST_TAG),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(metrics.posterGap)
        ) {
            Surface(
                modifier = Modifier
                    .width(metrics.episodeArtworkWidth)
                    .aspectRatio(16f / 9f),
                shape = RoundedCornerShape(MarinerRadius.small),
                color = MarinerPalette.MaritimeInner
            ) {
                MarinerRemoteImage(
                    path = episode.artworkPath,
                    contentScale = TvWideArtwork,
                    contentDescription = null,
                    rendition = rendition,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
                ) {
                    episode.episodeNumber?.let { number ->
                        Text(
                            text = stringResource(R.string.tvDetail_episodeNumber, number),
                            style = metrics.typography.heroMetadata,
                            color = MarinerPalette.OnSurfaceVariant
                        )
                    }
                    if (episode.missing) {
                        Text(
                            text = missingLabel,
                            style = metrics.typography.chromeLabel,
                            color = MarinerPalette.Error
                        )
                    }
                }
                Text(
                    text = episode.title,
                    style = metrics.typography.rowTitle,
                    color = MarinerPalette.OnSurface
                )
                episode.subtitle?.trim()?.takeIf(String::isNotEmpty)?.let { overview ->
                    Text(
                        text = overview,
                        style = metrics.typography.rowBody,
                        color = MarinerPalette.OnSurfaceVariant,
                        maxLines = if (metrics.isLargeText) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

internal const val TV_DETAIL_SEASON_ROW_TEST_TAG = "tv-detail-season-row"
internal const val TV_DETAIL_EPISODE_ROW_TEST_TAG = "tv-detail-episode-row"
