package blue.mariner.mariner.discovery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTopBar
import blue.mariner.mariner.smartplaylists.SmartPlaylistUiMapper

/** Keep Apply in reach as rules accumulate, but let it scroll when the IME leaves little height. */
@Composable
internal fun DiscoveryQuerySheet(
    title: String,
    onDismiss: () -> Unit,
    onApply: () -> Unit,
    applyEnabled: Boolean = true,
    content: @Composable () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MarinerPalette.Background) {
            BoxWithConstraints(
                modifier = Modifier.safeDrawingPadding(),
                contentAlignment = Alignment.TopCenter
            ) {
                val pinApply = maxHeight >= MarinerSpacing.minTouchTarget * 7
                val apply: @Composable () -> Unit = {
                    MarinerPrimaryButton(
                        text = stringResource(R.string.browse_apply),
                        onClick = onApply,
                        enabled = applyEnabled,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Column(
                    modifier = Modifier
                        .widthIn(max = MarinerSpacing.navigationRailMinWidth)
                        .fillMaxSize()
                ) {
                    MarinerTopBar(
                        title = title,
                        actionText = stringResource(R.string.common_close),
                        onAction = onDismiss
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(MarinerSpacing.lg),
                        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.lg)
                    ) {
                        content()
                        if (!pinApply) apply()
                    }
                    if (pinApply) {
                        Surface(color = MarinerPalette.SurfaceContainerLow) {
                            Column(modifier = Modifier.padding(MarinerSpacing.lg)) {
                                apply()
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun DiscoveryQuerySheets(
    query: DiscoveryQueryUi,
    mapper: SmartPlaylistUiMapper,
    filterActions: DiscoveryFilterSheetActions,
    showSort: Boolean,
    onDismissSort: () -> Unit,
    onApplySort: (DiscoverySortDraft) -> Unit
) {
    query.filter.sheetDraft?.let { draft ->
        DiscoveryFilterSheet(
            draft = draft,
            issues = query.filter.sheetIssues,
            lookup = query.filter.lookup,
            mapper = mapper,
            actions = filterActions
        )
    }
    if (showSort) {
        DiscoverySortSheet(
            sort = query.sort,
            mapper = mapper,
            onDismiss = onDismissSort,
            onApply = { updated ->
                onDismissSort()
                onApplySort(updated)
            }
        )
    }
}
