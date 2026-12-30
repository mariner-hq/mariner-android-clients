package blue.mariner.mariner.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerAccountAvatar
import blue.mariner.mariner.core.design.MarinerMetadataRow
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing

/** Profile header with remote avatar or initials fallback. */
@Composable
internal fun AccountProfileCard(
    profile: AccountProfileUi,
    modifier: Modifier = Modifier,
    onChangeAvatar: (() -> Unit)? = null
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        AccountAdaptiveRow {
            val avatarDescription = stringResource(
                R.string.account_avatarDescription,
                profile.displayName
            )
            MarinerAccountAvatar(
                initials = profile.initials,
                avatarKey = profile.avatarKey,
                modifier = Modifier
                    .size(MarinerSpacing.minTouchTarget * 1.5f)
                    .semantics { contentDescription = avatarDescription }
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
                Text(
                    text = stringResource(
                        R.string.account_sessionUsername,
                        profile.username
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MarinerPalette.OnSurfaceVariant
                )
                if (profile.isAdmin) {
                    Surface(
                        shape = RoundedCornerShape(MarinerRadius.small),
                        color = MarinerPalette.SurfaceContainerHigh
                    ) {
                        Text(
                            text = stringResource(R.string.account_adminBadge),
                            style = MaterialTheme.typography.labelMedium,
                            color = MarinerPalette.PortLight,
                            modifier = Modifier.padding(
                                horizontal = MarinerSpacing.sm,
                                vertical = MarinerSpacing.xs
                            )
                        )
                    }
                }
            }
        }
        if (onChangeAvatar != null) {
            val changeDescription = stringResource(
                R.string.account_avatarChangeDescription,
                profile.displayName
            )
            MarinerSecondaryButton(
                text = stringResource(R.string.account_avatarChange),
                onClick = onChangeAvatar,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = changeDescription }
            )
        }
    }
}

@Composable
internal fun AccountProfileDetails(profile: AccountProfileUi) {
    AccountSectionCard(title = stringResource(R.string.account_profile)) {
        MarinerMetadataRow(
            label = stringResource(R.string.account_server),
            value = profile.serverUrl
        )
        AccountAdaptiveRow {
            MarinerMetadataRow(
                label = stringResource(R.string.account_persona),
                value = profile.personaLabel,
                modifier = Modifier.weight(1f)
            )
            MarinerMetadataRow(
                label = stringResource(R.string.account_role),
                value = profile.roleLabel,
                modifier = Modifier.weight(1f)
            )
        }
        MarinerMetadataRow(
            label = stringResource(R.string.account_contentLimit),
            value = profile.contentLimitLabel
        )
        Text(
            text = stringResource(R.string.account_kindNote),
            style = MaterialTheme.typography.bodyMedium,
            color = MarinerPalette.TextMuted
        )
    }
}
