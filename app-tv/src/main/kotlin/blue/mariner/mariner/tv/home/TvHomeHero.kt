package blue.mariner.mariner.tv.home

import androidx.compose.foundation.background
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRemoteImage
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTvSpacing
import blue.mariner.mariner.core.design.MarinerTvTypography
import blue.mariner.mariner.core.design.MarinerTypography
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.tvHeroMediaColors
import kotlin.math.roundToInt

/** Full-bleed cinematic TV Home stage with composed metadata, progress and actions. */
@Composable
internal fun TvHomeHero(
    spotlight: TvHomeSpotlightUi,
    metrics: TvHomeLayoutMetrics,
    displayName: String,
    isRefreshing: Boolean,
    canvas: TvHomeCanvasInsets,
    viewportWidth: Dp,
    viewportHeight: Dp,
    onRefresh: () -> Unit,
    onPlay: () -> Unit,
    onDetails: () -> Unit,
    onFocusRequester: (TvHomeFocusTarget, TvHomeFocusHandle, Boolean) -> Unit,
    onFocusGained: (TvHomeFocusTarget) -> Unit,
    onFocusLost: (TvHomeFocusTarget) -> Unit,
    onDirectionKey: (TvHomeDirection) -> Boolean,
    refreshFocus: FocusRequester,
    focusTracker: TvHomeFocusTracker,
    onRefreshDown: () -> Boolean,
    modifier: Modifier = Modifier
) {
    val refreshModifier = Modifier.tvHomeRefreshTarget(
        focusRequester = refreshFocus,
        tracker = focusTracker,
        onDirectionDown = onRefreshDown
    )
    val media = tvHeroMediaColors()
    val spacing = metrics.spacing
    val typography = metrics.typography
    val isLargeText = spacing == MarinerTvSpacing.LargeText
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val noArtwork = stringResource(R.string.tvCommon_noArtwork)
    val artworkDescription = if (spotlight.hasArtwork) null else noArtwork
    val sourceLabel = stringResource(
        when (spotlight.source) {
            TvHomeSpotlightSource.ContinueWatching -> R.string.tvHome_continueWatching
            TvHomeSpotlightSource.UpNext -> R.string.tvHome_upNext
            TvHomeSpotlightSource.Featured -> R.string.tvHome_featured
        }
    )
    val usesResume = spotlight.source == TvHomeSpotlightSource.ContinueWatching
    val playLabel = stringResource(
        if (usesResume) R.string.tvHome_resume else R.string.tvHome_play
    )
    val playDescription = stringResource(
        if (usesResume) R.string.tvHome_resumeItem else R.string.tvHome_playItem,
        spotlight.title
    )
    val detailsLabel = stringResource(R.string.tvHome_details)
    val detailsDescription = stringResource(R.string.tvHome_detailsItem, spotlight.title)
    val loadingText = stringResource(R.string.tvCommon_loadingAccessibility)
    val horizontalStart = canvas.contentStart + spacing.heroHorizontalPadding
    val horizontalEnd = canvas.contentEnd + spacing.heroHorizontalPadding
    val topPadding = if (canvas.bleed) {
        maxOf(canvas.top, spacing.heroTopPadding)
    } else {
        spacing.heroTopPadding
    }
    val bottomPadding = if (canvas.bleed && metrics.isCompact && !isLargeText) {
        MarinerSpacing.xs
    } else {
        spacing.heroBottomPadding
    }
    val heroMinHeight = if (canvas.bleed) {
        maxOf(spacing.heroMinHeight, viewportHeight * HERO_VIEWPORT_HEIGHT_FRACTION)
    } else {
        spacing.heroMinHeight
    }
    val textMaxWidth = minOf(spacing.heroContentMaxWidth, viewportWidth * HERO_TEXT_WIDTH_FRACTION)
    val titleStyle = heroTitleStyle(metrics)
    val tightGap = if (isLargeText) {
        spacing.heroTextGap
    } else {
        maxOf(spacing.heroTextGap, MarinerSpacing.xs)
    }
    val metaGap = if (isLargeText) {
        spacing.heroTextGap
    } else {
        maxOf(spacing.heroTextGap, MarinerSpacing.sm)
    }
    val actionGap = if (isLargeText) {
        spacing.heroSectionGap
    } else {
        maxOf(spacing.heroSectionGap, MarinerSpacing.md)
    }
    val progressLabelGap = if (isLargeText) {
        MarinerSpacing.xs / 2
    } else {
        MarinerSpacing.xs
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = heroMinHeight)
            .background(MarinerPalette.Background)
            .testTag(TV_HOME_HERO_TEST_TAG)
    ) {
        Box(modifier = Modifier.matchParentSize()) {
            if (!spotlight.hasArtwork) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    MarinerPalette.MaritimeInner,
                                    MarinerPalette.Background
                                )
                            )
                        )
                )
            }
            MarinerRemoteImage(
                path = spotlight.artworkPath,
                contentDescription = artworkDescription,
                rendition = if (spotlight.usesBackdropRendition) {
                    MarinerImageRendition.Backdrop
                } else {
                    MarinerImageRendition.Card
                },
                modifier = Modifier.fillMaxSize()
            )
            TvHomeHeroScrim(isRtl = isRtl, media = media)
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = heroMinHeight)
                .padding(
                    start = horizontalStart,
                    end = horizontalEnd,
                    top = topPadding,
                    bottom = bottomPadding
                ),
            horizontalAlignment = Alignment.Start
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (displayName.isNotBlank()) {
                        TvHomeIdentity(
                            displayName = displayName,
                            style = typography.chromeLabel,
                            iconSize = MarinerSpacing.xl,
                            contentColor = media.content,
                            iconTint = media.mutedContent
                        )
                    }
                }
                Row(
                    modifier = Modifier.tvHomeChromeBackdrop(
                        color = MarinerPalette.OverlayScrim.copy(
                            alpha = TV_HOME_CHROME_BACKDROP_ALPHA
                        )
                    ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isRefreshing) {
                        Text(
                            text = loadingText,
                            style = typography.chromeLabel,
                            color = media.content,
                            modifier = Modifier
                                .padding(end = MarinerSpacing.sm)
                                .semantics { liveRegion = LiveRegionMode.Polite }
                        )
                    }
                    TvHomeRefreshAction(
                        text = stringResource(R.string.tvCommon_refresh),
                        onClick = onRefresh,
                        isRefreshing = isRefreshing,
                        modifier = refreshModifier
                    )
                }
            }
            Spacer(modifier = Modifier.height(spacing.heroChromeGap))
            Column(
                modifier = Modifier.widthIn(max = textMaxWidth),
                horizontalAlignment = Alignment.Start
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
                ) {
                    Box(
                        modifier = Modifier
                            .width(MarinerSpacing.xxl)
                            .height(MarinerSpacing.xs / 2)
                            .clip(RoundedCornerShape(MarinerSpacing.xs))
                            .background(media.accent)
                    )
                    Text(
                        text = sourceLabel,
                        style = typography.heroEyebrow,
                        color = media.accent,
                        modifier = Modifier.testTag(TV_HOME_SOURCE_TEST_TAG)
                    )
                }
                Spacer(modifier = Modifier.height(tightGap))
                Text(
                    text = spotlight.title,
                    style = titleStyle,
                    color = media.content,
                    maxLines = metrics.heroTitleMaxLines,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() }
                )
                spotlight.metadata?.takeIf { it.isNotBlank() }?.let { metadata ->
                    Spacer(modifier = Modifier.height(tightGap))
                    Text(
                        text = metadata,
                        style = typography.heroMetadata,
                        color = media.mutedContent
                    )
                }
                spotlight.progress?.takeIf { it.isFinite() }?.let { fraction ->
                    val clamped = fraction.coerceIn(0f, 1f)
                    val percentageLabel = stringResource(
                        R.string.tvHome_progress,
                        (clamped * 100f).roundToInt()
                    )
                    val minutesLabel = spotlight.remainingMinutes?.let { minutes ->
                        stringResource(R.string.tvHome_minutesLeft, minutes)
                    }
                    Spacer(modifier = Modifier.height(metaGap))
                    TvHomeProgressTimeline(
                        fraction = clamped,
                        percentageLabel = percentageLabel,
                        minutesLabel = minutesLabel,
                        typography = typography,
                        media = media,
                        maxWidth = if (isLargeText) {
                            MarinerSpacing.minTouchTarget * 6
                        } else {
                            MarinerSpacing.minTouchTarget * 5
                        },
                        labelGap = progressLabelGap
                    )
                }
                Spacer(modifier = Modifier.height(actionGap))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.heroActionGap),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (spotlight.playable) {
                        TvHomeHeroAction(
                            text = playLabel,
                            description = playDescription,
                            primary = true,
                            iconRes = MarinerIcon.Play.resourceId,
                            target = TvHomeFocusTarget.SpotlightPrimary,
                            metrics = metrics,
                            onFocusRequester = onFocusRequester,
                            onFocusGained = onFocusGained,
                            onFocusLost = onFocusLost,
                            onDirectionKey = onDirectionKey,
                            onClick = onPlay,
                            modifier = Modifier.testTag(TV_HOME_PLAY_TEST_TAG)
                        )
                    }
                    TvHomeHeroAction(
                        text = detailsLabel,
                        description = detailsDescription,
                        primary = !spotlight.playable,
                        iconRes = R.drawable.ic_tv_info,
                        target = TvHomeFocusTarget.SpotlightDetails,
                        metrics = metrics,
                        onFocusRequester = onFocusRequester,
                        onFocusGained = onFocusGained,
                        onFocusLost = onFocusLost,
                        onDirectionKey = onDirectionKey,
                        onClick = onDetails,
                        modifier = Modifier.testTag(TV_HOME_DETAILS_TEST_TAG)
                    )
                }
            }
        }
    }
}

