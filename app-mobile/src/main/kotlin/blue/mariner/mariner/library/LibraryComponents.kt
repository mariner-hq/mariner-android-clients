package blue.mariner.mariner.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerIconGlyph
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerRemoteImage
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.home.HomeLibraryUi

/** Shared measured metrics for the adaptive mobile Library hub. */
internal object LibraryLayoutMetrics {
    private const val COVER_ASPECT_RATIO = 16f / 9f
    private const val MAX_LIBRARY_COLUMNS = 4
    private const val MAX_DISCOVER_COLUMNS = 3
    private const val MAX_TEXT_WIDTH_SCALE = 1.5f
    private const val MAX_COVER_HEIGHT_TARGETS = 5f

    private val minCoverWidth: Dp = MarinerSpacing.minTouchTarget * 4f + MarinerSpacing.sm
    private val minDiscoverWidth: Dp = MarinerSpacing.minTouchTarget * 2.75f

    val coverScrimFade: Dp = MarinerSpacing.xxl + MarinerSpacing.sm
    val coverScrimGuard: Dp = MarinerSpacing.xs

    fun horizontalPadding(viewportWidth: Dp): Dp =
        if (viewportWidth >= MarinerSpacing.navigationRailMinWidth) {
            MarinerSpacing.xxl
        } else {
            MarinerSpacing.lg
        }

    fun gridGap(viewportWidth: Dp): Dp =
        if (viewportWidth >= MarinerSpacing.navigationRailMinWidth) {
            MarinerSpacing.lg
        } else {
            MarinerSpacing.md
        }

    fun libraryColumns(viewportWidth: Dp, horizontalPadding: Dp, fontScale: Float): Int {
        val available = (viewportWidth - horizontalPadding * 2).coerceAtLeast(0.dp)
        val gap = gridGap(viewportWidth)
        val minWidth = minCoverWidth * scaledTextWidth(fontScale)
        val columns = ((available + gap) / (minWidth + gap)).toInt()
        return columns.coerceIn(1, MAX_LIBRARY_COLUMNS)
    }

    fun discoverColumns(contentWidth: Dp, gap: Dp, fontScale: Float): Int {
        val minWidth = minDiscoverWidth * scaledTextWidth(fontScale)
        val columns = ((contentWidth + gap) / (minWidth + gap)).toInt()
        return columns.coerceIn(1, MAX_DISCOVER_COLUMNS)
    }

    fun coverMinHeight(width: Dp): Dp = minOf(
        width / COVER_ASPECT_RATIO,
        MarinerSpacing.minTouchTarget * MAX_COVER_HEIGHT_TARGETS
    )

    private fun scaledTextWidth(fontScale: Float): Float =
        fontScale.coerceIn(1f, MAX_TEXT_WIDTH_SCALE)
}

/**
 * Builds the vertical scrim stops for a cover from the semantic
 * [MarinerPalette.OverlayScrim] token. Everything from the guard area above
 * the measured text block to the card bottom stays at the token's protective
 * alpha, so every wrapped or scaled text line is covered.
 */
internal fun libraryCoverScrimStops(
    scrim: Color,
    totalHeight: Float,
    textTop: Float,
    fadeSpan: Float,
    guard: Float
): List<Pair<Float, Color>> {
    if (totalHeight <= 0f) return emptyList()
    val clear = scrim.copy(alpha = 0f)
    val protected = scrim
    val protectedStart = (textTop - guard.coerceAtLeast(0f)).coerceIn(0f, totalHeight)
    if (protectedStart <= 0f) {
        return listOf(0f to protected, 1f to protected)
    }
    val fadeStart = (protectedStart - fadeSpan.coerceAtLeast(0f))
        .coerceIn(0f, protectedStart)
    val endFraction = (protectedStart / totalHeight).coerceAtMost(1f)
    val startFraction = (fadeStart / totalHeight).coerceIn(0f, endFraction)
    val stops = mutableListOf(0f to clear)
    if (startFraction > 0f && startFraction < endFraction) {
        stops += startFraction to clear
    }
    stops += endFraction to protected
    if (endFraction < 1f) {
        stops += 1f to protected
    }
    return stops
}

@Composable
internal fun LibrarySectionHeading(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        color = MarinerPalette.OnSurface,
        modifier = modifier.semantics { heading() }
    )
}

