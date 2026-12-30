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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.hideFromAccessibility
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
import blue.mariner.mariner.core.design.PortLightMark
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.tvHeroMediaColors
import kotlin.math.roundToInt

/** Full-bleed cinematic TV Home stage with composed metadata, progress and actions. */
@Composable
internal fun TvHomeHero(
    spotlight: TvHomeSpotlightUi,
    preview: TvHomeCardUi?,
    metrics: TvHomeLayoutMetrics,
    displayName: String,
    isRefreshing: Boolean,
    canvas: TvHomeCanvasInsets,
    viewportWidth: Dp,
    viewportHeight: Dp,
    onRefresh: () -> Unit,
    onPlay: () -> Unit,
    onDetails: () -> Unit,
    focus: TvHomeFocus,
    modifier: Modifier = Modifier
) {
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
    val titleStyle = if (typography == MarinerTvTypography.Compact) {
        MarinerTvTypography.Standard.heroTitle.copy(fontWeight = FontWeight.Black)
    } else {
        typography.heroTitle.copy(fontWeight = FontWeight.ExtraBold)
    }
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
    val copyWidth = remember { mutableIntStateOf(0) }
    val previewWidth = remember { mutableIntStateOf(0) }
    val refreshFocused = remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = heroMinHeight)
            .background(MarinerPalette.Background)
            .testTag(TV_HOME_HERO_TEST_TAG)
    ) {
        // Let the photograph feather behind the shelf without enlarging the lazy
        // item or moving the safe landing point of the first row.
        Box(
            modifier = Modifier.matchParentSize().layout { measurable, constraints ->
                val height = constraints.maxHeight + (viewportHeight * 0.26f).roundToPx()
                val image = measurable.measure(
                    constraints.copy(minHeight = height, maxHeight = height)
                )
                layout(constraints.maxWidth, constraints.maxHeight) { image.place(0, 0) }
            }
        ) {
            MarinerRemoteImage(
                path = spotlight.artworkPath,
                contentDescription = artworkDescription,
                rendition = if (spotlight.usesBackdropRendition) {
                    MarinerImageRendition.Backdrop
                } else {
                    MarinerImageRendition.Card
                },
                modifier = Modifier.fillMaxSize(),
                placeholder = { state ->
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.verticalGradient(
                                listOf(MarinerPalette.MaritimeInner, MarinerPalette.Background)
                            )
                        )
                    ) {
                        PortLightMark(
                            modifier = Modifier.align(Alignment.CenterEnd)
                                .padding(end = viewportWidth * 0.12f)
                                .size(viewportWidth * 0.18f),
                            contentDescription = state.contentDescription
                        )
                    }
                }
            )
            if (preview != null) {
                TvHomeStageArt(preview, viewportWidth, focus.state.previewRevision)
            }
            TvHomeHeroScrim(isRtl, media, horizontalStart) {
                if (preview == null) copyWidth.intValue else previewWidth.intValue
            }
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
                            iconTint = media.mutedContent,
                            modifier = Modifier.widthIn(max = viewportWidth * 0.24f)
                        )
                    }
                }
                Row(
                    modifier = if (isRefreshing || refreshFocused.value) {
                        Modifier.tvHomeChromeBackdrop(
                            MarinerPalette.OverlayScrim.copy(alpha = TV_HOME_CHROME_BACKDROP_ALPHA)
                        )
                    } else {
                        Modifier.background(
                            MarinerPalette.OverlayScrim.copy(alpha = 0.54f),
                            CircleShape
                        )
                    },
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
                        modifier = focus.refreshModifier.onFocusChanged {
                            refreshFocused.value = it.isFocused
                        },
                        overArtwork = true
                    )
                }
            }
            val chromeGap = if (isLargeText) spacing.heroChromeGap else MarinerSpacing.md
            Spacer(modifier = Modifier.height(chromeGap))
            // Keep the spotlight measured and attached so Up can restore its
            // exact focus target without moving the shelf under the viewer.
            Column(
                modifier = Modifier.widthIn(max = textMaxWidth)
                    .alpha(if (preview == null) 1f else 0f)
                    .semantics { if (preview != null) hideFromAccessibility() }
                    .onSizeChanged { copyWidth.intValue = it.width },
                horizontalAlignment = Alignment.Start
            ) {
                Text(
                    text = sourceLabel,
                    style = typography.heroEyebrow,
                    color = media.accent,
                    modifier = Modifier.testTag(TV_HOME_SOURCE_TEST_TAG)
                )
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
                        style = typography.heroMetadata.copy(fontWeight = FontWeight.Normal),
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
                        trackWidth = MarinerSpacing.xxl * (if (isLargeText) 3 else 5)
                    )
                }
                Spacer(modifier = Modifier.height(actionGap))
                Row(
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
                            focus = focus,
                            onClick = { if (preview == null) onPlay() },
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
                        focus = focus,
                        onClick = { if (preview == null) onDetails() },
                        modifier = Modifier.testTag(TV_HOME_DETAILS_TEST_TAG)
                    )
                }
            }
        }
        if (preview != null) {
            Box(
                modifier = Modifier.matchParentSize().padding(
                    start = horizontalStart,
                    end = horizontalEnd,
                    top = topPadding + MarinerSpacing.minTouchTarget,
                    bottom = bottomPadding
                ),
                contentAlignment = Alignment.CenterStart
            ) {
                TvHomeStageCopy(
                    card = preview,
                    titleStyle = titleStyle,
                    metrics = metrics,
                    media = media,
                    modifier = Modifier.widthIn(max = textMaxWidth)
                        .onSizeChanged { previewWidth.intValue = it.width }
                )
            }
        }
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
