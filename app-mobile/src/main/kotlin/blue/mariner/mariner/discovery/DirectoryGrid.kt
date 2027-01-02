package blue.mariner.mariner.discovery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import blue.mariner.mariner.core.design.MarinerSpacing

/** People and Genres give each entry a full row at accessibility text sizes. */
@Composable
internal fun DirectoryGrid(
    modifier: Modifier,
    state: LazyGridState = rememberLazyGridState(),
    content: LazyGridScope.() -> Unit
) {
    val fontScale = LocalDensity.current.fontScale
    LazyVerticalGrid(
        state = state,
        columns = if (BrowseLayoutMetrics.usesAccessibleLayout(fontScale)) {
            GridCells.Fixed(1)
        } else {
            GridCells.Adaptive(MarinerSpacing.minTouchTarget * 6 * fontScale.coerceAtLeast(1f))
        },
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
        contentPadding = PaddingValues(MarinerSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
        content = content
    )
}
