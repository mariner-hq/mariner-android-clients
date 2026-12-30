package blue.mariner.mariner.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerIconGlyph
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing

/** Compact Home invitation to start a watch party for an eligible item. */
@Composable
internal fun HomePartyInviteCard(
    invite: HomeTogetherInvite,
    busy: Boolean,
    errorMessage: String?,
    onStartParty: () -> Unit,
    modifier: Modifier = Modifier,
    matchesLeadingMedia: Boolean = false
) {
    val title = invite.title.trim().ifEmpty { stringResource(R.string.detail_untitled) }
    val sourceLabel = when (invite.source) {
        HomeTogetherSource.ContinueWatching -> stringResource(R.string.home_continueWatching)
        HomeTogetherSource.UpNext -> stringResource(R.string.home_upNext)
        HomeTogetherSource.Featured -> stringResource(R.string.home_featured)
    }
    val contextText = if (matchesLeadingMedia) {
        null
    } else {
        distinctCaptions(title, sourceLabel, invite.subtitle)
            .joinToString(stringResource(R.string.common_listSeparator))
            .takeIf(String::isNotEmpty)
    }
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
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        HomeTogetherFeature(
            heading = stringResource(R.string.party_watchTogether),
            title = title,
            posterPath = invite.posterPath
        ) {
            contextText?.let { context ->
                Text(
                    text = context,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
        }
        HomeAccentCapsule(
            text = buttonText,
            onClick = onStartParty,
            enabled = !busy,
            loading = busy,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("home-party-invite-action")
                .semantics {
                    contentDescription = startDescription
                    if (busy) stateDescription = buttonText
                    liveRegion = LiveRegionMode.Polite
                },
            leadingIcon = { tint ->
                MarinerIconGlyph(
                    icon = MarinerIcon.Together,
                    modifier = Modifier.size(MarinerSpacing.xl),
                    contentDescription = null,
                    tint = tint
                )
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
