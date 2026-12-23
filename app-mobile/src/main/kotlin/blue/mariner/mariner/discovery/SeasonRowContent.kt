package blue.mariner.mariner.discovery

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerRemoteImage
import blue.mariner.mariner.core.design.MarinerSpacing

private val SeasonCardMinWidth = MarinerSpacing.minTouchTarget * 6.5f
private val SeasonPosterWidth = MarinerSpacing.minTouchTarget * 1.6f
private const val LARGE_TEXT_SCALE = 1.5f
private const val COMPACT_OVERVIEW_LINES = 2
private const val REGULAR_OVERVIEW_LINES = 3

/** One lazy row of keyed seasons laid out in adaptive columns. */
internal data class SeasonRow(val key: String, val items: List<KeyedItem<SeasonUi>>)

internal fun seasonColumns(availableWidth: Dp, fontScale: Float): Int = when {
    fontScale >= LARGE_TEXT_SCALE -> 1
    else -> (availableWidth / SeasonCardMinWidth).toInt().coerceIn(1, 2)
}

internal fun seasonRows(seasons: List<SeasonUi>, columns: Int): List<SeasonRow> {
    if (seasons.isEmpty()) return emptyList()
    return stableKeyedItems(prefix = "season", items = seasons) { it.id }
        .chunked(columns)
        .map { rowItems ->
            SeasonRow(
                key = "season-row-${rowItems.first().key}",
                items = rowItems
            )
        }
}

/**
 * One lazy row of poster-led season cards shared by show detail. Cards sit one
 * or two per row from measured space, keep a 2:3 artwork frame with Port Light
 * fallback and wrap title, season metadata and overview without truncating at
 * large text. Show detail hosts these rows directly in its parent LazyColumn
 * so long season lists only compose and load posters for visible rows.
 */
@Composable
internal fun SeasonRowContent(
    row: SeasonRow,
    columns: Int,
    onOpenSeason: (String) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(
            if (compact) MarinerSpacing.sm else MarinerSpacing.md
        )
    ) {
        row.items.forEach { keyed ->
            key(keyed.key) {
                SeasonCard(
                    season = keyed.value,
                    compact = compact,
                    onClick = { onOpenSeason(keyed.value.id) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
        repeat(columns - row.items.size) {
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun SeasonCard(
    season: SeasonUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val largeText = !compact && LocalDensity.current.fontScale >= LARGE_TEXT_SCALE
    val shape = RoundedCornerShape(MarinerRadius.medium)
    val cardModifier = modifier
        .fillMaxWidth()
        .heightIn(min = MarinerSpacing.minTouchTarget)
        .clip(shape)
        .background(MarinerPalette.SurfaceContainerLow)
        .border(width = MarinerSpacing.xs / 2, color = MarinerPalette.OutlineVariant, shape = shape)
        .clickable(role = Role.Button, onClick = onClick)
        .semantics(mergeDescendants = true) {}
        .padding(if (compact) MarinerSpacing.sm else MarinerSpacing.md)
        .testTag("show-detail-season")
    if (largeText) {
        Column(
            modifier = cardModifier,
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            SeasonArtwork(season = season, compact = false)
            SeasonText(
                season = season,
                largeText = true,
                compact = false,
                modifier = Modifier.fillMaxWidth()
            )
        }
    } else {
        Row(
            modifier = cardModifier,
            horizontalArrangement = Arrangement.spacedBy(
                if (compact) MarinerSpacing.sm else MarinerSpacing.md
            ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SeasonArtwork(season = season, compact = compact)
            SeasonText(
                season = season,
                largeText = false,
                compact = compact,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun SeasonText(
    season: SeasonUi,
    largeText: Boolean,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
    ) {
        Text(
            text = season.title,
            style = MaterialTheme.typography.titleMedium,
            color = MarinerPalette.OnSurface
        )
        season.subtitle?.trim()?.takeIf(String::isNotEmpty)?.let { subtitle ->
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MarinerPalette.TextMuted
            )
        }
        season.overview?.trim()?.takeIf(String::isNotEmpty)?.let { overview ->
            val maxLines = when {
                largeText -> Int.MAX_VALUE
                compact -> COMPACT_OVERVIEW_LINES
                else -> REGULAR_OVERVIEW_LINES
            }
            Text(
                text = overview,
                style = MaterialTheme.typography.bodySmall,
                color = MarinerPalette.OnSurfaceVariant,
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SeasonArtwork(season: SeasonUi, compact: Boolean) {
    val width = if (compact) MarinerSpacing.minTouchTarget else SeasonPosterWidth
    val shape = RoundedCornerShape(MarinerRadius.small)
    Box(
        modifier = Modifier
            .width(width)
            .height(width * 1.5f)
            .clip(shape)
            .background(MarinerPalette.MaritimeInner)
            .testTag("show-detail-season-poster")
    ) {
        val poster = season.posterPath?.trim()?.takeIf(String::isNotEmpty)
        val backdrop = season.backdropPath?.trim()?.takeIf(String::isNotEmpty)
        MarinerRemoteImage(
            path = season.artworkPath,
            contentDescription = null,
            rendition = if (poster == null && backdrop != null) {
                MarinerImageRendition.Backdrop
            } else {
                MarinerImageRendition.Card
            },
            modifier = Modifier.fillMaxSize()
        )
    }
}
