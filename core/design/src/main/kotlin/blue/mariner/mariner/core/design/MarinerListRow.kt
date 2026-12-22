package blue.mariner.mariner.core.design

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign

/**
 * Accessible row for episodes, people and search results. Callers pass localized text and
 * an optional click handler; when [onClick] is null the row is read-only. Row descendants
 * are always merged so screen readers announce title, subtitle and trailing text once.
 */
@Composable
fun MarinerListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailingText: String? = null,
    onClickLabel: String? = null,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    leadingContent: (@Composable () -> Unit)? = null
) {
    val shape = RoundedCornerShape(MarinerRadius.medium)
    val handleClick = onClick
    val rowModifier = modifier
        .fillMaxWidth()
        .heightIn(min = MarinerSpacing.minTouchTarget)
        .clip(shape)
        .then(
            if (handleClick != null && enabled) {
                Modifier.clickable(
                    role = Role.Button,
                    onClickLabel = onClickLabel,
                    onClick = handleClick
                )
            } else {
                Modifier
            }
        )
        .semantics(mergeDescendants = true) {
            if (!enabled) disabled()
        }
        .padding(horizontal = MarinerSpacing.sm, vertical = MarinerSpacing.xs)
    Row(
        modifier = rowModifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        leadingContent?.invoke()
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MarinerPalette.OnSurface
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
        }
        if (trailingText != null) {
            Text(
                text = trailingText,
                style = MaterialTheme.typography.labelMedium,
                color = MarinerPalette.TextMuted,
                textAlign = TextAlign.End
            )
        }
    }
}
