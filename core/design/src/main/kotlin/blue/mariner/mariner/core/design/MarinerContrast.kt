package blue.mariner.mariner.core.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver

/**
 * Shared WCAG contrast helpers for semantic theme tokens. Alpha tokens are
 * composited against the actual surface before their ratio is measured, so a
 * foreground is judged against the pixels a viewer sees.
 */
object MarinerContrast {
    const val MIN_TEXT_CONTRAST: Float = 4.5f
    const val MIN_ICON_CONTRAST: Float = 3f

    internal val TrustedBlack: Color = Color.Black
    internal val TrustedWhite: Color = Color.White

    private val TRUSTED_FOREGROUNDS = listOf(TrustedBlack, TrustedWhite)
    private val TRUSTED_BACKDROPS = listOf(TrustedBlack, TrustedWhite)

    /** WCAG contrast ratio between two opaque colours. */
    fun contrastRatio(first: Color, second: Color): Float {
        val firstOpaque = first.copy(alpha = 1f).toThemeColor()
        val secondOpaque = second.copy(alpha = 1f).toThemeColor()
        return firstOpaque.contrastRatio(secondOpaque).toFloat()
    }

    /** WCAG contrast ratio of foreground over background composited on backdrop. */
    fun compositedContrastRatio(foreground: Color, background: Color, backdrop: Color): Float {
        val renderedBackground = if (background.alpha >= 1f) {
            background
        } else {
            background.compositeOver(backdrop.copy(alpha = 1f))
        }
        val renderedForeground = if (foreground.alpha >= 1f) {
            foreground
        } else {
            foreground.compositeOver(renderedBackground)
        }
        return contrastRatio(renderedForeground, renderedBackground)
    }

    /**
     * Keeps [preferred] when it meets [minimumContrast] over every [backdrops]
     * composite; otherwise returns the strongest accessible semantic
     * alternative, then a trusted black/white extreme if every semantic
     * alternative fails.
     */
    fun accessibleForeground(
        background: Color,
        preferred: Color,
        alternatives: List<Color>,
        backdrops: List<Color>,
        minimumContrast: Float = MIN_TEXT_CONTRAST
    ): Color = resolveAccessibleForeground(
        background = background,
        preferred = preferred,
        alternatives = alternatives,
        backdrops = backdrops,
        minimumContrast = minimumContrast
    ).color

    internal data class AccessibleForeground(val color: Color, val meetsMinimum: Boolean)

    /**
     * Keeps [preferred] when it clears [minimumContrast] on every opaque
     * surface in [surfaces]; otherwise returns the strongest semantic
     * alternative, then a trusted black/white extreme. Used by cached
     * semantic accent tokens so cards never run per-item contrast scans.
     */
    internal fun resolveAccessibleForegroundOnSurfaces(
        surfaces: List<Color>,
        preferred: Color,
        alternatives: List<Color>,
        minimumContrast: Float = MIN_TEXT_CONTRAST
    ): AccessibleForeground {
        val resolvedSurfaces = surfaces.ifEmpty { TRUSTED_BACKDROPS }
        fun worstContrast(color: Color): Float = resolvedSurfaces.minOf { surface ->
            compositedContrastRatio(color, surface, surface)
        }
        val preferredContrast = worstContrast(preferred)
        if (preferredContrast >= minimumContrast) {
            return AccessibleForeground(preferred, meetsMinimum = true)
        }
        var bestColor = preferred
        var bestContrast = preferredContrast
        for (alternative in alternatives) {
            val contrast = worstContrast(alternative)
            if (contrast > bestContrast) {
                bestColor = alternative
                bestContrast = contrast
            }
        }
        if (bestContrast >= minimumContrast) {
            return AccessibleForeground(bestColor, meetsMinimum = true)
        }
        for (extreme in TRUSTED_FOREGROUNDS) {
            val contrast = worstContrast(extreme)
            if (contrast > bestContrast) {
                bestColor = extreme
                bestContrast = contrast
            }
        }
        return AccessibleForeground(bestColor, meetsMinimum = bestContrast >= minimumContrast)
    }

    internal fun resolveAccessibleForeground(
        background: Color,
        preferred: Color,
        alternatives: List<Color>,
        backdrops: List<Color>,
        minimumContrast: Float = MIN_TEXT_CONTRAST
    ): AccessibleForeground {
        val surfaces = backdrops.ifEmpty { TRUSTED_BACKDROPS }
        val opaqueBackground = background.alpha >= 1f
        fun worstContrast(color: Color): Float = if (opaqueBackground) {
            compositedContrastRatio(color, background, background)
        } else {
            surfaces.minOf { backdrop ->
                compositedContrastRatio(color, background, backdrop)
            }
        }
        val preferredContrast = worstContrast(preferred)
        if (preferredContrast >= minimumContrast) {
            return AccessibleForeground(preferred, meetsMinimum = true)
        }
        var bestColor = preferred
        var bestContrast = preferredContrast
        for (alternative in alternatives) {
            val contrast = worstContrast(alternative)
            if (contrast > bestContrast) {
                bestColor = alternative
                bestContrast = contrast
            }
        }
        if (bestContrast >= minimumContrast) {
            return AccessibleForeground(bestColor, meetsMinimum = true)
        }
        for (extreme in TRUSTED_FOREGROUNDS) {
            val contrast = worstContrast(extreme)
            if (contrast > bestContrast) {
                bestColor = extreme
                bestContrast = contrast
            }
        }
        return AccessibleForeground(bestColor, meetsMinimum = bestContrast >= minimumContrast)
    }

    private fun Color.toThemeColor(): ThemeColor = ThemeColor(
        red = red.toDouble(),
        green = green.toDouble(),
        blue = blue.toDouble(),
        alpha = 1.0
    )
}
