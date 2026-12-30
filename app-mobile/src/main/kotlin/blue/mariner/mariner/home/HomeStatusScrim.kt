package blue.mariner.mariner.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import blue.mariner.mariner.core.design.LocalMarinerThemeSnapshot
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing

/**
 * Persistent theme-aware status-bar scrim shown once the spotlight scrolls up
 * from the window top. It keeps system icon polarity legible over both bright
 * and dark rail artwork while leaving the initial hero photo bleed untouched.
 */
@Composable
internal fun BoxScope.HomeStatusScrim(
    listState: LazyListState,
    safeTop: Dp,
    spotlightVisible: Boolean
) {
    if (!spotlightVisible || safeTop <= 0.dp) return
    val density = LocalDensity.current
    val safeTopPx = with(density) { safeTop.toPx() }
    val isLight = LocalMarinerThemeSnapshot.current.isLight
    val fraction by remember(listState, safeTopPx) {
        derivedStateOf {
            when {
                safeTopPx <= 0f -> 0f
                listState.firstVisibleItemIndex > 0 -> 1f
                else -> (listState.firstVisibleItemScrollOffset / safeTopPx).coerceIn(0f, 1f)
            }
        }
    }
    if (fraction <= 0f) return
    val color = if (isLight) MarinerPalette.Background else MarinerPalette.OverlayScrim
    val alpha = if (isLight) LIGHT_SCRIM_TOP_ALPHA else DARK_SCRIM_TOP_ALPHA
    val height = safeTop + MarinerSpacing.lg
    val opaque = color.copy(alpha = alpha * fraction)
    Box(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .height(height)
            .background(
                Brush.verticalGradient(
                    0f to opaque,
                    safeTop / height to opaque,
                    1f to Color.Transparent
                )
            )
            .testTag("home-status-scrim")
    )
}
