package blue.mariner.mariner.party

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import blue.mariner.mariner.R
import blue.mariner.mariner.account.AvatarCatalog
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerRemoteImage
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.playback.party.PartyChatKind
import blue.mariner.mariner.core.playback.party.PartyChatMessage
import blue.mariner.mariner.core.playback.party.PartyReactionBurst

internal fun partyInitials(name: String): String {
    val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.take(2)
    val letters = parts.mapNotNull { it.firstOrNull()?.uppercaseChar() }.joinToString("")
    return letters.ifEmpty { "?" }
}

@Composable
internal fun PartyAvatar(
    name: String,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    avatarKey: String? = null
) {
    val avatarSize = if (compact) {
        MarinerSpacing.minTouchTarget * 0.5f
    } else {
        MarinerSpacing.minTouchTarget
    }
    val path = AvatarCatalog.pathFor(avatarKey)
    Surface(
        modifier = modifier
            .size(avatarSize)
            .clip(CircleShape)
            .clearAndSetSemantics {},
        shape = CircleShape,
        color = MarinerPalette.SurfaceContainerHigh,
        border = BorderStroke(
            width = MarinerSpacing.xs / 2,
            color = MarinerPalette.OutlineVariant
        )
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (path != null) {
                MarinerRemoteImage(
                    path = path,
                    contentDescription = null,
                    rendition = MarinerImageRendition.Avatar,
                    modifier = Modifier.fillMaxSize(),
                    placeholder = {
                        Text(
                            text = partyInitials(name),
                            style = MaterialTheme.typography.labelMedium,
                            color = MarinerPalette.TextFoam,
                            textAlign = TextAlign.Center
                        )
                    }
                )
            } else {
                Text(
                    text = partyInitials(name),
                    style = MaterialTheme.typography.labelMedium,
                    color = MarinerPalette.TextFoam,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
internal fun PartyBadge(live: Boolean, modifier: Modifier = Modifier) {
    val label = stringResource(if (live) R.string.party_live else R.string.party_lobby)
    val container = if (live) {
        MarinerPalette.PortLightActionContainer
    } else {
        MarinerPalette.SurfaceContainerHigh
    }
    val content = if (live) {
        MarinerPalette.PortLightActionContent
    } else {
        MarinerPalette.TextFoam
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(MarinerRadius.small),
        color = container,
        contentColor = content
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(
                horizontal = MarinerSpacing.sm,
                vertical = MarinerSpacing.xs / 2
            )
        )
    }
}

@Composable
internal fun PartyArtworkPlaceholder(modifier: Modifier = Modifier, posterUrl: String? = null) {
    val path = posterUrl?.trim()?.takeIf(String::isNotEmpty)
    val description = if (path == null) {
        stringResource(R.string.home_noPosterDescription)
    } else {
        null
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(MarinerRadius.medium),
        color = MarinerPalette.MaritimeInner,
        border = BorderStroke(
            width = MarinerSpacing.xs / 2,
            color = MarinerPalette.OutlineVariant
        )
    ) {
        MarinerRemoteImage(
            path = path,
            contentDescription = description,
            rendition = MarinerImageRendition.Card,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
internal fun PartyReactionFlyOver(
    reactions: List<PartyReactionBurst>,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    if (reducedMotion || reactions.isEmpty()) return
    Row(
        modifier = modifier
            .testTag("party-reaction-flyover")
            .clip(RoundedCornerShape(MarinerRadius.large))
            .background(MarinerPalette.SurfaceContainerLow)
            .padding(horizontal = MarinerSpacing.md, vertical = MarinerSpacing.sm)
            .clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        reactions.forEach { reaction ->
            Text(
                text = reaction.emoji,
                style = MaterialTheme.typography.headlineMedium,
                color = MarinerPalette.TextFoam
            )
        }
    }
}

@Composable
internal fun PartyNoticeRow(text: String, modifier: Modifier = Modifier, error: Boolean = false) {
    val tint = if (error) MarinerPalette.Error else MarinerPalette.Warning
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(MarinerRadius.medium),
        color = MarinerPalette.SurfaceContainerLow,
        border = BorderStroke(MarinerSpacing.xs / 2, tint)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (error) MarinerPalette.Error else MarinerPalette.TextFoam,
            modifier = Modifier.padding(MarinerSpacing.md)
        )
    }
}

@Composable
internal fun PartySectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        color = MarinerPalette.TextFoam,
        modifier = modifier.semantics { heading() }
    )
}

@Composable
internal fun PartyChatMessageRow(
    message: PartyChatMessage,
    viewerId: String,
    modifier: Modifier = Modifier
) {
    val mine = message.userId == viewerId
    val name = if (mine) stringResource(R.string.party_you) else message.displayName
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MarinerRadius.medium))
            .background(MarinerPalette.SurfaceContainer)
            .padding(MarinerSpacing.sm)
            .semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
        verticalAlignment = Alignment.Top
    ) {
        PartyAvatar(name = message.displayName, avatarKey = message.avatarKey)
        if (message.kind == PartyChatKind.Reaction) {
            Text(
                text = stringResource(
                    R.string.party_chatReactedLineFormat,
                    name,
                    message.body
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.TextFoam
            )
        } else {
            androidx.compose.foundation.layout.Column(
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
            ) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (mine) {
                        MarinerPalette.TextMuted
                    } else {
                        MarinerPalette.PortLightForeground
                    }
                )
                Text(
                    text = message.body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.TextFoam
                )
            }
        }
    }
}
