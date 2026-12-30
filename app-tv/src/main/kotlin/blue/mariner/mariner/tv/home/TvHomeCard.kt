package blue.mariner.mariner.tv.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerRemoteImage
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.PortLightMark
import blue.mariner.mariner.tv.R
import kotlin.math.roundToInt

/**
 * Media-first Home shelf tile: artwork fills the rounded corner tile with no
 * nested surface, captions sit directly on the canvas, and metadata lives
 * quietly over the artwork gradient instead of under a reserved empty line.
 */
@Composable
internal fun TvHomeCard(
    card: TvHomeCardUi,
    hasStage: Boolean,
    target: TvHomeFocusTarget.Card,
    width: Dp,
    titleStyle: TextStyle,
    horizontalClip: TvHomeRowClip?,
    focus: TvHomeFocus,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    var focused by remember { mutableStateOf(false) }
    val openLabel = stringResource(R.string.tvHome_openCard, card.title)
    val titleLines = 2
    val titleHeight = rememberTvHomeTitleHeight(card.title, titleStyle, titleLines)
    val subtitle = card.subtitle?.trim().orEmpty()
    val metadata = card.metadata?.trim().orEmpty()
    val metadataSeparator = stringResource(R.string.tvCommon_listSeparator)
    val accessibilityMetadata = listOf(subtitle, metadata)
        .filter { it.isNotEmpty() }
        .joinToString(metadataSeparator)
    val density = LocalDensity.current
    val cardWidthPx = with(density) { width.roundToPx() }
    var cardLeftPx by remember { mutableStateOf<Int?>(null) }
    val visible by remember(horizontalClip, cardWidthPx) {
        derivedStateOf {
            cardLeftPx?.let { left ->
                tvHomeCardVisibleBounds(
                    cardLeftPx = left,
                    cardWidthPx = cardWidthPx,
                    clip = horizontalClip
                )
            } ?: TvHomeCardVisibleBounds(startPx = 0, widthPx = cardWidthPx)
        }
    }
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val alignedStartPx = if (isRtl) cardWidthPx - visible.widthPx else 0
    val visibleOffsetX = with(density) { (visible.startPx - alignedStartPx).toDp() }
    val visibleWidth = with(density) { visible.widthPx.toDp() }
    Box(
        modifier = modifier
            .onGloballyPositioned { coordinates ->
                val leftPx = coordinates.positionInRoot().x.roundToInt()
                if (cardLeftPx != leftPx) cardLeftPx = leftPx
            }
            .width(width)
    ) {
        Box(
            modifier = Modifier
                .absoluteOffset(x = visibleOffsetX)
                .width(visibleWidth)
                .tvHomeFocusTarget(target, focus) { focused = it }
                .heightIn(min = MarinerSpacing.minTouchTarget)
                .focusProperties { canFocus = true }
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClickLabel = openLabel,
                    onClick = onClick
                )
                .semantics(mergeDescendants = true) {
                    contentDescription = openLabel
                    if (accessibilityMetadata.isNotEmpty()) {
                        stateDescription = accessibilityMetadata
                    }
                }
        ) {
            Column(
                modifier = Modifier.layout { measurable, constraints ->
                    val fullWidthPx = width.roundToPx()
                    val placeable = measurable.measure(
                        Constraints(
                            minWidth = fullWidthPx,
                            maxWidth = fullWidthPx,
                            minHeight = constraints.minHeight,
                            maxHeight = constraints.maxHeight
                        )
                    )
                    layout(constraints.maxWidth, placeable.height) {
                        placeable.place(-visible.startPx, 0)
                    }
                }
            ) {
                val showMetadata = !hasStage || !card.hasArtwork || focused || card.progress != null
                TvHomeCardArtwork(
                    card = card,
                    target = target,
                    subtitle = if (showMetadata) subtitle else "",
                    metadata = if (showMetadata) metadata else "",
                    visibleOffsetX = visibleOffsetX,
                    visibleWidth = visibleWidth,
                    focused = focused,
                    dimArtwork = focus.state.cardFocused && !focused,
                    onPlaceholderRemoved = { focus.state.onPlaceholderRemoved(target) }
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = MarinerSpacing.xs)
                        .height(titleHeight)
                ) {
                    Text(
                        text = card.title,
                        modifier = Modifier.absoluteOffset(x = visibleOffsetX).width(visibleWidth),
                        style = titleStyle,
                        color = MarinerPalette.TextFoam,
                        minLines = titleLines,
                        maxLines = titleLines,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun TvHomeCardArtwork(
    card: TvHomeCardUi,
    target: TvHomeFocusTarget.Card,
    subtitle: String,
    metadata: String,
    visibleOffsetX: Dp,
    visibleWidth: Dp,
    focused: Boolean,
    dimArtwork: Boolean,
    onPlaceholderRemoved: () -> Unit
) {
    val noArtwork = stringResource(R.string.tvCommon_noArtwork)
    val clampedProgress = card.progress?.takeIf { it.isFinite() }?.coerceIn(0f, 1f)
    val hasCaption = subtitle.isNotEmpty() || metadata.isNotEmpty()
    val artShape = RoundedCornerShape(MarinerRadius.small)
    val visibleContent = Modifier.absoluteOffset(x = visibleOffsetX).width(visibleWidth)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(artShape)
            .background(MarinerPalette.MaritimeInner)
            .testTag(tvHomeCardArtTag(target))
    ) {
        MarinerRemoteImage(
            path = card.artworkPath,
            contentDescription = if (card.hasArtwork) null else noArtwork,
            rendition = MarinerImageRendition.Card,
            modifier = Modifier.fillMaxSize(),
            placeholder = { state ->
                DisposableEffect(target, card.artworkPath) {
                    onDispose { onPlaceholderRemoved() }
                }
                PortLightMark(
                    modifier = Modifier.align(Alignment.Center)
                        .padding(bottom = MarinerSpacing.xl)
                        .size(MarinerSpacing.minTouchTarget),
                    contentDescription = state.contentDescription
                )
            }
        )
        if (dimArtwork) {
            Box(
                Modifier.matchParentSize()
                    .background(MarinerPalette.OverlayScrim.copy(alpha = 0.28f))
            )
        }
        if (hasCaption || clampedProgress != null) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.42f to Color.Transparent,
                                0.72f to MarinerPalette.OverlayScrim.copy(alpha = 0.56f),
                                1f to MarinerPalette.OverlayScrim.copy(alpha = 0.86f)
                            )
                        )
                    )
            )
        }
        if (hasCaption) {
            TvHomeCardMetadataRow(
                subtitle = subtitle,
                metadata = metadata,
                prioritizeMetadata = clampedProgress != null,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .then(visibleContent)
                    .padding(
                        start = MarinerSpacing.sm,
                        end = MarinerSpacing.sm,
                        bottom = if (clampedProgress != null) {
                            MarinerSpacing.md
                        } else {
                            MarinerSpacing.sm
                        }
                    )
            )
        }
        if (clampedProgress != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .then(visibleContent)
                    .padding(
                        start = MarinerSpacing.xs,
                        end = MarinerSpacing.xs,
                        bottom = MarinerSpacing.xs
                    )
                    .height(MarinerSpacing.xs * 0.75f)
                    .semantics {
                        progressBarRangeInfo = ProgressBarRangeInfo(
                            clampedProgress,
                            0f..1f
                        )
                    }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MarinerPalette.OnMedia.copy(alpha = 0.3f))
                )
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(clampedProgress)
                        .background(MarinerPalette.PortLight)
                )
            }
        }
        if (focused) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .border(
                        BorderStroke(MarinerSpacing.xs, MarinerPalette.PortLight),
                        artShape
                    )
            )
        }
    }
}

@Composable
private fun rememberTvHomeTitleHeight(title: String, style: TextStyle, lines: Int): Dp {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val textMeasurer = rememberTextMeasurer()
    val sample = title.ifEmpty { " " }
    return remember(sample, style, lines, density, layoutDirection, textMeasurer) {
        val heightPx = textMeasurer.measure(
            text = if (lines == 1) sample else "$sample\n$sample",
            style = style,
            overflow = TextOverflow.Ellipsis,
            maxLines = lines
        ).size.height
        with(density) { heightPx.toDp() }
    }
}

internal fun tvHomeCardArtTag(target: TvHomeFocusTarget.Card): String =
    "tv-home-card-art:${target.shelfKey}:${target.cardKey}"
