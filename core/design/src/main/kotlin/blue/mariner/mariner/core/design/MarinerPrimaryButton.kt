package blue.mariner.mariner.core.design

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign

@Composable
fun MarinerPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    leadingIcon: MarinerIcon? = null
) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = MarinerSpacing.minTouchTarget),
        enabled = enabled && !loading,
        shape = RoundedCornerShape(MarinerRadius.medium),
        colors = ButtonDefaults.buttonColors(
            containerColor = MarinerPalette.PrimaryActionContainer,
            contentColor = MarinerPalette.PrimaryActionContent,
            disabledContainerColor = MarinerPalette.SurfaceContainerHigh,
            disabledContentColor = MarinerPalette.TextMuted
        )
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .size(MarinerSpacing.lg)
                        .clearAndSetSemantics {},
                    color = MarinerPalette.PortLightForeground,
                    strokeWidth = MarinerSpacing.xs / 2
                )
                Spacer(modifier = Modifier.width(MarinerSpacing.sm))
            }
            if (leadingIcon != null) {
                MarinerIconGlyph(
                    icon = leadingIcon,
                    modifier = Modifier.size(MarinerSpacing.xl),
                    tint = MarinerPalette.PrimaryActionContent
                )
                Spacer(modifier = Modifier.width(MarinerSpacing.sm))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                textAlign = TextAlign.Center
            )
        }
    }
}
