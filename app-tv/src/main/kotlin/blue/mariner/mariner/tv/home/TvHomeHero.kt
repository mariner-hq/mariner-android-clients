package blue.mariner.mariner.tv.home

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerRemoteImage
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvFocusableSurface
import kotlin.math.roundToInt

/** Cinematic TV Home stage with original dark scrim, metadata, progress and actions. */
@Composable
internal fun TvHomeHero(
    spotlight: TvHomeSpotlightUi,
    metrics: TvHomeLayoutMetrics,
    displayName: String,
    isRefreshing: Boolean,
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
    val spacing = metrics.spacing
    val typography = metrics.typography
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
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(MarinerPalette.Background)
            .testTag(TV_HOME_HERO_TEST_TAG)
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(MarinerPalette.MaritimeOuter)
        ) {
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
            TvHomeHeroScrim(isRtl = isRtl)
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = spacing.heroMinHeight)
                .padding(
                    start = spacing.heroHorizontalPadding,
                    end = spacing.heroHorizontalPadding,
                    top = spacing.heroTopPadding,
                    bottom = spacing.heroBottomPadding
                ),
            horizontalAlignment = Alignment.Start
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (displayName.isNotBlank()) {
                    Text(
                        text = stringResource(R.string.tvShell_signedInAs, displayName),
                        style = typography.chromeLabel,
                        color = MarinerPalette.OnMedia,
                        modifier = Modifier
                            .weight(1f)
                            .testTag(TV_HOME_SIGNED_IN_TEST_TAG)
                    )
                } else {
                    Box(modifier = Modifier.weight(1f))
                }
                // Keep a persistent status slot so refresh never changes sibling
                // identity or position when loading announcements appear.
                Box(
                    modifier = Modifier.padding(
                        start = if (isRefreshing) spacing.heroTextGap else 0.dp,
                        end = spacing.heroTextGap
                    )
                ) {
                    if (isRefreshing) {
                        Text(
                            text = stringResource(R.string.tvCommon_loadingAccessibility),
                            style = typography.chromeLabel,
                            color = MarinerPalette.OnMedia,
                            modifier = Modifier.semantics {
                                liveRegion = LiveRegionMode.Polite
                            }
                        )
                    }
                }
                TvHomeChromeAction(
                    text = stringResource(R.string.tvCommon_refresh),
                    onClick = onRefresh,
                    isRefreshing = isRefreshing,
                    metrics = metrics,
                    modifier = refreshModifier
                )
            }
            Spacer(modifier = Modifier.height(spacing.heroChromeGap))
            Column(
                modifier = Modifier.widthIn(max = spacing.heroContentMaxWidth),
                verticalArrangement = Arrangement.spacedBy(spacing.heroTextGap)
            ) {
                Text(
                    text = sourceLabel,
                    style = typography.heroEyebrow,
                    color = MarinerPalette.PortLightGlow,
                    modifier = Modifier.testTag(TV_HOME_SOURCE_TEST_TAG)
                )
                Text(
                    text = spotlight.title,
                    style = typography.heroTitle,
                    color = MarinerPalette.OnMedia,
                    maxLines = metrics.heroTitleMaxLines,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() }
                )
                spotlight.metadata?.takeIf { it.isNotBlank() }?.let { metadata ->
                    Text(
                        text = metadata,
                        style = typography.heroMetadata,
                        color = MarinerPalette.OnMedia
                    )
                }
                spotlight.progress?.takeIf { it.isFinite() }?.let { fraction ->
                    val clamped = fraction.coerceIn(0f, 1f)
                    val percentageLabel = stringResource(
                        R.string.tvHome_progress,
                        (clamped * 100f).roundToInt()
                    )
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(spacing.heroProgressGap)
                    ) {
                        LinearProgressIndicator(
                            progress = { clamped },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(spacing.heroProgressHeight)
                                .semantics {
                                    contentDescription = percentageLabel
                                    progressBarRangeInfo = ProgressBarRangeInfo(
                                        clamped,
                                        0f..1f
                                    )
                                },
                            color = MarinerPalette.PortLight,
                            trackColor = MarinerPalette.OnMedia.copy(alpha = 0.24f)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.heroActionGap),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = percentageLabel,
                                style = typography.heroProgress,
                                color = MarinerPalette.PortLightGlow,
                                modifier = Modifier.weight(1f)
                            )
                            spotlight.remainingMinutes?.let { minutes ->
                                Text(
                                    text = stringResource(R.string.tvHome_minutesLeft, minutes),
                                    style = typography.heroProgress,
                                    color = MarinerPalette.OnMedia,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = spacing.heroSectionGap - spacing.heroTextGap),
                    horizontalArrangement = Arrangement.spacedBy(spacing.heroActionGap),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (spotlight.playable) {
                        TvHomeFocusableAction(
                            text = playLabel,
                            description = playDescription,
                            primary = true,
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
                    TvHomeFocusableAction(
                        text = detailsLabel,
                        description = detailsDescription,
                        primary = !spotlight.playable,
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

@Composable
private fun TvHomeHeroScrim(isRtl: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0f to MarinerPalette.OverlayScrim,
                        0.5f to MarinerPalette.OverlayScrim.copy(alpha = 0.35f),
                        1f to MarinerPalette.OverlayScrim
                    )
                )
            )
    )
    val edgeColors = listOf(
        MarinerPalette.OverlayScrim.copy(alpha = 0.92f),
        MarinerPalette.OverlayScrim.copy(alpha = 0.48f),
        MarinerPalette.OverlayScrim.copy(alpha = 0f)
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.horizontalGradient(
                    colors = if (isRtl) edgeColors.reversed() else edgeColors
                )
            )
    )
}

