package blue.mariner.mariner.tv.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing

/** Stable TV top bar with optional focusable Back action and trailing controls. */
@Composable
fun TvTopBar(
    title: String,
    modifier: Modifier = Modifier,
    backText: String? = null,
    onBack: (() -> Unit)? = null,
    backFocusRequester: FocusRequester? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MarinerPalette.Background,
        contentColor = MarinerPalette.OnSurface
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = MarinerSpacing.minTouchTarget)
                .padding(horizontal = MarinerSpacing.lg, vertical = MarinerSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            if (backText != null && onBack != null) {
                val backModifier = if (backFocusRequester != null) {
                    Modifier.focusRequester(backFocusRequester)
                } else {
                    Modifier
                }
                TvActionButton(
                    text = backText,
                    onClick = onBack,
                    modifier = backModifier,
                    primary = false
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MarinerPalette.TextFoam,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() }
            )
            actions()
        }
    }
}
