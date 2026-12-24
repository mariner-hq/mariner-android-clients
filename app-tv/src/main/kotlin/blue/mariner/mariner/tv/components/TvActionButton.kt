package blue.mariner.mariner.tv.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing

/** Token-styled TV button with a clearly visible remote focus ring. */
@Composable
fun TvActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = true,
    onClickLabel: String? = null
) {
    val container = when {
        !enabled -> MarinerPalette.SurfaceContainerHigh
        primary -> MarinerPalette.PrimaryActionContainer
        else -> MarinerPalette.SurfaceContainerLow
    }
    val contentColor = actionContentColor(enabled = enabled, primary = primary)
    TvFocusableSurface(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        onClickLabel = onClickLabel,
        containerColor = container,
        focusRingStyle = TvFocusRingStyle.Action
    ) {
        Row(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(
                    horizontal = MarinerSpacing.lg,
                    vertical = MarinerSpacing.sm
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                color = contentColor
            )
        }
    }
}

private fun actionContentColor(enabled: Boolean, primary: Boolean): Color = when {
    !enabled -> MarinerPalette.TextMuted
    primary -> MarinerPalette.PrimaryActionContent
    else -> MarinerPalette.OnSurface
}
