package blue.mariner.mariner.tv.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerRemoteImage
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.tv.R

/**
 * Shared artwork-first TV card for Search shelves and Browse grids. Artwork
 * leads, the title reserves two bounded lines with ellipsis and metadata
 * reserves one readable line, so every card keeps an aligned footprint
 * regardless of title length, progress or missing metadata. Line slots are
 * measured from the actual text styles and content so nonlinear font scaling
 * stays exact instead of using hand-multiplied line heights. Subtitle and
 * metadata share the metadata line with adaptive width allocation: a short
 * subtitle such as a year keeps only its measured width and leaves the
 * remainder to long duration or watched metadata. The full title stays in
 * [onClickLabel] so remote and TalkBack users always get the untruncated
 * accessible name. Like Home, only the artwork carries the focus ring.
 */
@Composable
internal fun TvMediaCard(
    title: String,
    onClickLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    metadata: String? = null,
    artworkPath: String? = null,
    artworkDescription: String? = null,
    progress: Float? = null
) {
    val clampedProgress = progress?.takeIf { it.isFinite() }?.coerceIn(0f, 1f)
    val lineHeightStyle = LineHeightStyle(
        alignment = LineHeightStyle.Alignment.Center,
        trim = LineHeightStyle.Trim.None
    )
    val titleStyle = MaterialTheme.typography.titleMedium.copy(lineHeightStyle = lineHeightStyle)
    val metadataStyle = MaterialTheme.typography.bodyMedium.copy(lineHeightStyle = lineHeightStyle)
    val subtitleLine = subtitle?.trim().orEmpty()
    val metadataLine = metadata?.trim().orEmpty()
    val slots = rememberTvMediaCardTextSlots(
        title = title,
        subtitle = subtitleLine,
        metadata = metadataLine,
        titleStyle = titleStyle,
        metadataStyle = metadataStyle
    )
    var focused by remember { mutableStateOf(false) }
    val separator = stringResource(R.string.tvCommon_listSeparator)
    val description = listOf(subtitleLine, metadataLine).filter(String::isNotEmpty)
        .joinToString(separator)
    Column(
        modifier = modifier
            .heightIn(min = MarinerSpacing.minTouchTarget)
            .onFocusChanged { focused = it.isFocused }
            .focusProperties { canFocus = true }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClickLabel = onClickLabel,
                onClick = onClick
            )
            .semantics {
                contentDescription = onClickLabel
                if (description.isNotEmpty()) stateDescription = description
            },
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f),
            shape = RoundedCornerShape(MarinerRadius.small),
            border = if (focused) {
                BorderStroke(MarinerSpacing.xs, MarinerPalette.PortLight)
            } else {
                null
            },
            color = MarinerPalette.MaritimeInner
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                MarinerRemoteImage(
                    path = artworkPath,
                    contentDescription = artworkDescription,
                    rendition = MarinerImageRendition.Card,
                    contentScale = TvWideArtwork,
                    modifier = Modifier.fillMaxSize()
                )
                if (clampedProgress != null) {
                    LinearProgressIndicator(
                        progress = { clampedProgress },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(MarinerSpacing.xs)
                            .semantics {
                                progressBarRangeInfo = ProgressBarRangeInfo(
                                    clampedProgress,
                                    0f..1f
                                )
                            },
                        color = MarinerPalette.PortLight,
                        trackColor = MarinerPalette.SurfaceContainerHigh
                    )
                }
            }
        }
        Column(
            modifier = Modifier.fillMaxWidth().height(slots.title + slots.metadata)
        ) {
            Text(
                text = title,
                style = titleStyle,
                color = MarinerPalette.OnSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            MetadataRow(
                subtitle = subtitleLine,
                metadata = metadataLine,
                style = metadataStyle,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(slots.metadata)
            )
        }
    }
}

private data class TvMediaCardTextSlots(val title: Dp, val metadata: Dp)

