package blue.mariner.mariner.tv.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import blue.mariner.mariner.core.design.MarinerAccountAvatar
import blue.mariner.mariner.core.design.MarinerLoading
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvActionButton
import blue.mariner.mariner.tv.components.TvFocusableSurface
import blue.mariner.mariner.tv.components.tvRowFocus

/** Focusable TV avatar grid with Clear, remote previews and selected/busy/error states. */
@Composable
internal fun TvAccountAvatarPicker(
    displayName: String,
    avatarKey: String?,
    busy: Boolean,
    error: String?,
    onSelect: (String?) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val initials = TvAvatarCatalog.initialsFor(displayName)
    val selectedKey = TvAvatarCatalog.normalizedKey(avatarKey)
    val selectedLabel = stringResource(R.string.tvAccount_avatarSelected)
    val selectedFocus = remember { FocusRequester() }
    val choices = remember { listOf<String?>(null) + TvAvatarCatalog.keys }
    val selectedIndex = choices.indexOf(selectedKey).coerceAtLeast(0)
    val grid = rememberLazyGridState(initialFirstVisibleItemIndex = selectedIndex)
    LaunchedEffect(selectedIndex) {
        if (grid.layoutInfo.visibleItemsInfo.none { it.index == selectedIndex }) {
            grid.scrollToItem(selectedIndex)
        }
        selectedFocus.requestFocus()
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            MarinerAccountAvatar(
                initials = initials,
                avatarKey = avatarKey,
                contentDescription = stringResource(
                    R.string.tvAccount_avatarDescription,
                    displayName
                ),
                modifier = Modifier.size(MarinerSpacing.minTouchTarget * 1.5f)
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.tvAccount_avatarTitle),
                    style = MaterialTheme.typography.titleLarge,
                    color = MarinerPalette.OnSurface,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    text = stringResource(R.string.tvAccount_avatarHint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
            TvActionButton(
                text = stringResource(R.string.tvCommon_close),
                onClick = onClose,
                enabled = !busy,
                primary = false
            )
        }
        if (busy) {
            val loadingLabel = stringResource(R.string.tvCommon_loading)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                MarinerLoading(contentDescription = loadingLabel)
                Text(
                    text = loadingLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
        }
        error?.let { message ->
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.Error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
        val columns = if (LocalDensity.current.fontScale > 1.3f) 3 else 5
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            modifier = Modifier.fillMaxWidth().weight(1f),
            state = grid,
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            itemsIndexed(choices, key = { _, key -> key ?: "initials" }) { index, key ->
                val selected = selectedKey == key
                val focus = if (selected) Modifier.focusRequester(selectedFocus) else Modifier
                AvatarChoice(
                    label = avatarLabel(key),
                    selectedLabel = selectedLabel,
                    selected = selected,
                    enabled = !busy,
                    onClick = { onSelect(key) },
                    modifier = focus.tvRowFocus(hasPrevious = index % columns != 0)
                ) {
                    MarinerAccountAvatar(
                        initials = initials,
                        avatarKey = key,
                        modifier = Modifier.size(MarinerSpacing.minTouchTarget * 1.5f)
                            .clearAndSetSemantics {}
                    )
                }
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
    modifier: Modifier = Modifier,
    avatar: @Composable () -> Unit
) {
    TvFocusableSurface(
        onClick = onClick,
        modifier = modifier.heightIn(min = MarinerSpacing.minTouchTarget),
        enabled = enabled,
        role = Role.RadioButton,
        onClickLabel = label,
        selected = selected,
        idleBorder = null,
        showSelectionBorder = false,
        containerColor = if (selected) {
            MarinerPalette.SurfaceContainerHigh
        } else {
            MarinerPalette.Background
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(MarinerSpacing.sm),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
        ) {
            avatar()
            Text(
                text = if (selected) selectedLabel else label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) {
                    MarinerPalette.PortLightForeground
                } else {
                    MarinerPalette.OnSurfaceVariant
                },
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun avatarLabel(key: String?): String {
    val normalized = TvAvatarCatalog.normalizedKey(key)
        ?: return stringResource(R.string.tvAccount_avatarUseInitials)
    val portraitIndex = TvAvatarCatalog.portraitKeys.indexOf(normalized)
    if (portraitIndex >= 0) {
        return stringResource(
            if (portraitIndex == 0) {
                R.string.tvAccount_avatarPortraitNour
            } else {
                R.string.tvAccount_avatarPortraitZaina
            }
        )
    }
    val crewIndex = TvAvatarCatalog.crewKeys.indexOf(normalized)
    return if (crewIndex >= 0) {
        stringResource(R.string.tvAccount_avatarOptionFormat, crewIndex + 1)
    } else {
        stringResource(R.string.tvAccount_avatarUseInitials)
    }
}
