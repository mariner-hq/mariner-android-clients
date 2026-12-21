package blue.mariner.mariner.core.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection

/**
 * Stable top bar for discovery screens. Callers provide localized text and callbacks.
 * The back control is rendered only when both [backContentDescription] and [onBack] are
 * supplied, and the action only when both [actionText] and [onAction] are supplied.
 */
@Composable
fun MarinerTopBar(
    title: String,
    modifier: Modifier = Modifier,
    backContentDescription: String? = null,
    onBack: (() -> Unit)? = null,
    actionText: String? = null,
    onAction: (() -> Unit)? = null
) {
    val handleBack = onBack
    val handleAction = onAction
    val layoutDirection = LocalLayoutDirection.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MarinerPalette.Background,
        contentColor = MarinerPalette.OnSurface
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = MarinerSpacing.minTouchTarget)
                .padding(horizontal = MarinerSpacing.sm, vertical = MarinerSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            if (backContentDescription != null && handleBack != null) {
                MarinerBackButton(
                    contentDescription = backContentDescription,
                    onClick = handleBack,
                    layoutDirection = layoutDirection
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
            if (actionText != null && handleAction != null) {
                TextButton(
                    onClick = handleAction,
                    modifier = Modifier.heightIn(min = MarinerSpacing.minTouchTarget),
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MarinerPalette.PortLight,
                        disabledContentColor = MarinerPalette.TextMuted
                    )
                ) {
                    Text(
                        text = actionText,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@Composable
private fun MarinerBackButton(
    contentDescription: String,
    onClick: () -> Unit,
    layoutDirection: LayoutDirection
) {
    val description = contentDescription
    Box(
        modifier = Modifier
            .size(MarinerSpacing.minTouchTarget)
            .clip(RoundedCornerShape(MarinerRadius.medium))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(MarinerSpacing.xxl)) {
            val isRtl = layoutDirection == LayoutDirection.Rtl
            val width = size.width
            val height = size.height
            val tipX = if (isRtl) width * 0.8f else width * 0.2f
            val armX = if (isRtl) width * 0.56f else width * 0.44f
            val shaftEndX = if (isRtl) width * 0.2f else width * 0.8f
            val arrowPath = Path().apply {
                moveTo(armX, height * 0.25f)
                lineTo(tipX, height * 0.5f)
                lineTo(armX, height * 0.75f)
                moveTo(tipX, height * 0.5f)
                lineTo(shaftEndX, height * 0.5f)
            }
            drawPath(
                path = arrowPath,
                color = MarinerPalette.OnSurface,
                style = Stroke(
                    width = MarinerSpacing.xs.toPx() / 2,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }
    }
}
