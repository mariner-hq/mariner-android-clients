package blue.mariner.mariner.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerRemoteImage
import blue.mariner.mariner.core.design.MarinerSpacing

/** Compact Home invitation to start a watch party for an eligible item. */
@Composable
internal fun HomePartyInviteCard(
    invite: HomeTogetherInvite,
    busy: Boolean,
    errorMessage: String?,
    onStartParty: () -> Unit,
    modifier: Modifier = Modifier
) {
    val title = invite.title.trim().ifEmpty { stringResource(R.string.detail_untitled) }
    val sourceLabel = when (invite.source) {
        HomeTogetherSource.ContinueWatching -> stringResource(R.string.home_continueWatching)
        HomeTogetherSource.UpNext -> stringResource(R.string.home_upNext)
        HomeTogetherSource.Featured -> stringResource(R.string.home_featured)
    }
    val contextText = listOfNotNull(
        sourceLabel,
        invite.subtitle?.trim()?.takeIf {
            it.isNotEmpty()
        }
    )
        .joinToString(stringResource(R.string.common_listSeparator))
    val buttonText = if (busy) {
        stringResource(R.string.party_startingParty)
    } else {
        stringResource(R.string.party_startParty)
    }
    val startDescription = if (busy) {
        stringResource(R.string.party_startingPartyFor, title)
    } else {
        stringResource(R.string.party_startPartyFor, title)
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(MarinerRadius.large),
        color = MarinerPalette.SurfaceContainerLow,
        border = BorderStroke(
            width = MarinerSpacing.xs / 2,
            color = MarinerPalette.OutlineVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(MarinerSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            Text(
                text = stringResource(R.string.party_watchTogether),
                style = MaterialTheme.typography.labelLarge,
                color = MarinerPalette.Accent,
                modifier = Modifier.semantics { heading() }
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    modifier = Modifier.size(MarinerSpacing.minTouchTarget * 1.5f),
                    shape = RoundedCornerShape(MarinerRadius.medium),
                    color = MarinerPalette.MaritimeInner,
                    border = BorderStroke(
                        width = MarinerSpacing.xs / 2,
                        color = MarinerPalette.OutlineVariant
                    )
                ) {
                    MarinerRemoteImage(
                        path = invite.posterPath,
                        contentDescription = null,
                        rendition = MarinerImageRendition.Card,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MarinerPalette.TextFoam
                    )
                    Text(
                        text = contextText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MarinerPalette.TextMuted
                    )
                }
            }
            MarinerPrimaryButton(
                text = buttonText,
                onClick = onStartParty,
                enabled = !busy,
                loading = busy,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics {
                        contentDescription = startDescription
                        if (busy) stateDescription = buttonText
                        liveRegion = LiveRegionMode.Polite
                    }
            )
            errorMessage?.takeIf { it.isNotBlank() }?.let { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MarinerPalette.Error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
        }
    }
}
