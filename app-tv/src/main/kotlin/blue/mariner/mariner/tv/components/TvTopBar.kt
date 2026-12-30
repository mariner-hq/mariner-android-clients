package blue.mariner.mariner.tv.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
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
                TvBackControl(backText, onBack, backModifier)
            }
            Text(
                text = title,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.headlineSmall,
                color = MarinerPalette.TextFoam,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() }
            )
            actions()
        }
    }
}

@Composable
internal fun TvBackControl(text: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
    TvFocusableSurface(
        onClick = onBack,
        onClickLabel = text,
        modifier = modifier,
        containerColor = Color.Transparent,
        shape = CircleShape,
        idleBorder = null
    ) {
        Row(
            modifier = Modifier.align(Alignment.Center).padding(MarinerSpacing.sm),
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.xs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TvBackArrow(Modifier.size(MarinerSpacing.xxl), tint = MarinerPalette.OnSurface)
            Text(
                text,
                style = MaterialTheme.typography.labelLarge,
                color = MarinerPalette.OnSurface
            )
        }
    }
}
