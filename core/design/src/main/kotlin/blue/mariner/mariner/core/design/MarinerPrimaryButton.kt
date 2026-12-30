package blue.mariner.mariner.core.design

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign

@Composable
fun MarinerPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    leadingIcon: MarinerIcon? = null,
    useBrandAccent: Boolean = false
) {
    val snapshot = LocalMarinerThemeSnapshot.current
    val colors = if (useBrandAccent) {
        MarinerPalette.portLightActionColors(snapshot)
    } else {
        MarinerPalette.primaryActionColors(snapshot)
    }
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = MarinerSpacing.minTouchTarget).semantics {
            if (loading) progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
        },
        enabled = enabled && !loading,
        contentPadding = MarinerActionPadding,
        shape = RoundedCornerShape(MarinerRadius.medium),
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.container,
            contentColor = colors.content,
            disabledContainerColor = MarinerPalette.SurfaceContainerHigh,
            disabledContentColor = MarinerPalette.TextMuted
        )
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(MarinerSpacing.xl).clearAndSetSemantics {},
                color = MarinerPalette.PortLightForeground,
                strokeWidth = MarinerSpacing.xs / 2
            )
        } else if (leadingIcon != null) {
            MarinerIconGlyph(
                icon = leadingIcon,
                modifier = Modifier.size(MarinerSpacing.xl),
                tint = LocalContentColor.current
            )
        }
        if (loading || leadingIcon != null) Spacer(Modifier.width(MarinerSpacing.sm))
        Text(text = text, style = MarinerTypography.action, textAlign = TextAlign.Center)
    }
}

internal val MarinerActionPadding = PaddingValues(
    horizontal = MarinerSpacing.lg,
    vertical = MarinerSpacing.md
)
