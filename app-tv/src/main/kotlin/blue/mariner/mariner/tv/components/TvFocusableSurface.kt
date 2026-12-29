package blue.mariner.mariner.tv.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import blue.mariner.mariner.core.design.MarinerMotion
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSpacing

/** Focus treatment for a TV focusable surface. */
enum class TvFocusRingStyle {
    /** Single Port Light ring used by cards, rows and navigation controls. */
    PortLight,

    /** Two-band ring with a separating inset used by action controls. */
    Action
}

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
    stateDescription: String? = null,
    liveRegionMode: LiveRegionMode? = null,
    scaleOnFocus: Boolean = false,
    containerColor: Color = MarinerPalette.SurfaceContainerLow,
    shape: Shape = RoundedCornerShape(MarinerRadius.medium),
    idleBorder: BorderStroke? = BorderStroke(
        MarinerSpacing.xs / 2,
        MarinerPalette.OutlineVariant
    ),
    focusRingStyle: TvFocusRingStyle = TvFocusRingStyle.PortLight,
    showSelectionBorder: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val reducedMotion = MarinerMotion.LocalReducedMotion.current
    // Track focus state directly: focus interactions are not replayed to late collectors.
    var focused by remember { mutableStateOf(false) }
    // Saving a radio choice disables its group. Keep the current remote target
    // attached until focus leaves, while rejecting activation during the save.
    val keepChoiceFocus = focused && role == Role.RadioButton
    val actionRing = focusRingStyle == TvFocusRingStyle.Action
    val focusBorder = when {
        focused && (enabled || keepChoiceFocus) && !actionRing -> {
            BorderStroke(MarinerSpacing.xs, MarinerPalette.PortLight)
        }
        focused && enabled -> null
        selected == true && showSelectionBorder -> BorderStroke(
            MarinerSpacing.xs,
            MarinerPalette.Accent
        )
        else -> idleBorder
    }
    val ringModifier = if (actionRing) {
        Modifier.tvActionFocusRing(
            focused = focused && enabled,
            shape = shape,
            ringColor = MarinerPalette.FocusRing,
            separatorColor = MarinerPalette.FocusRingSeparator
        )
    } else {
        Modifier
    }
    val scale = tvFocusScale(
        focused = focused,
        enabled = enabled,
        scaleOnFocus = scaleOnFocus,
        reducedMotion = reducedMotion
    )
    // Keep the modifier chain structurally stable while focus, loading and
    // border states change so the focus target node is never recreated.
    val border = focusBorder ?: BorderStroke(0.dp, Color.Transparent)
    val surfaceModifier = modifier
        .heightIn(min = MarinerSpacing.minTouchTarget)
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clip(shape)
        .background(containerColor, shape)
        .border(border, shape)
        .then(ringModifier)
        .onFocusChanged { focused = it.isFocused }
        // Clickable owns the single focus target and key-up activation path;
        // adding a second focusable target here splits focus on remote center.
        .focusProperties { canFocus = true }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled || keepChoiceFocus,
            role = role,
            onClickLabel = onClickLabel,
            onClick = { if (enabled) onClick() }
        )
        .semantics(mergeDescendants = true) {
            if (!enabled) disabled()
            if (selected != null) this.selected = selected
            if (stateDescription != null) this.stateDescription = stateDescription
            if (liveRegionMode != null) this.liveRegion = liveRegionMode
            if (onClickLabel != null) {
                contentDescription = onClickLabel
            }
        }
    Box(modifier = surfaceModifier, content = content)
}

internal fun tvFocusScale(
    focused: Boolean,
    enabled: Boolean,
    scaleOnFocus: Boolean,
    reducedMotion: Boolean
): Float = if (focused && enabled && scaleOnFocus && !reducedMotion) {
    FOCUSED_SCALE
} else {
    1f
}

private const val FOCUSED_SCALE = 1.04f
