package blue.mariner.mariner.core.design

import androidx.compose.foundation.Image
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource

/** Active snapshot for composables that inspect layout or capabilities. */
val LocalMarinerThemeSnapshot = staticCompositionLocalOf { MarinerThemeSnapshot.MarinerDark }

private val MarinerMaterialTypography = Typography(
    displayLarge = MarinerTypography.displayLarge,
    headlineLarge = MarinerTypography.headlineLarge,
    headlineMedium = MarinerTypography.headlineMedium,
    titleLarge = MarinerTypography.titleLarge,
    titleMedium = MarinerTypography.titleMedium,
    bodyLarge = MarinerTypography.bodyLarge,
    bodyMedium = MarinerTypography.bodyMedium,
    bodySmall = MarinerTypography.bodySmall,
    labelLarge = MarinerTypography.labelLarge,
    labelMedium = MarinerTypography.labelMedium
)

private fun MarinerThemeSnapshot.materialColorScheme(): ColorScheme {
    fun resolved(token: String, fallback: Color): Color = color(token) ?: fallback
    val background = resolved("background", Color.Black)
    val surfaceContainer = resolved("surface-container", background)
    val surfaceContainerHigh = resolved("surface-container-high", surfaceContainer)
    val surfaceContainerHighest = resolved("surface-container-highest", surfaceContainerHigh)
    val surfaceContainerLow = resolved("surface-container-low", background)
    val surfaceContainerLowest = resolved("surface-container-lowest", surfaceContainerLow)
    val primary = resolved("primary", Color.White)
    val onPrimary = resolved("on-primary", background)
    val primaryContainer = resolved("primary-container", surfaceContainer)
    val onSurface = resolved("on-surface", Color.White)
    val onSurfaceVariant = resolved("on-surface-variant", onSurface)
    val error = resolved("error", Color.Red)
    val base = if (isLight) lightColorScheme() else darkColorScheme()
    return base.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = resolved("on-primary-container", onSurfaceVariant),
        secondary = resolved("secondary", primary),
        onSecondary = resolved("on-secondary", onPrimary),
        secondaryContainer = resolved("secondary-container", primaryContainer),
        onSecondaryContainer = resolved("on-secondary-container", onSurfaceVariant),
        tertiary = resolved("tertiary", primary),
        onTertiary = resolved("on-tertiary", onPrimary),
        tertiaryContainer = resolved("tertiary-container", primaryContainer),
        onTertiaryContainer = resolved("on-tertiary-container", onSurfaceVariant),
        background = background,
        onBackground = onSurface,
        surface = background,
        onSurface = onSurface,
        surfaceVariant = resolved("surface-variant", surfaceContainerHigh),
        onSurfaceVariant = onSurfaceVariant,
        surfaceTint = primary,
        inverseSurface = resolved("inverse-surface", onSurface),
        inverseOnSurface = resolved("inverse-on-surface", background),
        error = error,
        onError = resolved("on-error", background),
        errorContainer = resolved("error-container", error),
        onErrorContainer = resolved("on-error-container", onSurface),
        outline = resolved("outline", onSurfaceVariant),
        outlineVariant = resolved("outline-variant", surfaceContainerHighest),
        scrim = resolved("overlay-scrim", Color.Black),
        surfaceBright = resolved("surface-bright", background),
        surfaceDim = resolved("surface-dim", background),
        surfaceContainer = surfaceContainer,
        surfaceContainerHigh = surfaceContainerHigh,
        surfaceContainerHighest = surfaceContainerHighest,
        surfaceContainerLow = surfaceContainerLow,
        surfaceContainerLowest = surfaceContainerLowest
    )
}

@Composable
fun MarinerTheme(content: @Composable () -> Unit) {
    val snapshot = MarinerThemeRuntime.current
    val colorScheme = remember(snapshot) { snapshot.materialColorScheme() }
    CompositionLocalProvider(LocalMarinerThemeSnapshot provides snapshot) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = MarinerMaterialTypography,
            content = content
        )
    }
}

@Composable
fun PortLightMark(modifier: Modifier = Modifier, contentDescription: String? = null) {
    Image(
        painter = painterResource(R.drawable.ic_port_light),
        contentDescription = contentDescription,
        modifier = modifier
    )
}
