package blue.mariner.mariner.tv.browse

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvEmptyState
import blue.mariner.mariner.tv.components.TvNoticeBanner
import blue.mariner.mariner.tv.navigation.LocalTvNavigationFocusScope

@Composable
internal fun <T> TvBrowseGrid(
    cards: List<T>,
    identity: (T) -> String,
    minimumWidth: Dp,
    emptyTitle: String,
    emptyMessage: String,
    isRefreshing: Boolean,
    refreshError: String?,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    expandPair: Boolean = false,
    hasMore: Boolean = false,
    footer: (@Composable () -> Unit)? = null,
    card: @Composable (T, Modifier) -> Unit
) {
    Column(modifier = modifier) {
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
        refreshError?.let {
            TvNoticeBanner(
                message = it,
                accent = MarinerPalette.Error,
                modifier = Modifier.padding(horizontal = MarinerSpacing.lg)
            )
        }
        if (cards.isEmpty()) {
            TvEmptyState(
                title = emptyTitle,
                message = emptyMessage,
                actionText = stringResource(R.string.tvCommon_refresh),
                onAction = onRefresh,
                modifier = Modifier.fillMaxWidth().weight(1f).padding(MarinerSpacing.lg)
            )
            return@Column
        }
        val grid = rememberLazyGridState()
        val focus = remember(grid) { TvGridRowFocus(grid) }
        var selected by rememberSaveable { mutableStateOf<String?>(null) }
        var lastIndex by rememberSaveable { mutableIntStateOf(0) }
        val navigation = LocalTvNavigationFocusScope.current
        // A duplicate-only last page removes the focused pager without changing cards.
        LaunchedEffect(cards, hasMore) {
            if (navigation?.railOwnsDeliberateFocus == true) return@LaunchedEffect
            // Appends leave the index intact. Search by identity only after a reorder.
            val key = selected
            val target = when {
                key == null -> 0
                lastIndex in cards.indices && identity(cards[lastIndex]) == key -> lastIndex
                else -> cards.indexOfFirst { identity(it) == key }.coerceAtLeast(0)
            }
            focus.restore(target)
        }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val pairFits = maxWidth >= minimumWidth * 2 + MarinerSpacing.md + MarinerSpacing.lg * 2
            val columns = if (expandPair && cards.size == 2 && pairFits) {
                GridCells.Fixed(2)
            } else {
                GridCells.Adaptive(minSize = minimumWidth)
            }
            LazyVerticalGrid(
                columns = columns,
                modifier = Modifier.fillMaxWidth(),
                state = grid,
                contentPadding = PaddingValues(MarinerSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
            ) {
                itemsIndexed(cards, key = { index, item ->
                    "${identity(item)}-$index"
                }) { index, item ->
                    val requester = remember { FocusRequester() }
                    DisposableEffect(focus, index, requester) {
                        focus.register(index, requester)
                        onDispose { focus.unregister(index, requester) }
                    }
                    card(
                        item,
                        Modifier.focusRequester(requester)
                            .onKeyEvent { focus.handleHorizontalKey(it, index) }
                            .onFocusChanged {
                                if (it.isFocused) {
                                    selected = identity(item)
                                    lastIndex = index
                                }
                            }
                    )
                }
                if (footer != null) item(span = { GridItemSpan(maxLineSpan) }) { footer() }
            }
        }
    }
}
