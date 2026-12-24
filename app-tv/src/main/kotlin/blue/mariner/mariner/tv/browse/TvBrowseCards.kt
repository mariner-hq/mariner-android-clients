package blue.mariner.mariner.tv.browse

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvActionButton
import blue.mariner.mariner.tv.components.TvErrorState
import blue.mariner.mariner.tv.components.TvLoadingState
import blue.mariner.mariner.tv.components.TvMediaCard
import blue.mariner.mariner.tv.components.TvNoticeBanner
import blue.mariner.mariner.tv.discovery.TvEntryKind
import blue.mariner.mariner.tv.discovery.TvEntryUi
import blue.mariner.mariner.tv.discovery.dedupeKey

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
        is TvEntriesState.Loaded -> TvBrowseGrid(
            cards = state.entries,
            identity = TvEntryUi::dedupeKey,
            minimumWidth = MarinerSpacing.minTouchTarget * 4,
            emptyTitle = stringResource(R.string.tvBrowse_emptyTitle),
            emptyMessage = stringResource(R.string.tvBrowse_emptyMessage),
            isRefreshing = state.isRefreshing,
            refreshError = state.refreshError,
            onRefresh = onRefresh,
            modifier = modifier,
            footer = { EntriesFooter(state, onLoadMore) }
        ) { entry, target ->
            EntryCard(entry, target) {
                when (entry.kind) {
                    TvEntryKind.Show -> onOpenShow(entry.id)
                    TvEntryKind.Item -> onOpenItem(entry.id)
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
