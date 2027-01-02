package blue.mariner.mariner.tv.browse

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import blue.mariner.mariner.core.design.MarinerIconGlyph
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvActionButton
import blue.mariner.mariner.tv.components.TvErrorState
import blue.mariner.mariner.tv.components.TvFocusableSurface
import blue.mariner.mariner.tv.components.TvLoadingState
import blue.mariner.mariner.tv.components.TvMediaCard
import blue.mariner.mariner.tv.components.TvNoticeBanner
import blue.mariner.mariner.tv.discovery.TvEntryKind
import blue.mariner.mariner.tv.discovery.TvEntryUi
import blue.mariner.mariner.tv.discovery.TvLibraryKind
import blue.mariner.mariner.tv.discovery.dedupeKey
import blue.mariner.mariner.tv.navigation.LocalTvNavigationFocusScope

@Composable
internal fun LibraryCard(library: TvLibraryUi, modifier: Modifier = Modifier, onClick: () -> Unit) {
    TvFocusableSurface(
        onClick = onClick,
        onClickLabel = stringResource(R.string.tvHome_openLibrary, library.name),
        modifier = modifier.fillMaxWidth(),
        containerColor = MarinerPalette.SurfaceContainer,
        idleBorder = null,
        shape = RoundedCornerShape(MarinerRadius.medium)
    ) {
        Column(Modifier.fillMaxWidth()) {
            LibraryCover(library)
            Column(
                modifier = Modifier.padding(
                    start = MarinerSpacing.xl,
                    end = MarinerSpacing.xl,
                    bottom = MarinerSpacing.lg
                ),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
            ) {
                Text(
                    library.countLabel,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MarinerPalette.OnSurfaceVariant
                )
                Text(
                    library.name,
                    minLines = 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MarinerPalette.OnSurface
                )
            }
        }
    }
}

/** Reuse this session's decoded Home art without scheduling a single new load. */
@Composable
private fun LibraryCover(library: TvLibraryUi) {
    val kind = TvLibraryKind.from(library.type)
    val loader = MarinerImageLoader.Shared
    val cover = if (loader.namespace != null) {
        library.coverCandidates.firstNotNullOfOrNull { path ->
            loader.cachedImage(path) ?: loader.cachedImage(path, MarinerImageRendition.Backdrop)
        }
    } else {
        null
    }
    val base = MarinerPalette.SurfaceContainer
    Box(Modifier.fillMaxWidth().aspectRatio(2f)) {
        if (cover != null) {
            Image(
                bitmap = cover,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            val tint = when (kind) {
                TvLibraryKind.Movies -> MarinerPalette.PortLight
                TvLibraryKind.Shows -> MarinerPalette.PrimaryActionContainer
                TvLibraryKind.Music -> MarinerPalette.Accent
                TvLibraryKind.Other -> MarinerPalette.OnSurfaceVariant
            }
            Box(
                Modifier.matchParentSize().background(
                    Brush.linearGradient(listOf(tint.copy(alpha = 0.32f), base))
                )
            )
        }
        Box(
            Modifier.matchParentSize().background(
                Brush.verticalGradient(0.42f to base.copy(alpha = 0f), 1f to base)
            )
        )
        MarinerIconGlyph(
            icon = kind.icon,
            contentDescription = library.typeLabel.takeUnless {
                it.equals(library.name, ignoreCase = true)
            },
            tint = MarinerPalette.OnSurface,
            modifier = if (cover == null) {
                Modifier.align(Alignment.Center).size(MarinerSpacing.minTouchTarget * 1.5f)
            } else {
                Modifier.align(Alignment.BottomStart)
                    .padding(start = MarinerSpacing.xl, bottom = MarinerSpacing.sm)
                    .size(MarinerSpacing.xxl)
            }
        )
    }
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
            page = state,
            onLoadMore = onLoadMore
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
        artworkPath = entry.backdropPath?.trim()?.takeIf(String::isNotEmpty) ?: entry.artworkPath,
        artworkDescription = if (entry.hasArtwork) null else noArtwork,
        onClick = onClick,
        onClickLabel = stringResource(R.string.tvBrowse_openEntry, entry.title),
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
internal fun EntriesFooter(state: TvEntriesState.Loaded, manual: Boolean, onLoadMore: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        state.loadMoreError?.let { message ->
            TvNoticeBanner(message = message, accent = MarinerPalette.Error)
        }
        if (state.hasMore) {
            val retryFocus = remember { FocusRequester() }
            val navigation = LocalTvNavigationFocusScope.current
            LaunchedEffect(state.isLoadingMore, state.loadMoreError) {
                if (manual &&
                    state.loadMoreError != null &&
                    !state.isLoadingMore &&
                    navigation?.railOwnsDeliberateFocus != true
                ) {
                    retryFocus.requestFocus()
                }
            }
            TvActionButton(
                text = stringResource(
                    if (state.isLoadingMore) {
                        R.string.tvCommon_loadingMore
                    } else {
                        R.string.tvCommon_loadMore
                    }
                ),
                onClick = onLoadMore,
                modifier = Modifier.focusRequester(retryFocus),
                enabled = !state.isLoadingMore && !state.isRefreshing,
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
