package blue.mariner.mariner.core.design

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign

@Composable
fun MarinerSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    destructive: Boolean = false
) {
    val contentColor = when {
        !enabled -> MarinerPalette.TextMuted
        destructive -> MarinerPalette.Error
        else -> MarinerPalette.OnSurface
    }
    val container = MarinerPalette.SurfaceContainerHigh
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = MarinerSpacing.minTouchTarget),
        enabled = enabled,
        contentPadding = MarinerActionPadding,
        shape = RoundedCornerShape(MarinerRadius.medium),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = container,
            contentColor = MarinerPalette.accessibleContentFor(container, contentColor),
            disabledContainerColor = MarinerPalette.SurfaceContainerLowest,
            disabledContentColor = contentColor
        ),
        border = if (destructive && enabled) {
            BorderStroke(MarinerSpacing.xs / 4, MarinerPalette.Error)
        } else {
            null
        }
    ) {
        Text(
            text = text,
            style = MarinerTypography.action,
            textAlign = TextAlign.Center
        )
    }
}
