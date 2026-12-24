package blue.mariner.mariner.tv.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import blue.mariner.mariner.core.design.MarinerAccountAvatar
import blue.mariner.mariner.core.design.MarinerMetadataRow
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSectionHeader
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.TvSignedInProfile
import blue.mariner.mariner.tv.components.TvActionButton

@Composable
internal fun TvAccountProfile(
    profile: TvSignedInProfile,
    showChange: Boolean,
    changeFocus: FocusRequester,
    onOpenAvatarPicker: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(MarinerRadius.panel),
        color = MarinerPalette.SurfaceContainerLow
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(MarinerSpacing.xl)) {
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
                    MarinerSectionHeader(title = stringResource(R.string.tvAccount_profile))
                    ProfileIdentity(profile, showChange, changeFocus, onOpenAvatarPicker)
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
}

@Composable
private fun ProfileIdentity(
    profile: TvSignedInProfile,
    showChange: Boolean,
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
            modifier = Modifier.size(MarinerSpacing.minTouchTarget * 1.5f)
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
        ) {
            Text(
                text = profile.displayName,
                style = MaterialTheme.typography.headlineMedium,
                color = MarinerPalette.TextFoam
            )
            if (profile.isAdmin) {
                Text(
                    text = stringResource(R.string.tvAccount_adminBadge),
                    style = MaterialTheme.typography.labelMedium,
                    color = MarinerPalette.PortLight
                )
            }
        }
    }
    if (showChange) {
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
}

@Composable
private fun ProfileDetails(profile: TvSignedInProfile) {
    MarinerMetadataRow(
        label = stringResource(R.string.tvAccount_username),
        value = profile.username
    )
    MarinerMetadataRow(
        label = stringResource(R.string.tvAccount_server),
        value = profile.serverUrl
    )
    MarinerMetadataRow(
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
        MarinerMetadataRow(
            label = stringResource(R.string.tvAccount_persona),
            value = personaLabel(profile.personaKind)
        )
    }
    MarinerMetadataRow(
        label = stringResource(R.string.tvAccount_contentLimit),
        value = profile.maxContentRating?.trim()?.takeIf(String::isNotEmpty)
            ?: stringResource(R.string.tvAccount_noLimit)
    )
}

@Composable
private fun personaLabel(kind: String): String = when (kind.trim().lowercase()) {
    "standard" -> stringResource(R.string.tvAccount_kindStandard)
    "kid" -> stringResource(R.string.tvAccount_kindKid)
    "grandparent" -> stringResource(R.string.tvAccount_kindGrandparent)
    else -> stringResource(R.string.tvAccount_kindOther)
}
