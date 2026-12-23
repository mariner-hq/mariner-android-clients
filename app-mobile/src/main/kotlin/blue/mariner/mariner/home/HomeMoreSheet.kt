package blue.mariner.mariner.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerIconButton
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSpacing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeMoreSheet(
    displayName: String,
    refreshEnabled: Boolean,
    onDismiss: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenFavorites: (() -> Unit)?,
    onOpenCollections: (() -> Unit)?,
    onOpenSmartPlaylists: (() -> Unit)?,
    onOpenGenres: (() -> Unit)?,
    onOpenPeople: (() -> Unit)?,
    onOpenParties: () -> Unit,
    onRefresh: () -> Unit
) {
    val sheetTitle = stringResource(R.string.home_more)
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier
            .testTag("home-more-sheet")
            .semantics { paneTitle = sheetTitle },
        sheetState = sheetState,
        sheetMaxWidth = MarinerSpacing.maxContentWidth,
        shape = RoundedCornerShape(
            topStart = MarinerRadius.large,
            topEnd = MarinerRadius.large
        ),
        containerColor = MarinerPalette.SurfaceContainerLow,
        scrimColor = BottomSheetDefaults.ScrimColor,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        MoreSheetHeader(
            onDismiss = onDismiss,
            modifier = Modifier.padding(
                start = MarinerSpacing.lg,
                end = MarinerSpacing.lg,
                top = MarinerSpacing.sm,
                bottom = MarinerSpacing.sm
            )
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = MarinerSpacing.lg,
                    end = MarinerSpacing.lg,
                    top = MarinerSpacing.lg,
                    bottom = MarinerSpacing.md
                ),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.lg)
        ) {
            if (displayName.isNotBlank()) {
                Text(
                    text = displayName,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
            MoreGroup(title = stringResource(R.string.home_offline)) {
                MoreRow(
                    label = stringResource(R.string.home_downloads),
                    description = stringResource(R.string.home_downloadsDescription),
                    onClick = dismissThen(onDismiss, onOpenDownloads)
                )
            }
            val hasDiscovery = onOpenFavorites != null ||
                onOpenCollections != null ||
                onOpenSmartPlaylists != null ||
                onOpenGenres != null ||
                onOpenPeople != null
            if (hasDiscovery) {
                MoreGroup(title = stringResource(R.string.home_discover)) {
                    onOpenFavorites?.let { action ->
                        MoreRow(
                            label = stringResource(R.string.favorites_title),
                            description = stringResource(R.string.home_openFavorites),
                            onClick = dismissThen(onDismiss, action)
                        )
                    }
                    onOpenCollections?.let { action ->
                        MoreRow(
                            label = stringResource(R.string.collections_title),
                            description = stringResource(R.string.home_openCollections),
                            onClick = dismissThen(onDismiss, action)
                        )
                    }
                    onOpenSmartPlaylists?.let { action ->
                        MoreRow(
                            label = stringResource(R.string.smartPlaylists_title),
                            description = stringResource(
                                R.string.home_openSmartPlaylists
                            ),
                            onClick = dismissThen(onDismiss, action)
                        )
                    }
                    onOpenGenres?.let { action ->
                        MoreRow(
                            label = stringResource(R.string.genres_title),
                            description = stringResource(R.string.home_openGenres),
                            onClick = dismissThen(onDismiss, action)
                        )
                    }
                    onOpenPeople?.let { action ->
                        MoreRow(
                            label = stringResource(R.string.people_title),
                            description = stringResource(R.string.home_openPeople),
                            onClick = dismissThen(onDismiss, action)
                        )
                    }
                }
            }
            MoreGroup(title = stringResource(R.string.home_actions)) {
                MoreRow(
                    label = stringResource(R.string.party_watchTogether),
                    description = stringResource(R.string.party_openParties),
                    onClick = dismissThen(onDismiss, onOpenParties)
                )
                MoreRow(
                    label = stringResource(R.string.home_refresh),
                    description = stringResource(R.string.home_refreshDescription),
                    enabled = refreshEnabled,
                    onClick = dismissThen(onDismiss, onRefresh)
                )
            }
        }
    }
}

private fun dismissThen(onDismiss: () -> Unit, action: () -> Unit): () -> Unit = {
    onDismiss()
    action()
}

@Composable
private fun MoreSheetHeader(onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(R.string.home_more),
            style = MaterialTheme.typography.titleLarge,
            color = MarinerPalette.TextFoam,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() }
        )
        MarinerIconButton(
            icon = MarinerIcon.Close,
            contentDescription = stringResource(R.string.common_close),
            onClick = onDismiss,
            tint = MarinerPalette.OnSurfaceVariant
        )
    }
}

@Composable
private fun MoreGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MarinerPalette.PortLight,
            modifier = Modifier.semantics { heading() }
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(MarinerRadius.medium),
            color = MarinerPalette.SurfaceContainer
        ) {
            Column(
                modifier = Modifier.padding(vertical = MarinerSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs),
                content = content
            )
        }
    }
}

@Composable
private fun MoreRow(
    label: String,
    description: String,
    onClick: () -> Unit,
    enabled: Boolean = true
) {
    val accessibleName = if (description.contains(label, ignoreCase = true)) {
        description
    } else {
        listOf(label, description).joinToString(stringResource(R.string.common_listSeparator))
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MarinerSpacing.minTouchTarget)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            )
            .semantics(mergeDescendants = true) {
                contentDescription = accessibleName
                if (!enabled) disabled()
            }
            .padding(horizontal = MarinerSpacing.md, vertical = MarinerSpacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) MarinerPalette.OnSurface else MarinerPalette.TextMuted,
            modifier = Modifier.weight(1f)
        )
    }
}
