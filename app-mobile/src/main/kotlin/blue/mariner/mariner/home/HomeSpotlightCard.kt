package blue.mariner.mariner.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerRemoteImage
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import kotlin.math.roundToInt

/** Immersive backdrop hero that promotes the lead card from the `/home` feed. */
@Composable
internal fun HomeSpotlightCard(
    spotlight: HomeSpotlight,
    viewportWidth: Dp,
    viewportHeight: Dp,
    refreshEnabled: Boolean,
    onRefresh: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    onPlay: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val card = spotlight.card
    val artPath = card.backdropPath ?: card.posterPath
    val rendition = if (card.backdropPath != null) {
        MarinerImageRendition.Backdrop
    } else {
        MarinerImageRendition.Card
    }
    val density = LocalDensity.current
    val screenPadding = HomeLayoutMetrics.horizontalPadding(viewportWidth)
    val stackActions = density.fontScale >= 1.5f
    var contentHeight by remember { mutableStateOf(0.dp) }
    val detailsAction: (() -> Unit)? = when (card.destination) {
        HomeCardDestination.Item -> ({ onOpenItem(card.id) })
        HomeCardDestination.Show -> ({ onOpenShow(card.id) })
        null -> null
    }
    val separator = stringResource(R.string.common_listSeparator)
    val sourceLabel = when (spotlight.source) {
        HomeSpotlightSource.ContinueWatching -> stringResource(R.string.home_continueWatching)
        HomeSpotlightSource.UpNext -> stringResource(R.string.home_upNext)
        HomeSpotlightSource.Featured -> stringResource(R.string.home_featured)
    }
    val metadata = spotlightMetadata(card, separator)
    val overview = card.overview?.trim()?.takeIf { card.progress == null && it.isNotEmpty() }
    val progress = card.progress?.coerceIn(0f, 1f)
    val artHeight = HomeLayoutMetrics.heroArtHeight(
        viewportWidth = viewportWidth,
        viewportHeight = viewportHeight,
        contentHeight = contentHeight
    )
    val overlap = HomeLayoutMetrics.heroOverlap(artHeight, viewportHeight)
    val verticalSpacing = HomeLayoutMetrics.heroVerticalSpacing(viewportHeight)
    val bottomPadding = HomeLayoutMetrics.heroBottomPadding(viewportHeight)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(MarinerPalette.Background)
            .testTag("home-spotlight")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(artHeight)
                .testTag("home-spotlight-backdrop")
        ) {
            MarinerRemoteImage(
                path = artPath,
                contentDescription = null,
                rendition = rendition,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0f to MarinerPalette.OverlayScrim,
                                0.34f to MarinerPalette.OverlayScrim.copy(alpha = 0.52f),
                                0.74f to MarinerPalette.Background.copy(alpha = 0.88f),
                                1f to MarinerPalette.Background
                            )
                        )
                    )
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = MarinerSpacing.maxContentWidth)
                .fillMaxWidth()
        ) {
            HomeMasthead(
                refreshEnabled = refreshEnabled,
                onRefresh = onRefresh,
                overMedia = true
            )
        }
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = MarinerSpacing.maxContentWidth)
                .fillMaxWidth()
                .padding(
                    start = screenPadding,
                    end = screenPadding,
                    top = artHeight - overlap,
                    bottom = bottomPadding
                )
                .testTag("home-spotlight-content")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { size ->
                        contentHeight = with(density) { size.height.toDp() }
                    },
                verticalArrangement = Arrangement.spacedBy(verticalSpacing)
            ) {
                Text(
                    text = sourceLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = MarinerPalette.Accent
                )
                Text(
                    text = card.title,
                    style = MaterialTheme.typography.headlineLarge,
                    color = MarinerPalette.TextFoam,
                    modifier = Modifier
                        .testTag("home-spotlight-title")
                        .then(
                            if (detailsAction != null) {
                                Modifier.clickable(role = Role.Button, onClick = detailsAction)
                            } else {
                                Modifier
                            }
                        )
                        .semantics { heading() }
                )
                if (metadata.isNotEmpty()) {
                    Text(
                        text = metadata,
                        style = MaterialTheme.typography.titleMedium,
                        color = MarinerPalette.OnSurfaceVariant
                    )
                }
                if (overview != null) {
                    Text(
                        text = overview,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MarinerPalette.TextMuted
                    )
                }
                if (progress != null) {
                    SpotlightProgress(
                        progress = progress,
                        remainingMinutes = homeRemainingMinutes(card)
                    )
                }
                SpotlightActions(
                    card = card,
                    usesResumeAction = spotlight.usesResumeAction,
                    detailsAction = detailsAction,
                    stacked = stackActions,
                    onPlay = onPlay
                )
            }
        }
    }
}

