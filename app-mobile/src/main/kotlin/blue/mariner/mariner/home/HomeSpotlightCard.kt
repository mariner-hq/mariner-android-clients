package blue.mariner.mariner.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.LocalMarinerThemeSnapshot
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRemoteImage
import blue.mariner.mariner.core.design.MarinerSpacing
import kotlin.math.roundToInt

private val SpotlightActionsMaxWidth: Dp = MarinerSpacing.minTouchTarget * 9.5f
private val EyebrowRuleWidth: Dp = MarinerSpacing.xl
private val EyebrowRuleHeight: Dp = MarinerSpacing.xs / 4
private val EyebrowGap: Dp = MarinerSpacing.sm + MarinerSpacing.xs / 2f
private const val EYEBROW_TRACKING_EM = 0.1125f
private const val AMBIENT_DARK_ALPHA = 0.34f
private const val AMBIENT_LIGHT_ALPHA = 0.16f
private const val AMBIENT_TAIL_ALPHA = 0.42f
internal const val DARK_SCRIM_TOP_ALPHA = 0.88f
internal const val LIGHT_SCRIM_TOP_ALPHA = 0.94f
private const val DARK_SCRIM_BASE_ALPHA = 0.58f
private const val LIGHT_SCRIM_BASE_ALPHA = 0.76f
private const val SCRIM_FADE_EXTENSION = 0.14f
private const val SCRIM_FADE_MAX = 0.48f
private const val FEATHER_START_ALPHA = 0.18f
private const val FEATHER_MID_ALPHA = 0.82f
private const val FEATHER_DEEP_ALPHA = 0.95f
private const val RULE_ALPHA = 0.6f
private const val OVERVIEW_LINE_LIMIT = 2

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
    modifier: Modifier = Modifier,
    imageLoader: MarinerImageLoader = MarinerImageLoader.Shared,
    topInset: Dp = 0.dp
) {
    val card = spotlight.card
    val artPath = card.backdropPath ?: card.posterPath
    val rendition = if (card.backdropPath != null) {
        MarinerImageRendition.Backdrop
    } else {
        MarinerImageRendition.Card
    }
    val density = LocalDensity.current
    val isLight = LocalMarinerThemeSnapshot.current.isLight
    val screenPadding = HomeLayoutMetrics.horizontalPadding(viewportWidth)
    val compactHeight = HomeLayoutMetrics.isCompactHeight(viewportHeight)
    val stackActions = density.fontScale >= 1.5f
    var contentHeight by remember { mutableStateOf(0.dp) }
    val ambient = rememberHomeAmbientTint(artPath, rendition, imageLoader)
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
    val titleStyle = spotlightTitleStyle(
        title = card.title,
        viewportWidth = viewportWidth,
        screenPadding = screenPadding,
        compactHeight = compactHeight
    )
    val eyebrowStyle = MaterialTheme.typography.labelMedium.copy(
        fontWeight = FontWeight.Bold,
        letterSpacing = EYEBROW_TRACKING_EM.em
    )
    val imageHeight = artHeight + topInset
    val scrimEnd = if (imageHeight > 0.dp) {
        ((topInset + MarinerSpacing.minTouchTarget + MarinerSpacing.lg) / imageHeight)
            .coerceIn(0.18f, 0.42f)
    } else {
        0.28f
    }
    val scrimClear = (scrimEnd + SCRIM_FADE_EXTENSION).coerceAtMost(SCRIM_FADE_MAX)
    val scrimColor = if (isLight) MarinerPalette.Background else MarinerPalette.OverlayScrim
    val scrimTopAlpha = if (isLight) LIGHT_SCRIM_TOP_ALPHA else DARK_SCRIM_TOP_ALPHA
    val scrimBaseAlpha = if (isLight) LIGHT_SCRIM_BASE_ALPHA else DARK_SCRIM_BASE_ALPHA
    val artOverlay = Brush.verticalGradient(
        colorStops = buildList {
            add(0f to scrimColor.copy(alpha = scrimTopAlpha))
            add(scrimEnd to scrimColor.copy(alpha = scrimBaseAlpha))
            add(scrimClear to Color.Transparent)
            add(0.52f to Color.Transparent)
            add(0.58f to MarinerPalette.Background.copy(alpha = FEATHER_START_ALPHA))
            add(0.66f to MarinerPalette.Background.copy(alpha = FEATHER_MID_ALPHA))
            add(0.76f to MarinerPalette.Background.copy(alpha = FEATHER_DEEP_ALPHA))
            add(0.86f to MarinerPalette.Background)
            add(1f to MarinerPalette.Background)
        }.toTypedArray()
    )
    val artPlaceholder = Brush.verticalGradient(
        colors = listOf(MarinerPalette.MaritimeInner, MarinerPalette.Background)
    )
    val ambientBrush = ambient?.let { tint ->
        val alpha = if (isLight) AMBIENT_LIGHT_ALPHA else AMBIENT_DARK_ALPHA
        Brush.verticalGradient(
            colorStops = arrayOf(
                0f to Color.Transparent,
                0.46f to Color.Transparent,
                0.60f to tint.copy(alpha = alpha),
                0.76f to tint.copy(alpha = alpha * 0.78f),
                0.90f to tint.copy(alpha = alpha * AMBIENT_TAIL_ALPHA),
                1f to Color.Transparent
            )
        )
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(MarinerPalette.Background)
            .testTag("home-spotlight")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(imageHeight)
                .background(artPlaceholder)
                .testTag("home-spotlight-backdrop")
        ) {
            MarinerRemoteImage(
                path = artPath,
                contentDescription = null,
                rendition = rendition,
                modifier = Modifier.fillMaxSize(),
                loader = imageLoader
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(artOverlay)
            )
        }
        if (ambientBrush != null) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(ambientBrush)
                    .testTag("home-spotlight-ambient")
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = topInset)
                .widthIn(max = MarinerSpacing.maxContentWidth)
                .fillMaxWidth()
        ) {
            HomeMasthead(
                refreshEnabled = refreshEnabled,
                onRefresh = onRefresh,
                overMedia = true,
                horizontalPadding = screenPadding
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
                    top = imageHeight - overlap,
                    bottom = bottomPadding
                )
                .testTag("home-spotlight-content"),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = SpotlightLockupMaxWidth)
                    .fillMaxWidth()
                    .onSizeChanged { size ->
                        contentHeight = with(density) { size.height.toDp() }
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(verticalSpacing)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(
                        EyebrowGap,
                        Alignment.CenterHorizontally
                    ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    EyebrowRule()
                    Text(
                        text = sourceLabel.uppercase(),
                        style = eyebrowStyle,
                        color = MarinerPalette.PortLight,
                        textAlign = TextAlign.Center
                    )
                    EyebrowRule()
                }
                Text(
                    text = card.title,
                    style = titleStyle,
                    color = MarinerPalette.TextFoam,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .heightIn(min = MarinerSpacing.minTouchTarget)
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
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = MarinerPalette.OnSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (overview != null) {
                    Text(
                        text = overview,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MarinerPalette.TextMuted,
                        textAlign = TextAlign.Center,
                        maxLines = OVERVIEW_LINE_LIMIT,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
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
private fun EyebrowRule() {
    Box(
        modifier = Modifier
            .width(EyebrowRuleWidth)
            .height(EyebrowRuleHeight)
            .clip(RoundedCornerShape(EyebrowRuleHeight))
            .background(MarinerPalette.PortLight.copy(alpha = RULE_ALPHA))
    )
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
        modifier = Modifier
            .widthIn(max = SpotlightActionsMaxWidth)
            .fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
    ) {
        HomeProgressLine(
            progress = progress,
            contentDescription = percentageLabel,
            modifier = Modifier.fillMaxWidth(),
            trackColor = MarinerPalette.OnSurface.copy(alpha = 0.18f),
            progressColor = MarinerPalette.PortLight
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = percentageLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MarinerPalette.PortLight
            )
            remainingMinutes?.let { minutes ->
                Spacer(modifier = Modifier.width(MarinerSpacing.sm))
                Text(
                    text = stringResource(R.string.home_minutesLeft, minutes),
                    style = MaterialTheme.typography.labelMedium,
                    color = MarinerPalette.OnSurfaceVariant,
                    textAlign = TextAlign.End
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
    val playAction: @Composable (Modifier) -> Unit = { actionModifier ->
        if (card.isPlayable) {
            HomeAccentCapsule(
                text = playLabel,
                onClick = { onPlay(card.id, card.title) },
                modifier = actionModifier
                    .testTag("home-spotlight-play")
                    .semantics { contentDescription = playDescription },
                leadingIcon = { tint -> HomePlayIcon(tint = tint) }
            )
        }
    }
    val detailsActionContent: @Composable (Modifier) -> Unit = { actionModifier ->
        if (detailsAction != null) {
            val primary = !card.isPlayable
            val actionModifierWithSemantics = actionModifier
                .testTag("home-spotlight-details")
                .semantics { contentDescription = detailsDescription }
            if (primary) {
                HomeAccentCapsule(
                    text = detailsLabel,
                    onClick = detailsAction,
                    modifier = actionModifierWithSemantics,
                    leadingIcon = { tint -> HomeInfoIcon(tint = tint) }
                )
            } else {
                HomeSecondaryCapsule(
                    text = detailsLabel,
                    onClick = detailsAction,
                    modifier = actionModifierWithSemantics,
                    leadingIcon = { tint -> HomeInfoIcon(tint = tint) }
                )
            }
        }
    }
    if (stacked) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            playAction(Modifier.fillMaxWidth())
            detailsActionContent(Modifier.fillMaxWidth())
        }
    } else {
        Row(
            modifier = Modifier
                .widthIn(max = SpotlightActionsMaxWidth)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            playAction(Modifier.weight(1f))
            detailsActionContent(Modifier.weight(1f))
        }
    }
}
