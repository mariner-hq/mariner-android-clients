package blue.mariner.mariner.tv.browse

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvActionButton
import blue.mariner.mariner.tv.components.TvEmptyState
import blue.mariner.mariner.tv.components.TvErrorState
import blue.mariner.mariner.tv.components.TvLoadingState
import blue.mariner.mariner.tv.components.TvMediaCard
import blue.mariner.mariner.tv.components.TvNoticeBanner
import blue.mariner.mariner.tv.discovery.TvEntryKind
import blue.mariner.mariner.tv.discovery.TvEntryUi

@Composable
internal fun LibraryHeader(
    countLabel: String,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    showLabel: Boolean
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MarinerSpacing.lg, vertical = MarinerSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            if (showLabel) {
                Text(
                    text = countLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.OnSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
            } else {
                Box(modifier = Modifier.weight(1f))
            }
            TvActionButton(
                text = stringResource(R.string.tvCommon_refresh),
                onClick = onRefresh,
                enabled = !isRefreshing,
                primary = false,
                onClickLabel = stringResource(R.string.tvBrowse_refreshDescription)
            )
        }
        if (isRefreshing) {
            val description = stringResource(R.string.tvCommon_loadingAccessibility)
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(MarinerSpacing.xs)
                    .semantics { contentDescription = description },
                color = MarinerPalette.PortLight,
                trackColor = MarinerPalette.SurfaceContainerHigh
            )
        }
    }
}

@Composable
internal fun LibraryCard(library: TvLibraryUi, modifier: Modifier = Modifier, onClick: () -> Unit) {
    TvMediaCard(
        title = library.name,
        subtitle = library.typeLabel,
        metadata = library.countLabel,
        artworkPath = null,
        artworkDescription = null,
        onClick = onClick,
        onClickLabel = stringResource(R.string.tvHome_openLibrary, library.name),
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
internal fun EntriesContent(
    state: TvEntriesState,
    onRetry: () -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    when (state) {
        TvEntriesState.None, TvEntriesState.Loading -> TvLoadingState(
            message = stringResource(R.string.tvBrowse_loadingLibrary),
            modifier = modifier,
            contentDescription = stringResource(R.string.tvCommon_loadingAccessibility)
        )
        is TvEntriesState.Error -> TvErrorState(
            title = stringResource(R.string.tvBrowse_couldNotLoadLibrary),
            message = state.message,
            onRetry = onRetry,
            modifier = modifier
        )
        is TvEntriesState.Loaded -> {
            if (state.entries.isEmpty()) {
                Column(
                    modifier = modifier.padding(MarinerSpacing.lg),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    state.refreshError?.let {
                        TvNoticeBanner(
                            message = it,
                            accent = MarinerPalette.Error,
                            modifier = Modifier.padding(bottom = MarinerSpacing.md)
                        )
                    }
                    TvEmptyState(
                        title = stringResource(R.string.tvBrowse_emptyTitle),
                        message = stringResource(R.string.tvBrowse_emptyMessage),
                        actionText = stringResource(R.string.tvCommon_refresh),
                        onAction = onRefresh
                    )
                }
                return
            }
            val gridState = rememberLazyGridState()
            val rowFocus = remember(gridState) { TvGridRowFocus(gridState) }
            val requesters = remember { mutableMapOf<String, FocusRequester>() }
            var focusedEntryKey by rememberSaveable { mutableStateOf<String?>(null) }
            val entryKeys = state.entries.map { entry -> "${entry.kind.name}-${entry.id}" }
            val hasSavedFocus = focusedEntryKey?.let { it in entryKeys } == true
            LaunchedEffect(entryKeys.firstOrNull(), hasSavedFocus, entryKeys.size) {
                val targetKey = focusedEntryKey?.takeIf { it in entryKeys }
                    ?: entryKeys.firstOrNull()
                if (targetKey != null) {
                    requesters[targetKey]?.requestFocus()
                }
            }
            Column(modifier = modifier) {
                LibraryHeader(
                    countLabel = stringResource(R.string.tvCommon_itemCount, state.total.toInt()),
                    isRefreshing = state.isRefreshing,
                    onRefresh = onRefresh,
                    showLabel = true
                )
                state.refreshError?.let {
                    TvNoticeBanner(
                        message = it,
                        accent = MarinerPalette.Error,
                        modifier = Modifier.padding(horizontal = MarinerSpacing.lg)
                    )
                }
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = MarinerSpacing.minTouchTarget * 4),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    state = gridState,
                    contentPadding = PaddingValues(MarinerSpacing.lg),
                    verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
                    horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
                ) {
                    itemsIndexed(
                        items = state.entries,
                        key = { index, entry -> "${entry.kind.name}-${entry.id}-$index" }
                    ) { index, entry ->
                        val entryKey = "${entry.kind.name}-${entry.id}"
                        val requester = remember(entryKey) { FocusRequester() }
                        SideEffect { requesters[entryKey] = requester }
                        DisposableEffect(rowFocus, index, requester) {
                            rowFocus.register(index, requester)
                            onDispose { rowFocus.unregister(index, requester) }
                        }
                        EntryCard(
                            entry = entry,
                            modifier = Modifier
                                .focusRequester(requester)
                                .onKeyEvent { event ->
                                    rowFocus.handleHorizontalKey(event, index)
                                }
                                .onFocusChanged {
                                    if (it.isFocused) focusedEntryKey = entryKey
                                },
                            onClick = {
                                when (entry.kind) {
                                    TvEntryKind.Show -> onOpenShow(entry.id)
                                    TvEntryKind.Item -> onOpenItem(entry.id)
                                }
                            }
                        )
                    }
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        EntriesFooter(
                            state = state,
                            onLoadMore = onLoadMore
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun EntryCard(entry: TvEntryUi, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val noArtwork = stringResource(R.string.tvCommon_noArtwork)
    TvMediaCard(
        title = entry.title,
        subtitle = entry.subtitle,
        metadata = entry.metadata,
        artworkPath = entry.artworkPath,
        artworkDescription = if (entry.hasArtwork) null else noArtwork,
        onClick = onClick,
        onClickLabel = stringResource(R.string.tvBrowse_openEntry, entry.title),
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
internal fun EntriesFooter(state: TvEntriesState.Loaded, onLoadMore: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        state.loadMoreError?.let { message ->
            TvNoticeBanner(message = message, accent = MarinerPalette.Error)
        }
        if (state.hasMore) {
            TvActionButton(
                text = stringResource(
                    if (state.isLoadingMore) {
                        R.string.tvCommon_loadingMore
                    } else {
                        R.string.tvCommon_loadMore
                    }
                ),
                onClick = onLoadMore,
                enabled = !state.isLoadingMore,
                primary = false
            )
        } else {
            Text(
                text = stringResource(R.string.tvBrowse_endOfLibrary),
                style = MaterialTheme.typography.bodySmall,
                color = MarinerPalette.OnSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}
