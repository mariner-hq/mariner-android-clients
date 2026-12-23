package blue.mariner.mariner.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.playback.party.PartySummary
import blue.mariner.mariner.party.PartyArtworkPlaceholder
import blue.mariner.mariner.party.PartyAvatar
import blue.mariner.mariner.party.PartyBadge

internal data class HomeMediaRail(
    val key: String,
    val title: String,
    val cards: List<HomeCard> = emptyList(),
    val rows: List<HomeLibraryRowUi> = emptyList(),
    val wide: Boolean = false
)

@Composable
internal fun PartySpotlightCard(room: PartySummary, onOpen: () -> Unit) {
    val creator = room.createdByName.trim().ifEmpty {
        stringResource(R.string.party_unknownCreator)
    }
    val watching = stringResource(R.string.party_watchingFormat, room.seatCount)
    val startedBy = stringResource(R.string.party_startedByFormat, creator)
    val shape = RoundedCornerShape(MarinerRadius.large)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(role = Role.Button, onClick = onOpen)
            .semantics(mergeDescendants = true) {}
            .padding(vertical = MarinerSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        Text(
            text = stringResource(R.string.party_activeRoom),
            style = MaterialTheme.typography.labelLarge,
            color = MarinerPalette.Accent,
            modifier = Modifier.semantics { heading() }
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PartyArtworkPlaceholder(
                modifier = Modifier.size(
                    width = MarinerSpacing.minTouchTarget * 1.5f,
                    height = MarinerSpacing.minTouchTarget * 2f
                ),
                posterUrl = room.posterUrl
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
            ) {
                Text(
                    text = room.itemTitle.trim().ifEmpty {
                        stringResource(R.string.detail_untitled)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = MarinerPalette.TextFoam
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PartyAvatar(name = creator, avatarKey = room.createdByAvatarKey)
                    Text(
                        text = startedBy,
                        style = MaterialTheme.typography.bodySmall,
                        color = MarinerPalette.TextMuted
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PartyBadge(live = room.isLive)
                    Text(
                        text = watching,
                        style = MaterialTheme.typography.bodySmall,
                        color = MarinerPalette.TextMuted
                    )
                }
            }
        }
    }
}

@Composable
internal fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        color = MarinerPalette.OnSurface,
        modifier = Modifier.semantics { heading() }
    )
}

internal fun LazyListScope.homeMediaRailItems(
    rail: HomeMediaRail,
    viewportHeight: Dp,
    posterWidth: Dp,
    horizontalPadding: Dp,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit
) {
    if (rail.rows.isEmpty()) {
        item(key = "rail-${rail.key}") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPadding)
            ) {
                HomeMediaRailSection(
                    rail = rail,
                    viewportHeight = viewportHeight,
                    posterWidth = posterWidth,
                    onOpenItem = onOpenItem,
                    onOpenShow = onOpenShow
                )
            }
        }
        return
    }
    val rowKeys = homeItemKeys("rail-${rail.key}-row", rail.rows.map { it.libraryId })
    item(key = "rail-${rail.key}-title") {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding)
        ) {
            SectionTitle(text = rail.title)
        }
    }
    itemsIndexed(
        items = rail.rows,
        key = { index, _ -> rowKeys[index] }
    ) { _, row ->
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding)
        ) {
            HomeRecentlyAddedRow(
                row = row,
                posterWidth = posterWidth,
                onOpenItem = onOpenItem,
                onOpenShow = onOpenShow
            )
        }
    }
}

@Composable
private fun HomeMediaRailSection(
    rail: HomeMediaRail,
    viewportHeight: Dp,
    posterWidth: Dp,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit
) {
    val cardKeys = homeItemKeys("${rail.key}-card", rail.cards.map { it.id })
    val density = LocalDensity.current
    val sectionTitleHeight = with(density) {
        MaterialTheme.typography.titleLarge.lineHeight.toDp()
    }
    val cardTitleHeight = with(density) {
        MaterialTheme.typography.titleMedium.lineHeight.toDp()
    }
    Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)) {
        SectionTitle(text = rail.title)
        if (rail.wide) {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val cardWidth = wideRailCardWidth(
                    maxWidth = maxWidth,
                    viewportHeight = viewportHeight,
                    sectionTitleHeight = sectionTitleHeight,
                    cardTitleHeight = cardTitleHeight
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)) {
                    itemsIndexed(
                        items = rail.cards,
                        key = { index, _ -> cardKeys[index] }
                    ) { _, card ->
                        HomeWideCard(
                            card = card,
                            width = cardWidth,
                            onOpenItem = onOpenItem,
                            onOpenShow = onOpenShow
                        )
                    }
                }
            }
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)) {
                itemsIndexed(
                    items = rail.cards,
                    key = { index, _ -> cardKeys[index] }
                ) { _, card ->
                    HomePosterCard(
                        card = card,
                        width = posterWidth,
                        onOpenItem = onOpenItem,
                        onOpenShow = onOpenShow
                    )
                }
            }
        }
    }
}

private fun wideRailCardWidth(
    maxWidth: Dp,
    viewportHeight: Dp,
    sectionTitleHeight: Dp,
    cardTitleHeight: Dp
): Dp {
    val widthCap = minOf(maxWidth * 0.86f, MarinerSpacing.minTouchTarget * 7.5f)
    val reservedHeight = MarinerSpacing.sm + sectionTitleHeight + MarinerSpacing.sm +
        MarinerSpacing.sm + cardTitleHeight + MarinerSpacing.xs
    val heightCapDp = (viewportHeight - reservedHeight)
        .coerceAtLeast(MarinerSpacing.minTouchTarget * 2f)
    val heightCapWidth = heightCapDp * 16f / 9f
    return minOf(widthCap, heightCapWidth.coerceAtLeast(MarinerSpacing.minTouchTarget * 5f))
}
