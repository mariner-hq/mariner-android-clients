package blue.mariner.mariner.tv.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import blue.mariner.mariner.core.design.LocalMarinerThemeSnapshot
import blue.mariner.mariner.core.design.MarinerContrast
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerThemeSnapshot

/**
 * Colours painted over cinematic TV hero artwork. The directional scrim uses
 * the resolved canvas background as its pigment so light themes protect dark
 * copy and dark themes protect light copy. The foreground is resolved against
 * the worst-case bright and dark photographic frames at the lightest gradient
 * stop; any token pair that cannot clear 4.5:1 falls back to the embedded
 * scheme pair so custom and low-contrast themes stay legible.
 */
@Immutable
internal data class TvHeroMediaColors(
    val scrim: Color,
    val content: Color,
    val mutedContent: Color,
    val accent: Color
)

@Composable
internal fun tvHeroMediaColors(): TvHeroMediaColors {
    val snapshot = LocalMarinerThemeSnapshot.current
    val background = MaterialTheme.colorScheme.background
    val onSurface = MaterialTheme.colorScheme.onSurface
    val onMedia = MarinerPalette.OnMedia
    val accent = MarinerPalette.PortLight
    return remember(background, onSurface, onMedia, accent, snapshot.isLight) {
        resolveTvHeroMediaColors(
            background = background,
            onSurface = onSurface,
            onMedia = onMedia,
            accent = accent,
            isLight = snapshot.isLight
        )
    }
}

internal fun resolveTvHeroMediaColors(
    background: Color,
    onSurface: Color,
    onMedia: Color,
    accent: Color,
    isLight: Boolean
): TvHeroMediaColors {
    val preferredContent = if (isLight) onSurface else onMedia
    val fallbackContent = embeddedContent(isLight)
    val candidates = listOf(
        preferredContent,
        fallbackContent,
        onMedia,
        onSurface
    )
    val resolvedScrim: Color
    val resolvedContent: Color
    val preferredForCanvas = candidates.firstOrNull {
        isLegible(it, background, TV_HERO_TEXT_MIN_SCRIM_ALPHA)
    }
    if (preferredForCanvas != null) {
        resolvedScrim = background
        resolvedContent = preferredForCanvas
    } else {
        val darkScrim = semanticDarkScrim
        val darkContent = embeddedContent(isLight = false)
        resolvedScrim = darkScrim
        resolvedContent = if (isLegible(darkContent, darkScrim, TV_HERO_TEXT_MIN_SCRIM_ALPHA)) {
            darkContent
        } else {
            fallbackContent
        }
    }
    val mutedCandidate = resolvedContent.copy(alpha = MUTED_CONTENT_ALPHA)
    val resolvedMuted = if (
        isLegible(mutedCandidate, resolvedScrim, TV_HERO_TEXT_MIN_SCRIM_ALPHA)
    ) {
        mutedCandidate
    } else {
        resolvedContent
    }
    val resolvedAccent = if (isLegible(accent, resolvedScrim, TV_HERO_ACCENT_SCRIM_ALPHA)) {
        accent
    } else {
        resolvedContent
    }
    return TvHeroMediaColors(
        scrim = resolvedScrim,
        content = resolvedContent,
        mutedContent = resolvedMuted,
        accent = resolvedAccent
    )
}

private fun embeddedContent(isLight: Boolean): Color {
    val baseline = if (isLight) {
        MarinerThemeSnapshot.MarinerLight
    } else {
        MarinerThemeSnapshot.MarinerDark
    }
    val token = if (isLight) ON_SURFACE_TOKEN else ON_MEDIA_TOKEN
    return baseline.color(token)
        ?: baseline.color(ON_MEDIA_TOKEN)
        ?: MarinerPalette.backgroundFor(MarinerThemeSnapshot.MarinerDark)
}

private fun isLegible(content: Color, scrim: Color, scrimAlpha: Float): Boolean =
    WORST_CASE_MEDIA_FRAMES.all { frame ->
        val renderedScrim = scrim.copy(alpha = scrimAlpha).compositeOver(frame)
        val renderedContent = content.compositeOver(renderedScrim)
        MarinerContrast.contrastRatio(renderedContent, renderedScrim) >=
            MarinerContrast.MIN_TEXT_CONTRAST
    }

private val WORST_CASE_MEDIA_FRAMES = listOf(Color.White, Color.Black)

private val semanticDarkScrim: Color =
    MarinerThemeSnapshot.MarinerDark.color(OVERLAY_SCRIM_TOKEN)
        ?: MarinerPalette.backgroundFor(MarinerThemeSnapshot.MarinerDark)

/** Lightest gradient stop used behind hero copy so normal text stays legible. */
internal const val TV_HERO_TEXT_MIN_SCRIM_ALPHA = 0.62f

/** Lightest stop used behind start-side accent labels. */
internal const val TV_HERO_ACCENT_SCRIM_ALPHA = 0.86f

private const val OVERLAY_SCRIM_TOKEN = "overlay-scrim"
private const val ON_MEDIA_TOKEN = "on-media"
private const val ON_SURFACE_TOKEN = "on-surface"
private const val MUTED_CONTENT_ALPHA = 0.88f