@Composable
private fun rememberTvMediaCardTextSlots(
    title: String,
    subtitle: String,
    metadata: String,
    titleStyle: TextStyle,
    metadataStyle: TextStyle
): TvMediaCardTextSlots {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val textMeasurer = rememberTextMeasurer()
    val titleSample = title.ifEmpty { " " }
    return remember(
        titleSample,
        subtitle,
        metadata,
        titleStyle,
        metadataStyle,
        density,
        layoutDirection,
        textMeasurer
    ) {
        val titleHeight = textMeasurer.measure(
            text = "$titleSample\n$titleSample",
            style = titleStyle,
            overflow = TextOverflow.Ellipsis,
            maxLines = 2
        ).size.height
        val metadataSamples = buildList {
            if (subtitle.isNotEmpty()) add(subtitle)
            if (metadata.isNotEmpty()) add(metadata)
        }
        val metadataHeight = if (metadataSamples.isEmpty()) {
            textMeasurer.measure(
                text = titleSample,
                style = metadataStyle,
                overflow = TextOverflow.Ellipsis,
                maxLines = 1
            ).size.height
        } else {
            metadataSamples.maxOf { sample ->
                textMeasurer.measure(
                    text = sample,
                    style = metadataStyle,
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 1
                ).size.height
            }
        }
        with(density) {
            TvMediaCardTextSlots(
                title = titleHeight.toDp(),
                metadata = metadataHeight.toDp()
            )
        }
    }
}

@Composable
private fun MetadataRow(
    subtitle: String,
    metadata: String,
    style: TextStyle,
    modifier: Modifier = Modifier
) {
    Layout(
        modifier = modifier,
        content = {
            if (subtitle.isNotEmpty()) {
                MetadataText(text = subtitle, style = style)
            }
            if (metadata.isNotEmpty()) {
                MetadataText(text = metadata, style = style)
            }
        }
    ) { measurables, constraints ->
        val gap = MarinerSpacing.sm.roundToPx()
        val intrinsicHeight = if (constraints.hasBoundedHeight) {
            constraints.maxHeight
        } else {
            Constraints.Infinity
        }
        val naturalWidths = measurables.map { it.maxIntrinsicWidth(intrinsicHeight) }
        val maxWidth = if (constraints.hasBoundedWidth) {
            constraints.maxWidth
        } else {
            naturalWidths.sum() + gap * (naturalWidths.size - 1).coerceAtLeast(0)
        }
        val widths = allocateMetadataWidths(
            naturalWidths = naturalWidths,
            availableWidth = maxWidth,
            gap = gap
        )
        val placeables = measurables.mapIndexed { index, measurable ->
            measurable.measure(Constraints(maxWidth = widths[index].coerceAtLeast(0)))
        }
        val rowHeight = if (constraints.hasBoundedHeight) {
            constraints.maxHeight
        } else {
            placeables.maxOfOrNull { it.height } ?: 0
        }
        layout(maxWidth, rowHeight) {
            var x = 0
            placeables.forEachIndexed { index, placeable ->
                if (index > 0) x += gap
                val y = ((rowHeight - placeable.height) / 2).coerceAtLeast(0)
                placeable.placeRelative(x, y)
                x += placeable.width
            }
        }
    }
}

@Composable
private fun MetadataText(text: String, style: TextStyle) {
    Text(
        text = text,
        style = style,
        color = MarinerPalette.OnSurfaceVariant,
        minLines = 1,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

/**
 * Allocates the single metadata line between subtitle and metadata. When both
 * fit they keep their measured widths; when text overflows, a short entry
 * keeps its natural width and the longer entry receives the remainder. With
 * [prioritizedIndex] set, that entry keeps its complete natural width (up to
 * the available row width) and the other entry is hidden when both cannot fit.
 */
internal fun allocateMetadataWidths(
    naturalWidths: List<Int>,
    availableWidth: Int,
    gap: Int,
    prioritizedIndex: Int? = null
): List<Int> {
    if (naturalWidths.isEmpty()) return emptyList()
    val usable = (availableWidth - gap * (naturalWidths.size - 1)).coerceAtLeast(0)
    if (naturalWidths.size == 1) {
        return listOf(naturalWidths.single().coerceAtMost(usable))
    }
    val first = naturalWidths[0]
    val second = naturalWidths[1]
    val total = first + second
    if (total <= usable) return listOf(first, second)
    if (prioritizedIndex != null && prioritizedIndex in 0..1) {
        return naturalWidths.mapIndexed { index, natural ->
            if (index == prioritizedIndex) {
                natural.coerceAtMost(availableWidth.coerceAtLeast(0))
            } else {
                0
            }
        }
    }
    val half = usable / 2
    return when {
        first <= half -> listOf(first, usable - first)
        second <= half -> listOf(usable - second, second)
        total > 0 -> {
            val firstShare = ((usable.toLong() * first) / total).toInt()
            listOf(firstShare, usable - firstShare)
        }
        else -> listOf(half, usable - half)
    }
}
