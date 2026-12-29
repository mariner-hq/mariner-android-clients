package blue.mariner.mariner.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.em
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.playback.party.PartySummary
import blue.mariner.mariner.party.PartyArtworkPlaceholder
import blue.mariner.mariner.party.PartyAvatar
import blue.mariner.mariner.party.PartyBadge

private const val PARTY_EYEBROW_TRACKING_EM = 0.12f
private const val PARTY_CARD_BORDER_ALPHA = 0.3f
private val PartyPosterWidth = MarinerSpacing.minTouchTarget * 1.25f
private val PartyPosterHeight = MarinerSpacing.minTouchTarget * 1.875f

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
            .background(MarinerPalette.SurfaceContainer)
            .border(
                width = MarinerSpacing.xs / 4,
                color = MarinerPalette.OutlineVariant.copy(alpha = PARTY_CARD_BORDER_ALPHA),
                shape = shape
            )
            .clickable(role = Role.Button, onClick = onOpen)
            .semantics(mergeDescendants = true) {}
            .padding(MarinerSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        Text(
            text = stringResource(R.string.party_activeRoom),
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = PARTY_EYEBROW_TRACKING_EM.em
            ),
            color = MarinerPalette.PortLight,
            modifier = Modifier.semantics { heading() }
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PartyArtworkPlaceholder(
                modifier = Modifier.size(
                    width = PartyPosterWidth,
                    height = PartyPosterHeight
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
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.SemiBold
                    ),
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
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        color = MarinerPalette.TextFoam,
        modifier = Modifier.semantics { heading() }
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
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPadding)
            ) {
                HomeMediaRailSection(
                    rail = rail,
                    posterWidth = posterWidth,
                    onOpenItem = onOpenItem,
                    onOpenShow = onOpenShow,
                    onPlay = onPlay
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
    posterWidth: Dp,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    onPlay: (String, String) -> Unit
) {
    val cardKeys = homeItemKeys("${rail.key}-card", rail.cards.map { it.id })
    Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)) {
        SectionTitle(text = rail.title)
        if (rail.wide) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)) {
                itemsIndexed(
                    items = rail.cards,
                    key = { index, _ -> cardKeys[index] }
                ) { _, card ->
                    HomeWideCard(
                        card = card,
                        width = HomeLayoutMetrics.wideRailCardWidth,
                        onOpenItem = onOpenItem,
                        onOpenShow = onOpenShow,
                        onPlay = onPlay
                    )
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
