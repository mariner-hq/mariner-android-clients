package blue.mariner.mariner.party

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing

/** Keep the same room identity from the party list through the lobby. */
@Composable
internal fun PartyRoomHeader(
    title: String,
    posterUrl: String?,
    creator: String,
    avatarKey: String?,
    live: Boolean,
    watching: Int?,
    modifier: Modifier = Modifier,
    isHeading: Boolean = false
) {
    val stacked = LocalDensity.current.fontScale >= 1.3f
    val name = creator.trim().ifEmpty { stringResource(R.string.party_unknownCreator) }
    val width = MarinerSpacing.minTouchTarget * if (stacked) 1f else 1.5f
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            PartyArtworkPlaceholder(
                modifier = Modifier.size(width, width * 1.5f),
                posterUrl = posterUrl
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                if (!stacked) RoomTitle(title, isHeading)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
                    verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    PartyBadge(live)
                    if (watching != null) {
                        Text(
                            text = stringResource(R.string.party_watchingFormat, watching),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MarinerPalette.OnSurfaceVariant
                        )
                    }
                }
                if (!stacked) RoomCreator(name, avatarKey)
            }
        }
        if (stacked) {
            RoomTitle(title, isHeading)
            RoomCreator(name, avatarKey)
        }
    }
}

@Composable
private fun RoomTitle(title: String, isHeading: Boolean) {
    Text(
        text = title.trim().ifEmpty { stringResource(R.string.detail_untitled) },
        style = if (isHeading) {
            MaterialTheme.typography.headlineMedium
        } else {
            MaterialTheme.typography.titleLarge
        },
        color = MarinerPalette.OnSurface,
        modifier = Modifier.fillMaxWidth().semantics { if (isHeading) heading() }
    )
}

@Composable
private fun RoomCreator(name: String, avatarKey: String?) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PartyAvatar(
            name = name,
            avatarKey = avatarKey,
            compact = LocalDensity.current.fontScale < 1.3f
        )
        Text(
            text = stringResource(R.string.party_startedByFormat, name),
            style = MaterialTheme.typography.bodyMedium,
            color = MarinerPalette.OnSurfaceVariant
        )
    }
}
