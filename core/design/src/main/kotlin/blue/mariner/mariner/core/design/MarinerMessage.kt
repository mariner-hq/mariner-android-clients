package blue.mariner.mariner.core.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign

@Composable
fun MarinerMessage(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
    titleModifier: Modifier = Modifier
) {
    val action = onAction
    Column(
        modifier = modifier.padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        PortLightMark(
            modifier = Modifier.size(MarinerSpacing.minTouchTarget),
            contentDescription = null
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MarinerPalette.OnSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .semantics { heading() }
                .then(titleModifier)
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MarinerPalette.OnSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (actionText != null && action != null) {
            MarinerPrimaryButton(
                text = actionText,
                onClick = action
            )
        }
    }
}
