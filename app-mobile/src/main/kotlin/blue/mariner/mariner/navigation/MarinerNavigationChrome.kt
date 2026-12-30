package blue.mariner.mariner.navigation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.Dp
import blue.mariner.mariner.core.design.MarinerMotion
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSpacing

/** Shared surface, tonal and motion language for persistent mobile navigation. */
internal object MarinerNavigationChrome {
    /** True capsule silhouette for the floating phone tab bar. */
    val BarSurfaceShape: RoundedCornerShape = RoundedCornerShape(percent = 50)

    /** Softly rounded panel that matches the phone chrome on the persistent rail. */
    val RailSurfaceShape: RoundedCornerShape = RoundedCornerShape(MarinerRadius.large)

    /** Keep long labels clear of the ripple clip in narrow rail slots. */
    val SelectionShape: RoundedCornerShape = RoundedCornerShape(MarinerRadius.medium)

    val HairlineWidth: Dp = MarinerSpacing.xs / 8
    val ShadowElevation: Dp = MarinerSpacing.xs
    const val SELECTION_DURATION_MILLIS: Int = 180

    fun selectionDurationMillis(reducedMotion: Boolean): Int = if (reducedMotion) {
        0
    } else {
        SELECTION_DURATION_MILLIS
    }

    fun selectionAnimationSpec(reducedMotion: Boolean): AnimationSpec<Color> = if (reducedMotion) {
        snap()
    } else {
        tween(
            durationMillis = selectionDurationMillis(reducedMotion),
            easing = FastOutSlowInEasing
        )
    }

    private val surfaceTop: Color
        get() = MarinerPalette.OnSurface.copy(alpha = 0.08f)
            .compositeOver(MarinerPalette.SurfaceContainer)

    private val selectionWash: Color get() = MarinerPalette.PortLight.copy(alpha = 0.12f)

    private val surfaceStops: List<Color>
        get() = listOf(surfaceTop, MarinerPalette.SurfaceContainer)

    fun surfaceBrush(): Brush = Brush.verticalGradient(surfaceStops)

    data class ItemColors(val tint: Color, val wash: Color)

    @Composable
    fun itemColors(selected: Boolean): ItemColors {
        val reducedMotion = MarinerMotion.LocalReducedMotion.current
        val spec = remember(reducedMotion) { selectionAnimationSpec(reducedMotion) }
        val stops = surfaceStops
        val accent = selectionWash
        // Check both ends of the surface gradient with and without the radial wash.
        val foreground = MarinerPalette.accessibleContentFor(
            container = Color.Transparent,
            preferred = if (selected) MarinerPalette.PortLight else MarinerPalette.OnSurfaceVariant,
            backdrops = if (selected) stops + stops.map { accent.compositeOver(it) } else stops
        )
        val tint by animateColorAsState(foreground, spec, label = "navigation-tint")
        val wash by animateColorAsState(
            targetValue = if (selected) accent else accent.copy(alpha = 0f),
            animationSpec = spec,
            label = "navigation-wash"
        )
        return ItemColors(tint, wash)
    }
}

/** Inset tonal surface shared by the bottom tab bar and rail. */
internal fun Modifier.navigationChromeSurface(
    shape: RoundedCornerShape = MarinerNavigationChrome.BarSurfaceShape
): Modifier = this
    .shadow(
        elevation = MarinerNavigationChrome.ShadowElevation,
        shape = shape,
        clip = false,
        ambientColor = MarinerPalette.OverlayScrim,
        spotColor = MarinerPalette.OverlayScrim
    )
    .clip(shape)
    .background(MarinerNavigationChrome.surfaceBrush())
    .border(
        width = MarinerNavigationChrome.HairlineWidth,
        brush = Brush.verticalGradient(
            listOf(
                MarinerPalette.OnSurface.copy(alpha = 0.32f),
                MarinerPalette.OnSurface.copy(alpha = 0.08f)
            )
        ),
        shape = shape
    )

internal fun Modifier.navigationSelection(wash: Color): Modifier {
    val target = clip(MarinerNavigationChrome.SelectionShape)
    if (wash.alpha == 0f) return target
    return target.background(
        Brush.radialGradient(
            0.55f to wash,
            1f to wash.copy(alpha = 0f)
        )
    )
}