@Composable
internal fun TvHomeChromeAction(
    text: String,
    onClick: () -> Unit,
    isRefreshing: Boolean,
    metrics: TvHomeLayoutMetrics,
    modifier: Modifier = Modifier
) {
    val loadingText = stringResource(R.string.tvCommon_loadingAccessibility)
    val container = if (!isRefreshing) {
        MarinerPalette.SurfaceContainerHigh
    } else {
        MarinerPalette.SurfaceContainer
    }
    val content = if (!isRefreshing) MarinerPalette.OnSurface else MarinerPalette.TextMuted
    TvFocusableSurface(
        onClick = {
            if (!isRefreshing) onClick()
        },
        modifier = modifier,
        enabled = true,
        onClickLabel = text,
        containerColor = container,
        shape = RoundedCornerShape(MarinerRadius.medium),
        idleBorder = BorderStroke(
            MarinerSpacing.xs / 2,
            MarinerPalette.OutlineVariant
        ),
        stateDescription = if (isRefreshing) loadingText else null,
        liveRegionMode = if (isRefreshing) LiveRegionMode.Polite else null
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = metrics.spacing.heroActionMinHeight)
                .padding(
                    horizontal = metrics.spacing.heroActionHorizontalPadding,
                    vertical = metrics.spacing.heroActionVerticalPadding
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                text = text,
                style = metrics.typography.chromeLabel,
                color = content
            )
        }
    }
}

@Composable
private fun TvHomeFocusableAction(
    text: String,
    description: String,
    primary: Boolean,
    target: TvHomeFocusTarget,
    metrics: TvHomeLayoutMetrics,
    onFocusRequester: (TvHomeFocusTarget, TvHomeFocusHandle, Boolean) -> Unit,
    onFocusGained: (TvHomeFocusTarget) -> Unit,
    onFocusLost: (TvHomeFocusTarget) -> Unit,
    onDirectionKey: (TvHomeDirection) -> Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val focus = remember {
        TvHomeFocusHandle(
            requester = FocusRequester(),
            bringIntoView = BringIntoViewRequester()
        )
    }
    DisposableEffect(target, focus) {
        onDispose {
            onFocusRequester(target, focus, false)
            onFocusLost(target)
        }
    }
    val container = if (primary) {
        MarinerPalette.PrimaryActionContainer
    } else {
        MarinerPalette.SurfaceContainerHigh
    }
    val content = if (primary) MarinerPalette.PrimaryActionContent else MarinerPalette.OnSurface
    TvFocusableSurface(
        onClick = onClick,
        modifier = modifier
            .onGloballyPositioned { onFocusRequester(target, focus, true) }
            .focusRequester(focus.requester)
            .bringIntoViewRequester(focus.bringIntoView)
            .onFocusChanged { focusState ->
                if (focusState.isFocused) {
                    onFocusGained(target)
                } else if (!focusState.hasFocus) {
                    onFocusLost(target)
                }
            }
            .onKeyEvent { event -> handleHomeDirectionKey(event, onDirectionKey) },
        onClickLabel = description,
        containerColor = container,
        shape = RoundedCornerShape(MarinerRadius.medium),
        idleBorder = if (primary) {
            null
        } else {
            BorderStroke(
                MarinerSpacing.xs / 2,
                MarinerPalette.OutlineVariant
            )
        }
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = metrics.spacing.heroActionMinHeight)
                .padding(
                    horizontal = metrics.spacing.heroActionHorizontalPadding,
                    vertical = metrics.spacing.heroActionVerticalPadding
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                text = text,
                style = metrics.typography.actionLabel,
                color = content
            )
        }
    }
}

internal const val TV_HOME_HERO_TEST_TAG = "tv-home-hero"
internal const val TV_HOME_PLAY_TEST_TAG = "tv-home-play"
internal const val TV_HOME_DETAILS_TEST_TAG = "tv-home-details"
internal const val TV_HOME_SIGNED_IN_TEST_TAG = "tv-home-signed-in"
internal const val TV_HOME_SOURCE_TEST_TAG = "tv-home-source"