@Composable
private fun spotlightMetadata(card: HomeCard, separator: String): String {
    val context = homeCardMetadata(card)
    return listOfNotNull(card.subtitle, context)
        .distinct()
        .joinToString(separator)
}

@Composable
private fun SpotlightProgress(progress: Float, remainingMinutes: Int?) {
    val percentageLabel = stringResource(
        R.string.home_progressPercentage,
        (progress * 100f).roundToInt()
    )
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
    ) {
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(MarinerSpacing.xs)
                .semantics { contentDescription = percentageLabel },
            color = MarinerPalette.PortLight,
            trackColor = MarinerPalette.SurfaceContainerHigh
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            Text(
                text = percentageLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MarinerPalette.PortLight,
                modifier = Modifier.weight(1f)
            )
            remainingMinutes?.let { minutes ->
                Text(
                    text = stringResource(R.string.home_minutesLeft, minutes),
                    style = MaterialTheme.typography.labelMedium,
                    color = MarinerPalette.OnSurfaceVariant,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun SpotlightActions(
    card: HomeCard,
    usesResumeAction: Boolean,
    detailsAction: (() -> Unit)?,
    stacked: Boolean,
    onPlay: (String, String) -> Unit
) {
    if (detailsAction == null && !card.isPlayable) return
    val detailsLabel = stringResource(R.string.detail_details)
    val detailsDescription = listOf(detailsLabel, card.title)
        .joinToString(stringResource(R.string.common_listSeparator))
    val playLabel = if (usesResumeAction) {
        stringResource(R.string.home_resume)
    } else {
        stringResource(R.string.playback_play)
    }
    val playDescription = if (usesResumeAction) {
        stringResource(R.string.home_resumeItem, card.title)
    } else {
        stringResource(R.string.playback_playItem, card.title)
    }
    if (stacked) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            if (card.isPlayable) {
                MarinerPrimaryButton(
                    text = playLabel,
                    onClick = { onPlay(card.id, card.title) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("home-spotlight-play")
                        .semantics { contentDescription = playDescription }
                )
            }
            if (detailsAction != null) {
                DetailsAction(
                    label = detailsLabel,
                    description = detailsDescription,
                    primary = !card.isPlayable,
                    onClick = detailsAction,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            if (card.isPlayable) {
                MarinerPrimaryButton(
                    text = playLabel,
                    onClick = { onPlay(card.id, card.title) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("home-spotlight-play")
                        .semantics { contentDescription = playDescription }
                )
            }
            if (detailsAction != null) {
                DetailsAction(
                    label = detailsLabel,
                    description = detailsDescription,
                    primary = !card.isPlayable,
                    onClick = detailsAction,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun DetailsAction(
    label: String,
    description: String,
    primary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val actionModifier = modifier
        .testTag("home-spotlight-details")
        .semantics { contentDescription = description }
    if (primary) {
        MarinerPrimaryButton(
            text = label,
            onClick = onClick,
            modifier = actionModifier
        )
    } else {
        MarinerSecondaryButton(
            text = label,
            onClick = onClick,
            modifier = actionModifier
        )
    }
}
