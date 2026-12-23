package blue.mariner.mariner.playback

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerThemeSnapshot

/**
 * Colours painted directly over video. Light-theme surface tokens are light,
 * so playback chrome always pairs a verified dark media scrim and backdrop with
 * legible on-media content in both schemes. Server tokens that would make the
 * scrim or content illegible fall back to the embedded dark semantic tokens.
 */
@Immutable
internal data class PlaybackMediaColors(
    val scrim: Color,
    val content: Color,
    val mutedContent: Color,
    val backdrop: Color
)

@Composable
internal fun playbackMediaColors(): PlaybackMediaColors {
    val scrim = MaterialTheme.colorScheme.scrim
    val onMedia = MarinerPalette.OnMedia
    return remember(scrim, onMedia) {
        resolvePlaybackMediaColors(scrim = scrim, onMedia = onMedia)
    }
}

internal fun resolvePlaybackMediaColors(scrim: Color, onMedia: Color): PlaybackMediaColors {
    val resolvedScrim = if (isLegibleMediaScrim(scrim)) scrim else semanticFallbackScrim
    val resolvedContent = if (isLegibleMediaContent(onMedia, resolvedScrim)) {
        onMedia
    } else {
        semanticFallbackContent
    }
    return PlaybackMediaColors(
        scrim = resolvedScrim,
        content = resolvedContent,
        mutedContent = resolvedContent.copy(alpha = MUTED_CONTENT_ALPHA),
        backdrop = resolvedScrim.copy(alpha = 1f)
    )
}

private fun isLegibleMediaScrim(scrim: Color): Boolean {
    if (scrim.luminance() > MAX_MEDIA_SCRIM_LUMINANCE) return false
    val content = semanticFallbackContent
    return hasMediaContrast(scrim, content) &&
        hasMediaContrast(scrim, content.copy(alpha = MUTED_CONTENT_ALPHA))
}

private fun isLegibleMediaContent(content: Color, scrim: Color): Boolean =
    hasMediaContrast(scrim, content) &&
        hasMediaContrast(scrim, content.copy(alpha = MUTED_CONTENT_ALPHA))

private fun hasMediaContrast(scrim: Color, content: Color): Boolean =
    WORST_CASE_MEDIA_FRAMES.all { frame ->
        val renderedScrim = scrim.copy(alpha = MIN_MEDIA_SCRIM_ALPHA).compositeOver(frame)
        val renderedContent = content.compositeOver(renderedScrim)
        contrastRatio(renderedContent, renderedScrim) >= MIN_MEDIA_CONTRAST
    }

private val WORST_CASE_MEDIA_FRAMES = listOf(Color.White, Color.Black)

private val semanticFallbackScrim: Color =
    MarinerThemeSnapshot.MarinerDark.color(OVERLAY_SCRIM_TOKEN)
        ?: MarinerPalette.backgroundFor(MarinerThemeSnapshot.MarinerDark)

private val semanticFallbackContent: Color =
    MarinerThemeSnapshot.MarinerDark.color(ON_MEDIA_TOKEN)
        ?: MarinerPalette.backgroundFor(MarinerThemeSnapshot.MarinerLight)

private fun contrastRatio(first: Color, second: Color): Float {
    val firstLuminance = first.luminance()
    val secondLuminance = second.luminance()
    val lighter = maxOf(firstLuminance, secondLuminance)
    val darker = minOf(firstLuminance, secondLuminance)
    return (lighter + LUMINANCE_OFFSET) / (darker + LUMINANCE_OFFSET)
}

/** Lightest gradient stop used by in-player chrome so content stays legible. */
internal const val PLAYBACK_CHROME_MIN_SCRIM_ALPHA = 0.70f

private const val OVERLAY_SCRIM_TOKEN = "overlay-scrim"
private const val ON_MEDIA_TOKEN = "on-media"
private const val MAX_MEDIA_SCRIM_LUMINANCE = 0.05f
private const val MIN_MEDIA_SCRIM_ALPHA = 0.78f
private const val MIN_MEDIA_CONTRAST = 4.5f
private const val MUTED_CONTENT_ALPHA = 0.88f
private const val LUMINANCE_OFFSET = 0.05f