@Composable
internal fun LibraryCoverCard(
    library: HomeLibraryUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(MarinerRadius.large)
    val separator = stringResource(R.string.common_listSeparator)
    val openLabel = stringResource(R.string.browse_openDescription, library.name)
    val metadata = listOf(library.typeLabel, library.itemCountLabel)
        .filter { it.isNotBlank() }
        .joinToString(separator)
    val coverPath = library.coverPath
    val scrim = MarinerPalette.OverlayScrim
    val contentColor = MarinerPalette.OnMedia
    val density = LocalDensity.current
    var textHeightPx by remember { mutableIntStateOf(0) }
    val fadeSpanPx = with(density) { LibraryLayoutMetrics.coverScrimFade.toPx() }
    val guardPx = with(density) { LibraryLayoutMetrics.coverScrimGuard.toPx() }
    val bottomPaddingPx = with(density) { MarinerSpacing.md.toPx() }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = MarinerSpacing.minTouchTarget)
            .testTag("library-cover")
            .clip(shape)
            .clickable(
                role = Role.Button,
                onClickLabel = openLabel,
                onClick = onClick
            )
            .semantics(mergeDescendants = true) {},
        shape = shape,
        color = MarinerPalette.SurfaceContainerLow,
        border = BorderStroke(
            width = MarinerSpacing.xs / 2f,
            color = MarinerPalette.OutlineVariant
        )
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val minHeight = LibraryLayoutMetrics.coverMinHeight(maxWidth)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = minHeight)
            ) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(MarinerPalette.MaritimeInner)
                ) {
                    MarinerRemoteImage(
                        path = coverPath,
                        contentDescription = null,
                        rendition = if (coverPath != null) {
                            MarinerImageRendition.Backdrop
                        } else {
                            MarinerImageRendition.Card
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .drawBehind {
                            val textTop = (size.height - bottomPaddingPx - textHeightPx)
                                .coerceAtLeast(0f)
                            val stops = libraryCoverScrimStops(
                                scrim = scrim,
                                totalHeight = size.height,
                                textTop = textTop,
                                fadeSpan = fadeSpanPx,
                                guard = guardPx
                            )
                            if (stops.isNotEmpty()) {
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        colorStops = stops.toTypedArray()
                                    )
                                )
                            }
                        }
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(MarinerSpacing.md)
                        .onSizeChanged { textHeightPx = it.height },
                    verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
                ) {
                    Text(
                        text = library.name,
                        style = MaterialTheme.typography.titleLarge,
                        color = contentColor
                    )
                    if (metadata.isNotEmpty()) {
                        Text(
                            text = metadata,
                            style = MaterialTheme.typography.bodySmall,
                            color = contentColor
                        )
                    }
                }
            }
        }
    }
}

private data class LibraryDestination(
    val icon: MarinerIcon,
    val label: String,
    val actionDescription: String,
    val onClick: () -> Unit
)

@Composable
internal fun LibraryDiscoverGrid(
    columns: Int,
    gap: Dp,
    onOpenFavorites: () -> Unit,
    onOpenCollections: () -> Unit,
    onOpenSmartPlaylists: () -> Unit,
    onOpenGenres: () -> Unit,
    onOpenPeople: () -> Unit,
    onOpenParties: () -> Unit,
    modifier: Modifier = Modifier
) {
    val destinations = listOf(
        LibraryDestination(
            icon = MarinerIcon.Favorites,
            label = stringResource(R.string.favorites_title),
            actionDescription = stringResource(R.string.home_openFavorites),
            onClick = onOpenFavorites
        ),
        LibraryDestination(
            icon = MarinerIcon.Collections,
            label = stringResource(R.string.collections_title),
            actionDescription = stringResource(R.string.home_openCollections),
            onClick = onOpenCollections
        ),
        LibraryDestination(
            icon = MarinerIcon.SmartPlaylists,
            label = stringResource(R.string.smartPlaylists_title),
            actionDescription = stringResource(R.string.home_openSmartPlaylists),
            onClick = onOpenSmartPlaylists
        ),
        LibraryDestination(
            icon = MarinerIcon.Genres,
            label = stringResource(R.string.genres_title),
            actionDescription = stringResource(R.string.home_openGenres),
            onClick = onOpenGenres
        ),
        LibraryDestination(
            icon = MarinerIcon.People,
            label = stringResource(R.string.people_title),
            actionDescription = stringResource(R.string.home_openPeople),
            onClick = onOpenPeople
        ),
        LibraryDestination(
            icon = MarinerIcon.Parties,
            label = stringResource(R.string.party_title),
            actionDescription = stringResource(R.string.party_openParties),
            onClick = onOpenParties
        )
    )
    val safeColumns = columns.coerceAtLeast(1)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(gap)
    ) {
        destinations.chunked(safeColumns).forEach { rowDestinations ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(gap)
            ) {
                rowDestinations.forEach { destination ->
                    LibraryDestinationTile(
                        destination = destination,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
                repeat(safeColumns - rowDestinations.size) {
                    Spacer(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryDestinationTile(destination: LibraryDestination, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(MarinerRadius.large)
    val accessibleName = if (
        destination.actionDescription.contains(destination.label, ignoreCase = true)
    ) {
        destination.actionDescription
    } else {
        listOf(destination.label, destination.actionDescription).joinToString(
            stringResource(R.string.common_listSeparator)
        )
    }
    Surface(
        modifier = modifier
            .heightIn(min = MarinerSpacing.minTouchTarget)
            .testTag("library-discover-destination")
            .clip(shape)
            .clickable(role = Role.Button, onClick = destination.onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = accessibleName
            },
        shape = shape,
        color = MarinerPalette.SurfaceContainerLow,
        border = BorderStroke(
            width = MarinerSpacing.xs / 2f,
            color = MarinerPalette.OutlineVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(MarinerSpacing.md),
            horizontalAlignment = Alignment.Start
        ) {
            Box(
                modifier = Modifier
                    .size(MarinerSpacing.minTouchTarget - MarinerSpacing.xs)
                    .clip(RoundedCornerShape(MarinerRadius.small))
                    .background(MarinerPalette.SurfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                MarinerIconGlyph(
                    icon = destination.icon,
                    modifier = Modifier.size(MarinerSpacing.xl),
                    tint = MarinerPalette.PortLight
                )
            }
            Spacer(modifier = Modifier.height(MarinerSpacing.lg))
            Text(
                text = destination.label,
                style = MaterialTheme.typography.titleMedium,
                color = MarinerPalette.OnSurface
            )
        }
    }
}
