package blue.mariner.mariner.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.playback.party.PartySummary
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
    HomeTogetherFeature(
        heading = stringResource(R.string.party_activeRoom),
        title = room.itemTitle.trim().ifEmpty { stringResource(R.string.detail_untitled) },
        posterPath = room.posterUrl,
        actionLabel = stringResource(R.string.detail_open),
        modifier = Modifier
            .clip(RoundedCornerShape(MarinerRadius.medium))
            .clickable(role = Role.Button, onClick = onOpen)
            .semantics(mergeDescendants = true) {}
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PartyAvatar(name = creator, avatarKey = room.createdByAvatarKey)
            Text(
                text = startedBy,
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.OnSurfaceVariant
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)) {
            PartyBadge(live = room.isLive)
            Text(
                text = watching,
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.OnSurfaceVariant
            )
        }
    }
}

@Composable
internal fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        color = MarinerPalette.TextFoam,
        modifier = modifier.semantics { heading() }
    )
}

internal fun LazyListScope.homeMediaRailItems(
    rail: HomeMediaRail,
    posterWidth: Dp,
    horizontalPadding: Dp,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    onPlay: (String, String) -> Unit
) {
    if (rail.rows.isEmpty()) {
        item(key = "rail-${rail.key}") {
            HomeMediaRailSection(
                rail = rail,
                horizontalPadding = horizontalPadding,
                posterWidth = posterWidth,
                onOpenItem = onOpenItem,
                onOpenShow = onOpenShow,
                onPlay = onPlay
            )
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
    horizontalPadding: Dp,
    posterWidth: Dp,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    onPlay: (String, String) -> Unit
) {
    val cardKeys = homeItemKeys("${rail.key}-card", rail.cards.map { it.id })
    Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)) {
        Box(Modifier.padding(horizontal = horizontalPadding)) {
            SectionTitle(text = rail.title)
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = horizontalPadding),
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            itemsIndexed(
                items = rail.cards,
                key = { index, _ -> cardKeys[index] }
            ) { _, card ->
                if (rail.wide) {
                    HomeWideCard(
                        card = card,
                        width = HomeLayoutMetrics.wideRailCardWidth,
                        onOpenItem = onOpenItem,
                        onOpenShow = onOpenShow,
                        onPlay = onPlay
                    )
                } else {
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
