package blue.mariner.mariner.core.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics

@Composable
fun MarinerInlineError(
    message: String,
    retryText: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val surface = MarinerPalette.Error.copy(alpha = 0.08f)
        .compositeOver(MarinerPalette.SurfaceContainerLow)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(MarinerRadius.medium),
        color = surface
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = MarinerSpacing.lg,
                vertical = MarinerSpacing.md
            ),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.accessibleContentFor(surface, MarinerPalette.Error),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
            TextButton(
                onClick = onRetry,
                modifier = Modifier.heightIn(min = MarinerSpacing.minTouchTarget),
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MarinerPalette.accessibleContentFor(
                        surface,
                        MarinerPalette.PortLightForeground
                    ),
                    disabledContentColor = MarinerPalette.TextMuted
                )
            ) {
                Text(
                    text = retryText,
                    style = MarinerTypography.action
                )
            }
        }
    }
}
