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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.Layout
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
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.allocateMetadataWidths
import kotlin.math.roundToInt

internal data class TvHomeFocusHandle(
    val requester: FocusRequester,
    val bringIntoView: BringIntoViewRequester
)

/**
 * Media-first Home shelf tile: artwork fills the rounded corner tile with no
 * nested surface, captions sit directly on the canvas, and metadata lives
 * quietly over the artwork gradient instead of under a reserved empty line.
 */
@Composable
internal fun TvHomeCard(
    card: TvHomeCardUi,
    target: TvHomeFocusTarget.Card,
    width: Dp,
    titleStyle: TextStyle,
    horizontalClip: TvHomeRowClip?,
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
    val interactionSource = remember { MutableInteractionSource() }
    var focused by remember { mutableStateOf(false) }
    val openLabel = stringResource(R.string.tvHome_openCard, card.title)
    val noArtwork = stringResource(R.string.tvCommon_noArtwork)
    val clampedProgress = card.progress?.takeIf { it.isFinite() }?.coerceIn(0f, 1f)
    val titleHeight = rememberTvHomeTitleHeight(card.title, titleStyle)
    val subtitle = card.subtitle?.trim().orEmpty()
    val metadata = card.metadata?.trim().orEmpty()
    val metadataSeparator = stringResource(R.string.tvCommon_listSeparator)
    val accessibilityMetadata = listOf(subtitle, metadata)
        .filter { it.isNotEmpty() }
        .joinToString(metadataSeparator)
    val hasCaption = subtitle.isNotEmpty() || metadata.isNotEmpty()
    val artShape = RoundedCornerShape(MarinerRadius.medium)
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
                onFocusRequester(target, focus, true)
                val leftPx = coordinates.positionInRoot().x.roundToInt()
                if (cardLeftPx != leftPx) cardLeftPx = leftPx
            }
            .width(width)
    ) {
        Box(
            modifier = Modifier
                .absoluteOffset(x = visibleOffsetX)
                .width(visibleWidth)
                .focusRequester(focus.requester)
                .bringIntoViewRequester(focus.bringIntoView)
                .onFocusChanged { focusState ->
                    if (focusState.isFocused) {
                        onFocusGained(target)
                    } else if (!focusState.hasFocus) {
                        onFocusLost(target)
                    }
                }
                .onKeyEvent { event -> handleHomeDirectionKey(event, onDirectionKey) }
                .heightIn(min = MarinerSpacing.minTouchTarget)
                .onFocusChanged { focused = it.isFocused }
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
                        modifier = Modifier.fillMaxSize()
                    )
                    if (hasCaption || clampedProgress != null) {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .background(
                                    Brush.verticalGradient(
                                        colorStops = arrayOf(
                                            0.42f to Color.Transparent,
                                            0.72f to MarinerPalette.OverlayScrim.copy(alpha = 0.3f),
                                            1f to MarinerPalette.OverlayScrim.copy(alpha = 0.78f)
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
                                .fillMaxWidth()
                                .padding(
                                    start = MarinerSpacing.xs + MarinerSpacing.xs / 2,
                                    end = MarinerSpacing.xs + MarinerSpacing.xs / 2,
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
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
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
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = MarinerSpacing.xs)
                        .height(titleHeight)
                ) {
                    Text(
                        text = card.title,
                        style = titleStyle,
                        color = MarinerPalette.TextFoam,
                        minLines = 2,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun rememberTvHomeTitleHeight(title: String, style: TextStyle): Dp {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val textMeasurer = rememberTextMeasurer()
    val sample = title.ifEmpty { " " }
    return remember(sample, style, density, layoutDirection, textMeasurer) {
        val heightPx = textMeasurer.measure(
            text = "$sample\n$sample",
            style = style,
            overflow = TextOverflow.Ellipsis,
            maxLines = 2
        ).size.height
        with(density) { heightPx.toDp() }
    }
}

@Composable
private fun TvHomeCardMetadataRow(
    subtitle: String,
    metadata: String,
    prioritizeMetadata: Boolean,
    modifier: Modifier = Modifier
) {
    val style: TextStyle = MaterialTheme.typography.bodyMedium
    val hasSubtitle = subtitle.isNotEmpty()
    val hasMetadata = metadata.isNotEmpty()
    val hasBoth = hasSubtitle && hasMetadata
    val separatorGap = MarinerSpacing.xs / 2
    val separatorDot = MarinerSpacing.xs / 2
    Layout(
        modifier = modifier,
        content = {
            if (hasSubtitle) {
                TvHomeCardMetadataText(text = subtitle, style = style)
            }
            if (hasBoth) {
                Box(
                    modifier = Modifier
                        .size(separatorDot)
                        .background(
                            MarinerPalette.OnMedia.copy(alpha = 0.55f),
                            CircleShape
                        )
                )
            }
            if (hasMetadata) {
                TvHomeCardMetadataText(
                    text = metadata,
                    style = style,
                    maxLines = if (prioritizeMetadata) 2 else 1
                )
            }
        }
    ) { measurables, constraints ->
        val textMeasurables = buildList {
            if (hasSubtitle) add(measurables[0])
            if (hasMetadata) add(measurables[if (hasSubtitle) 2 else 0])
        }
        val metadataIndex = if (hasSubtitle) 1 else 0
        val separatorMeasurable = if (hasBoth) measurables[1] else null
        val separatorGapPx = separatorGap.roundToPx()
        val separatorDotPx = separatorDot.roundToPx().coerceAtLeast(1)
        val textGap = if (hasBoth) separatorGapPx * 2 + separatorDotPx else 0
        val intrinsicHeight = if (constraints.hasBoundedHeight) {
            constraints.maxHeight
        } else {
            Constraints.Infinity
        }
        val naturalWidths = textMeasurables.map { it.maxIntrinsicWidth(intrinsicHeight) }
        val maxWidth = if (constraints.hasBoundedWidth) {
            constraints.maxWidth
        } else {
            naturalWidths.sum() + textGap * (naturalWidths.size - 1).coerceAtLeast(0)
        }
        val widths = allocateMetadataWidths(
            naturalWidths = naturalWidths,
            availableWidth = maxWidth,
            gap = textGap,
            prioritizedIndex = metadataIndex.takeIf { prioritizeMetadata && hasBoth }
        )
        val textPlaceables = textMeasurables.mapIndexed { index, measurable ->
            val width = widths[index].coerceAtLeast(0)
            if (width > 0) {
                measurable.measure(Constraints(maxWidth = width))
            } else {
                null
            }
        }
        val subtitlePlaceable = if (hasSubtitle) textPlaceables[0] else null
        val metadataPlaceable = if (hasMetadata) textPlaceables[metadataIndex] else null
        val separatorPlaceable = separatorMeasurable
            ?.takeIf { subtitlePlaceable != null && metadataPlaceable != null }
            ?.measure(Constraints.fixed(separatorDotPx, separatorDotPx))
        val rowHeight = maxOf(
            textPlaceables.maxOfOrNull { it?.height ?: 0 } ?: 0,
            separatorPlaceable?.height ?: 0
        )
        layout(maxWidth, rowHeight) {
            var x = 0
            if (subtitlePlaceable != null) {
                subtitlePlaceable.placeRelative(
                    x,
                    ((rowHeight - subtitlePlaceable.height) / 2).coerceAtLeast(0)
                )
                x += subtitlePlaceable.width
            }
            if (separatorPlaceable != null) {
                x += separatorGapPx
                separatorPlaceable.placeRelative(
                    x,
                    ((rowHeight - separatorPlaceable.height) / 2).coerceAtLeast(0)
                )
                x += separatorPlaceable.width + separatorGapPx
            }
            if (metadataPlaceable != null) {
                metadataPlaceable.placeRelative(
                    x,
                    ((rowHeight - metadataPlaceable.height) / 2).coerceAtLeast(0)
                )
            }
        }
    }
}

@Composable
private fun TvHomeCardMetadataText(text: String, style: TextStyle, maxLines: Int = 1) {
    Text(
        text = text,
        style = style,
        color = MarinerPalette.OnMedia.copy(alpha = 0.88f),
        minLines = 1,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis
    )
}

internal fun handleHomeDirectionKey(
    event: KeyEvent,
    onDirectionKey: (TvHomeDirection) -> Boolean
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val direction = when (event.key) {
        Key.DirectionLeft -> TvHomeDirection.Left
        Key.DirectionRight -> TvHomeDirection.Right
        Key.DirectionUp -> TvHomeDirection.Up
        Key.DirectionDown -> TvHomeDirection.Down
        else -> return false
    }
    return onDirectionKey(direction)
}

internal fun LazyListState.isItemVisible(index: Int): Boolean =
    layoutInfo.visibleItemsInfo.any { it.index == index }

internal fun LazyListState.isItemFullyVisible(index: Int): Boolean {
    val info = layoutInfo
    val item = info.visibleItemsInfo.firstOrNull { it.index == index } ?: return false
    return item.offset >= info.viewportStartOffset &&
        item.offset + item.size <= info.viewportEndOffset
}

internal fun tvHomeCardArtTag(target: TvHomeFocusTarget.Card): String =
    "tv-home-card-art:${target.shelfKey}:${target.cardKey}"
