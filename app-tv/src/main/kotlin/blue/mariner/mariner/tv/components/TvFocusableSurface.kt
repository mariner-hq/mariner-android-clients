package blue.mariner.mariner.tv.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSpacing

/**
 * TV-ready focusable surface with a visible D-pad focus ring. Uses semantic
 * palette/spacing/radius tokens only and never relies on touch hover states.
 */
@Composable
fun TvFocusableSurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    role: Role = Role.Button,
    onClickLabel: String? = null,
    selected: Boolean? = null,
    scaleOnFocus: Boolean = false,
    containerColor: Color = MarinerPalette.SurfaceContainerLow,
    shape: Shape = RoundedCornerShape(MarinerRadius.medium),
    content: @Composable BoxScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    // Track focus state directly: focus interactions are not replayed to late collectors.
    var focused by remember { mutableStateOf(false) }
    val focusBorder = when {
        focused && enabled -> BorderStroke(MarinerSpacing.xs, MarinerPalette.PortLight)
        selected == true -> BorderStroke(MarinerSpacing.xs, MarinerPalette.Accent)
        else -> BorderStroke(MarinerSpacing.xs / 2, MarinerPalette.OutlineVariant)
    }
    val scale = if (focused && enabled && scaleOnFocus) FOCUSED_SCALE else 1f
    val surfaceModifier = modifier
        .heightIn(min = MarinerSpacing.minTouchTarget)
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clip(shape)
        .background(containerColor, shape)
        .border(focusBorder, shape)
        .onFocusChanged { focused = it.isFocused }
        .onKeyEvent { keyEvent ->
            if (!enabled || keyEvent.type != KeyEventType.KeyUp) {
                false
            } else if (
                keyEvent.key == Key.DirectionCenter ||
                keyEvent.key == Key.Enter ||
                keyEvent.key == Key.NumPadEnter
            ) {
                onClick()
                true
            } else {
                false
            }
        }
        .focusable(
            enabled = enabled,
            interactionSource = interactionSource
        )
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            role = role,
            onClickLabel = onClickLabel,
            onClick = onClick
        )
        .semantics(mergeDescendants = true) {
            if (!enabled) disabled()
            if (selected != null) this.selected = selected
            if (onClickLabel != null) {
                contentDescription = onClickLabel
            }
        }
    Box(modifier = surfaceModifier, content = content)
}

private const val FOCUSED_SCALE = 1.04f
