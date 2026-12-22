package blue.mariner.mariner.account

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerRemoteImage
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.PortLightMark

/** Remote avatar with an initials/Port Light placeholder for missing art or errors. */
@Composable
internal fun AccountAvatarImage(
    initials: String,
    avatarKey: String?,
    modifier: Modifier = Modifier
) {
    val path = AvatarCatalog.pathFor(avatarKey)
    Surface(
        modifier = modifier.clip(CircleShape),
        shape = CircleShape,
        color = MarinerPalette.MaritimeInner,
        border = BorderStroke(
            width = MarinerSpacing.xs / 2,
            color = MarinerPalette.OutlineVariant
        )
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (path != null) {
                MarinerRemoteImage(
                    path = path,
                    contentDescription = null,
                    rendition = MarinerImageRendition.Avatar,
                    modifier = Modifier.fillMaxSize(),
                    placeholder = { AvatarFallback(initials = initials) }
                )
            } else {
                AvatarFallback(initials = initials)
            }
        }
    }
}

@Composable
private fun AvatarFallback(initials: String) {
    if (initials.isNotBlank()) {
        Text(
            text = initials,
            style = MaterialTheme.typography.titleLarge,
            color = MarinerPalette.PortLight,
            textAlign = TextAlign.Center
        )
    } else {
        PortLightMark(
            modifier = Modifier.size(MarinerSpacing.minTouchTarget),
            contentDescription = null
        )
    }
}

/** Built-in avatar grid with initials fallback matching the shipped Web/Apple artwork. */
@Composable
internal fun AccountAvatarPickerDialog(
    profile: AccountProfileUi?,
    busy: Boolean,
    error: String?,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    val initials = profile?.initials?.takeIf(String::isNotBlank).orEmpty()
    val selectedKey = AvatarCatalog.normalizedKey(profile?.avatarKey)
    val selectedLabel = stringResource(R.string.account_avatarSelected)
    val loadingLabel = stringResource(R.string.common_loading)
    Dialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = !busy,
            dismissOnClickOutside = !busy
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = MarinerSpacing.minTouchTarget * 12),
            shape = RoundedCornerShape(MarinerRadius.large),
            color = MarinerPalette.SurfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(MarinerSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
            ) {
                Text(
                    text = stringResource(R.string.account_avatarTitle),
                    style = MaterialTheme.typography.titleLarge,
                    color = MarinerPalette.TextFoam,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    text = stringResource(R.string.account_avatarHint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.OnSurfaceVariant
                )
                if (busy) {
                    AccountLoadingRow(text = loadingLabel, description = loadingLabel)
                }
                error?.let { AccountStatusText(text = it, isError = true) }
                LazyVerticalGrid(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .selectableGroup(),
                    columns = GridCells.Adaptive(
                        minSize = MarinerSpacing.minTouchTarget * 1.35f
                    ),
                    horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
                    verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
                ) {
                    item(key = CLEAR_AVATAR_KEY) {
                        AvatarChoice(
                            label = stringResource(R.string.account_avatarUseInitials),
                            selectedLabel = selectedLabel,
                            selected = selectedKey == null,
                            enabled = !busy,
                            onClick = { onSelect(null) }
                        ) {
                            AccountAvatarImage(
                                initials = initials,
                                avatarKey = null,
                                modifier = Modifier.size(MarinerSpacing.minTouchTarget)
                            )
                        }
                    }
                    items(AvatarCatalog.keys, key = { key -> key }) { key ->
                        val label = avatarLabel(key)
                        AvatarChoice(
                            label = label,
                            selectedLabel = selectedLabel,
                            selected = selectedKey == key,
                            enabled = !busy,
                            onClick = { onSelect(key) }
                        ) {
                            AccountAvatarImage(
                                initials = initials,
                                avatarKey = key,
                                modifier = Modifier.size(MarinerSpacing.minTouchTarget)
                            )
                        }
                    }
                }
                MarinerSecondaryButton(
                    text = stringResource(R.string.common_close),
                    onClick = onDismiss,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun AvatarChoice(
    label: String,
    selectedLabel: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    avatar: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MarinerSpacing.minTouchTarget)
            .clip(RoundedCornerShape(MarinerRadius.medium))
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onClick
            )
            .semantics(mergeDescendants = true) { contentDescription = label }
            .padding(MarinerSpacing.xs),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
    ) {
        Box(
            modifier = Modifier.clip(CircleShape),
            contentAlignment = Alignment.Center
        ) {
            avatar()
        }
        Text(
            text = if (selected) selectedLabel else label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) MarinerPalette.Accent else MarinerPalette.OnSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

private const val CLEAR_AVATAR_KEY = "__clear__"

@Composable
private fun avatarLabel(key: String?): String {
    val normalized = AvatarCatalog.normalizedKey(key)
        ?: return stringResource(R.string.account_avatarUseInitials)
    val portraitIndex = AvatarCatalog.portraitKeys.indexOf(normalized)
    if (portraitIndex >= 0) {
        return stringResource(
            if (portraitIndex == 0) {
                R.string.account_avatarPortraitNour
            } else {
                R.string.account_avatarPortraitZaina
            }
        )
    }
    val crewIndex = AvatarCatalog.crewKeys.indexOf(normalized)
    return if (crewIndex >= 0) {
        stringResource(R.string.account_avatarOptionFormat, crewIndex + 1)
    } else {
        stringResource(R.string.account_avatarUseInitials)
    }
}
