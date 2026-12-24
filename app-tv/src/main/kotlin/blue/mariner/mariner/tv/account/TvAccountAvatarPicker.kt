package blue.mariner.mariner.tv.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
    val heading = remember { BringIntoViewRequester() }
    val choices = remember { listOf<String?>(null) + TvAvatarCatalog.keys }
    val rows = remember { choices.chunked(AVATAR_COLUMNS) }
    val selectedRow = remember(selectedKey) {
        val index = choices.indexOf(selectedKey).takeIf { it >= 0 } ?: 0
        index / AVATAR_COLUMNS
    }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = selectedRow)
    LaunchedEffect(selectedKey) {
        if (listState.layoutInfo.visibleItemsInfo.none { it.index == selectedRow }) {
            listState.scrollToItem(selectedRow)
        }
        selectedFocus.requestFocus()
        if (selectedRow == 0) heading.bringIntoView()
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        Text(
            text = stringResource(R.string.tvAccount_avatarTitle),
            style = MaterialTheme.typography.titleLarge,
            color = MarinerPalette.OnSurface,
            modifier = Modifier.bringIntoViewRequester(heading).semantics { heading() }
        )
        Text(
            text = stringResource(R.string.tvAccount_avatarHint),
            style = MaterialTheme.typography.bodyMedium,
            color = MarinerPalette.OnSurfaceVariant
        )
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
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = MarinerSpacing.minTouchTarget * 7),
            state = listState,
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            itemsIndexed(rows, key = { index, _ -> "avatar-row-$index" }) { _, rowChoices ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
                    verticalAlignment = Alignment.Top
                ) {
                    rowChoices.forEach { key ->
                        val label = avatarLabel(key)
                        val selected = selectedKey == key
                        val focus = if (selected) {
                            Modifier.focusRequester(
                                selectedFocus
                            )
                        } else {
                            Modifier
                        }
                        AvatarChoice(
                            label = label,
                            selectedLabel = selectedLabel,
                            selected = selected,
                            enabled = !busy,
                            onClick = { onSelect(key) },
                            modifier = Modifier.weight(1f).then(focus)
                        ) {
                            MarinerAccountAvatar(
                                initials = initials,
                                avatarKey = key,
                                modifier = Modifier
                                    .size(MarinerSpacing.minTouchTarget)
                                    .clearAndSetSemantics {}
                            )
                        }
                    }
                    repeat(AVATAR_COLUMNS - rowChoices.size) {
                        Box(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        TvActionButton(
            text = stringResource(R.string.tvCommon_close),
            onClick = onClose,
            enabled = !busy,
            primary = false
        )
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
        showSelectionBorder = false,
        containerColor = if (selected) {
            MarinerPalette.SurfaceContainerHigh
        } else {
            MarinerPalette.SurfaceContainerLow
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(MarinerSpacing.xs),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
        ) {
            avatar()
            Text(
                text = if (selected) selectedLabel else label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) {
                    MarinerPalette.Accent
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

private const val AVATAR_COLUMNS = 5
