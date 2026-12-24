package blue.mariner.mariner.navigation

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSpacing

/** Shared surface, tonal and motion language for persistent mobile navigation. */
internal object MarinerNavigationChrome {
    /** True capsule silhouette for the floating phone tab bar. */
    val BarSurfaceShape: RoundedCornerShape = RoundedCornerShape(percent = 50)

    /** Softly rounded panel that matches the phone chrome on the persistent rail. */
    val RailSurfaceShape: RoundedCornerShape = RoundedCornerShape(MarinerRadius.large)

    /** True capsule selection highlight shared by the phone bar and rail. */
    val SelectionShape: RoundedCornerShape = RoundedCornerShape(percent = 50)

    val HairlineWidth: Dp = MarinerSpacing.xs / 4
    val ShadowElevation: Dp = MarinerSpacing.xs
    const val HAIRLINE_ALPHA: Float = 0.28f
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

    /**
     * Elevated tonal container for the selected destination. The highest
     * container step keeps the selection clearly separated from the bar and
     * rail surface while remaining inside the semantic surface ramp.
     */
    fun selectionContainerColor(): Color = MarinerPalette.SurfaceContainerHighest

    @Composable
    fun selectedContentColor(): Color = MarinerPalette.accessibleContentFor(
        container = selectionContainerColor(),
        preferred = MarinerPalette.PortLight,
        backdrops = listOf(
            MarinerPalette.SurfaceContainer,
            MarinerPalette.Background
        )
    )

    @Composable
    fun unselectedContentColor(): Color = MarinerPalette.accessibleContentFor(
        container = MarinerPalette.SurfaceContainer,
        preferred = MarinerPalette.OnSurfaceVariant,
        backdrops = listOf(
            MarinerPalette.SurfaceContainer,
            MarinerPalette.Background
        )
    )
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
    .background(MarinerPalette.SurfaceContainer)
    .border(
        width = MarinerNavigationChrome.HairlineWidth,
        color = MarinerPalette.OutlineVariant.copy(
            alpha = MarinerNavigationChrome.HAIRLINE_ALPHA
        ),
        shape = shape
    )
