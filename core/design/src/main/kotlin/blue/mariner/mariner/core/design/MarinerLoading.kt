package blue.mariner.mariner.core.design

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

@Composable
fun MarinerLoading(contentDescription: String, modifier: Modifier = Modifier) {
    val description = contentDescription
    Box(
        modifier = modifier
            .defaultMinSize(
                minWidth = MarinerSpacing.minTouchTarget,
                minHeight = MarinerSpacing.minTouchTarget
            )
            .semantics { this.contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(MarinerSpacing.xxl),
            color = MarinerPalette.PortLightForeground,
            trackColor = MarinerPalette.SurfaceContainerHigh,
            strokeWidth = MarinerSpacing.xs
        )
    }
}
