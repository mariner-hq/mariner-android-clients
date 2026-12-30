package blue.mariner.mariner.tv.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import blue.mariner.mariner.core.design.MarinerAccountAvatar
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.TvSignedInProfile
import blue.mariner.mariner.tv.components.TvActionButton

@Composable
internal fun TvAccountProfile(
    profile: TvSignedInProfile,
    changeFocus: FocusRequester,
    onOpenAvatarPicker: () -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = MarinerSpacing.xxl
        val minimumColumn = MarinerSpacing.minTouchTarget * 6
        val wide = maxWidth >= minimumColumn * 2 + gap &&
            LocalDensity.current.fontScale <= 1.3f
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.lg),
            maxItemsInEachRow = if (wide) 2 else 1
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
            ) {
                ProfileIdentity(profile, changeFocus, onOpenAvatarPicker)
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                ProfileDetails(profile)
            }
        }
    }
}

@Composable
private fun ProfileIdentity(
    profile: TvSignedInProfile,
    changeFocus: FocusRequester,
    onOpenAvatarPicker: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MarinerAccountAvatar(
            initials = TvAvatarCatalog.initialsFor(profile.displayName),
            avatarKey = profile.avatarKey,
            contentDescription = stringResource(
                R.string.tvAccount_avatarDescription,
                profile.displayName
            ),
            modifier = Modifier.size(MarinerSpacing.minTouchTarget * 2)
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
        ) {
            Text(
                text = profile.displayName,
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineMedium,
                color = MarinerPalette.TextFoam
            )
            FlowRow(
                modifier = Modifier.semantics(mergeDescendants = true) {},
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                Text(
                    text = stringResource(R.string.tvAccount_username),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MarinerPalette.OnSurfaceVariant
                )
                Text(
                    text = profile.username,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MarinerPalette.OnSurface
                )
            }
            if (profile.isAdmin) {
                Text(
                    text = stringResource(R.string.tvAccount_adminBadge),
                    style = MaterialTheme.typography.labelLarge,
                    color = MarinerPalette.PortLightForeground
                )
            }
        }
    }
    TvActionButton(
        text = stringResource(R.string.tvAccount_avatarChange),
        onClick = onOpenAvatarPicker,
        modifier = Modifier.focusRequester(changeFocus),
        primary = false,
        onClickLabel = stringResource(
            R.string.tvAccount_avatarChangeDescription,
            profile.displayName
        )
    )
}

@Composable
private fun ProfileDetails(profile: TvSignedInProfile) {
    AccountFact(
        label = stringResource(R.string.tvAccount_server),
        value = profile.serverUrl
    )
    AccountFact(
        label = stringResource(R.string.tvAccount_role),
        value = stringResource(
            if (profile.isAdmin) {
                R.string.tvAccount_administrator
            } else {
                R.string.tvAccount_viewer
            }
        )
    )
    if (profile.personaKind.isNotBlank()) {
        AccountFact(
            label = stringResource(R.string.tvAccount_persona),
            value = personaLabel(profile.personaKind)
        )
    }
    AccountFact(
        label = stringResource(R.string.tvAccount_contentLimit),
        value = profile.maxContentRating?.trim()?.takeIf(String::isNotEmpty)
            ?: stringResource(R.string.tvAccount_noLimit)
    )
}

@Composable
private fun AccountFact(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MarinerPalette.OnSurfaceVariant,
            modifier = Modifier.weight(0.35f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            color = MarinerPalette.OnSurface,
            modifier = Modifier.weight(0.65f)
        )
    }
}

@Composable
private fun personaLabel(kind: String): String = when (kind.trim().lowercase()) {
    "standard" -> stringResource(R.string.tvAccount_kindStandard)
    "kid" -> stringResource(R.string.tvAccount_kindKid)
    "grandparent" -> stringResource(R.string.tvAccount_kindGrandparent)
    else -> stringResource(R.string.tvAccount_kindOther)
}
