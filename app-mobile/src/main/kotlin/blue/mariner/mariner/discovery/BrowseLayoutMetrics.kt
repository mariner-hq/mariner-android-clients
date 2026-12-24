package blue.mariner.mariner.discovery

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import blue.mariner.mariner.core.design.MarinerSpacing

/**
 * Measured poster-grid metrics for the mobile and tablet library Browse
 * destination. Mirrors the Apple adaptive poster columns: dense 100dp
 * minimum cards with 144dp cards for larger text, and one accessible
 * full-width row per entry at accessibility text sizes.
 */
internal object BrowseLayoutMetrics {
    private const val ACCESSIBILITY_TEXT_SCALE = 1.5f
    const val POSTER_ASPECT_RATIO = 2f / 3f
    const val MUSIC_ASPECT_RATIO = 1f

    private val minPosterWidth: Dp = MarinerSpacing.minTouchTarget * 2f + MarinerSpacing.xs
    private val largeTextMinPosterWidth: Dp = MarinerSpacing.minTouchTarget * 3f

    fun horizontalPadding(viewportWidth: Dp): Dp =
        if (viewportWidth >= MarinerSpacing.navigationRailMinWidth) {
            MarinerSpacing.xxl
        } else {
            MarinerSpacing.lg
        }

    fun gridGap(viewportWidth: Dp): Dp =
        if (viewportWidth >= MarinerSpacing.navigationRailMinWidth) {
            MarinerSpacing.lg
        } else {
            MarinerSpacing.md
        }

    fun usesAccessibleLayout(fontScale: Float): Boolean = fontScale >= ACCESSIBILITY_TEXT_SCALE

    /** Wide rows can host the title and all controls together without wrapping. */
    fun usesSingleRowHeader(viewportWidth: Dp, fontScale: Float): Boolean =
        !usesAccessibleLayout(fontScale) &&
            viewportWidth >= MarinerSpacing.minTouchTarget * 9.5f

    fun posterColumns(viewportWidth: Dp, horizontalPadding: Dp, gap: Dp, fontScale: Float): Int {
        if (usesAccessibleLayout(fontScale)) return 1
        val available = (viewportWidth - horizontalPadding * 2).coerceAtLeast(0.dp)
        val minWidth = if (fontScale > 1f) largeTextMinPosterWidth else minPosterWidth
        val columns = ((available + gap) / (minWidth + gap)).toInt()
        return columns.coerceAtLeast(1)
    }

    fun posterAspectRatio(libraryType: String): Float {
        val normalized = libraryType.trim().lowercase()
        return if (normalized == "music" || normalized == "audio") {
            MUSIC_ASPECT_RATIO
        } else {
            POSTER_ASPECT_RATIO
        }
    }
}