private fun heroTitleStyle(metrics: TvHomeLayoutMetrics): androidx.compose.ui.text.TextStyle {
    val typography = metrics.typography
    return when {
        metrics.spacing == MarinerTvSpacing.LargeText ->
            typography.heroTitle.copy(fontWeight = FontWeight.ExtraBold)
        metrics.typography == MarinerTvTypography.Compact ->
            MarinerTypography.displayLarge.copy(fontWeight = FontWeight.ExtraBold)
        else -> typography.heroTitle.copy(fontWeight = FontWeight.ExtraBold)
    }
}

private const val HERO_VIEWPORT_HEIGHT_FRACTION = 0.46f
private const val HERO_TEXT_WIDTH_FRACTION = 0.62f
internal const val TV_HOME_CHROME_BACKDROP_ALPHA = 0.68f

internal const val TV_HOME_HERO_TEST_TAG = "tv-home-hero"
internal const val TV_HOME_PLAY_TEST_TAG = "tv-home-play"
internal const val TV_HOME_DETAILS_TEST_TAG = "tv-home-details"
internal const val TV_HOME_SIGNED_IN_TEST_TAG = "tv-home-signed-in"
internal const val TV_HOME_SOURCE_TEST_TAG = "tv-home-source"
internal const val TV_HOME_REFRESH_TEST_TAG = "tv-home-refresh"
