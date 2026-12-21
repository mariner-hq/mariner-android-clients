package blue.mariner.mariner.core.design

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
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
    val borderColor = when {
        !enabled -> MarinerPalette.OutlineVariant
        destructive -> MarinerPalette.Error
        else -> MarinerPalette.Outline
    }
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = MarinerSpacing.minTouchTarget),
        enabled = enabled,
        shape = RoundedCornerShape(MarinerRadius.medium),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = MarinerPalette.SurfaceContainerLow,
            contentColor = contentColor,
            disabledContainerColor = MarinerPalette.SurfaceContainerLowest,
            disabledContentColor = contentColor
        ),
        border = BorderStroke(
            width = MarinerSpacing.xs / 2,
            color = borderColor
        )
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center
        )
    }
}
