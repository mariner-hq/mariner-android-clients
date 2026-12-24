package blue.mariner.mariner.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerIconGlyph
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerRemoteImage
import blue.mariner.mariner.core.design.MarinerSpacing

private val InvitePosterWidth = MarinerSpacing.minTouchTarget * 1.25f
private val InvitePosterHeight = MarinerSpacing.minTouchTarget * 1.875f
private const val INVITE_EYEBROW_TRACKING_EM = 0.12f
private const val INVITE_BORDER_ALPHA = 0.3f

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
        listOfNotNull(
            sourceLabel,
            invite.subtitle?.trim()?.takeIf {
                it.isNotEmpty()
            }
        )
            .joinToString(stringResource(R.string.common_listSeparator))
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
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(MarinerRadius.large),
        color = MarinerPalette.SurfaceContainer,
        border = BorderStroke(
            width = MarinerSpacing.xs / 4,
            color = MarinerPalette.OutlineVariant.copy(alpha = INVITE_BORDER_ALPHA)
        )
    ) {
        Column(
            modifier = Modifier.padding(MarinerSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            Text(
                text = stringResource(R.string.party_watchTogether),
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = INVITE_EYEBROW_TRACKING_EM.em
                ),
                color = MarinerPalette.PortLight,
                modifier = Modifier.semantics { heading() }
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(width = InvitePosterWidth, height = InvitePosterHeight)
                        .clip(RoundedCornerShape(MarinerRadius.medium))
                        .background(MarinerPalette.MaritimeInner)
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
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = MarinerPalette.TextFoam
                    )
                    contextText?.let { context ->
                        Text(
                            text = context,
                            style = MaterialTheme.typography.bodySmall,
                            color = MarinerPalette.TextMuted
                        )
                    }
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
}
