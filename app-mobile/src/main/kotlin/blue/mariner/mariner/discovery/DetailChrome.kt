package blue.mariner.mariner.discovery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import blue.mariner.mariner.core.design.MarinerBackButton
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing

/** True once a detail list has moved beyond the artwork stage. */
@Composable
internal fun rememberDetailScrolledState(listState: LazyListState): Boolean {
    val density = LocalDensity.current
    val threshold = with(density) {
        (MarinerSpacing.minTouchTarget * 1.5f).roundToPx()
    }
    val scrolled by remember(listState, threshold) {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 ||
                listState.firstVisibleItemScrollOffset > threshold
        }
    }
    return scrolled
}

/**
 * Immersive loaded-detail chrome shared by item, show and season detail: Back
 * sits over the artwork inside safe drawing insets, and a compact title bar
 * appears only after scrolling. Keep the same focusable node in both states.
 */
@Composable
internal fun DetailOverlayChrome(
    title: String,
    backContentDescription: String,
    onBack: () -> Unit,
    scrolled: Boolean,
    viewportWidth: Dp,
    testTagPrefix: String,
    modifier: Modifier = Modifier
) {
    val horizontalPadding = DetailLayoutMetrics.horizontalPadding(viewportWidth)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (scrolled) {
                    Modifier.background(MarinerPalette.Background)
                } else {
                    Modifier
                }
            )
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                )
            )
            .testTag("$testTagPrefix-chrome")
    ) {
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = MarinerSpacing.maxContentWidth)
                .fillMaxWidth()
                .padding(
                    start = horizontalPadding,
                    end = horizontalPadding,
                    top = MarinerSpacing.sm,
                    bottom = if (scrolled) MarinerSpacing.sm else MarinerSpacing.xs
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            MarinerBackButton(
                contentDescription = backContentDescription,
                onClick = onBack,
                layoutDirection = LocalLayoutDirection.current,
                modifier = Modifier
                    .background(MarinerPalette.SurfaceContainerHigh, CircleShape)
                    .testTag("$testTagPrefix-back")
            )
            if (scrolled) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MarinerPalette.TextFoam,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("$testTagPrefix-chrome-title")
                )
            }
        }
    }
}
