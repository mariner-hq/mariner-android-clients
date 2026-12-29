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
    val base = if (isLight) lightColorScheme() else darkColorScheme()
    val background = resolved("background", base.background)
    val onSurface = resolved("on-surface", resolved("on-background", base.onSurface))
    val onBackground = resolved("on-background", resolved("on-surface", base.onBackground))
    val surface = resolved("surface", background)
    val onSurfaceVariant = resolved("on-surface-variant", resolved("muted-foreground", onSurface))
    val primary = resolved("primary", base.primary)
    val onPrimary = resolved("on-primary", resolved("primary-foreground", base.onPrimary))
    val primaryContainer = resolved("primary-container", base.primaryContainer)
    val onPrimaryContainer = resolved("on-primary-container", onSurfaceVariant)
    val secondary = resolved("secondary", primary)
    val onSecondary = resolved("on-secondary", resolved("secondary-foreground", onPrimary))
    val secondaryContainer = resolved("secondary-container", primaryContainer)
    val onSecondaryContainer = resolved("on-secondary-container", onSurfaceVariant)
    val tertiary = resolved("tertiary", primary)
    val onTertiary = resolved("on-tertiary", resolved("tertiary-foreground", onPrimary))
    val tertiaryContainer = resolved("tertiary-container", primaryContainer)
    val onTertiaryContainer = resolved("on-tertiary-container", onSurfaceVariant)
    val surfaceContainer = resolved("surface-container", resolved("card", base.surfaceContainer))
    val surfaceContainerHigh = resolved("surface-container-high", surfaceContainer)
    val surfaceContainerHighest = resolved("surface-container-highest", surfaceContainerHigh)
    val surfaceContainerLow = resolved(
        "surface-container-low",
        resolved("muted", base.surfaceContainerLow)
    )
    val surfaceContainerLowest = resolved("surface-container-lowest", base.surfaceContainerLowest)
    val inverseSurface = resolved("inverse-surface", onSurface)
    val inverseOnSurface = resolved("inverse-on-surface", background)
    val error = resolved("error", base.error)
    val onError = resolved("on-error", resolved("destructive-foreground", background))
    val errorContainer = resolved("error-container", error)
    val onErrorContainer = resolved(
        "on-error-container",
        resolved("destructive-foreground", onSurface)
    )
    val primaryFixed = resolved("primary-fixed", primaryContainer)
    val primaryFixedDim = resolved("primary-fixed-dim", primary)
    val secondaryFixed = resolved("secondary-fixed", secondaryContainer)
    val secondaryFixedDim = resolved("secondary-fixed-dim", secondary)
    val tertiaryFixed = resolved("tertiary-fixed", tertiaryContainer)
    val tertiaryFixedDim = resolved("tertiary-fixed-dim", tertiary)
    return base.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        inversePrimary = resolved("inverse-primary", primary),
        secondary = secondary,
        onSecondary = onSecondary,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecondaryContainer,
        tertiary = tertiary,
        onTertiary = onTertiary,
        tertiaryContainer = tertiaryContainer,
        onTertiaryContainer = onTertiaryContainer,
        background = background,
        onBackground = onBackground,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = resolved("surface-variant", surfaceContainerHigh),
        onSurfaceVariant = onSurfaceVariant,
        surfaceTint = resolved("surface-tint", primary),
        inverseSurface = inverseSurface,
        inverseOnSurface = inverseOnSurface,
        error = error,
        onError = onError,
        errorContainer = errorContainer,
        onErrorContainer = onErrorContainer,
        outline = resolved("outline", resolved("border", base.outline)),
        outlineVariant = resolved("outline-variant", resolved("border", base.outlineVariant)),
        scrim = resolved("overlay-scrim", base.scrim),
        surfaceBright = resolved("surface-bright", background),
        surfaceDim = resolved("surface-dim", background),
        surfaceContainer = surfaceContainer,
        surfaceContainerHigh = surfaceContainerHigh,
        surfaceContainerHighest = surfaceContainerHighest,
        surfaceContainerLow = surfaceContainerLow,
        surfaceContainerLowest = surfaceContainerLowest,
        primaryFixed = primaryFixed,
        primaryFixedDim = primaryFixedDim,
        onPrimaryFixed = resolved("on-primary-fixed", onPrimaryContainer),
        onPrimaryFixedVariant = resolved("on-primary-fixed-variant", onPrimaryContainer),
        secondaryFixed = secondaryFixed,
        secondaryFixedDim = secondaryFixedDim,
        onSecondaryFixed = resolved("on-secondary-fixed", onSecondaryContainer),
        onSecondaryFixedVariant = resolved("on-secondary-fixed-variant", onSecondaryContainer),
        tertiaryFixed = tertiaryFixed,
        tertiaryFixedDim = tertiaryFixedDim,
        onTertiaryFixed = resolved("on-tertiary-fixed", onTertiaryContainer),
        onTertiaryFixedVariant = resolved("on-tertiary-fixed-variant", onTertiaryContainer)
    )
}

@Composable
fun MarinerTheme(content: @Composable () -> Unit) {
    val snapshot = MarinerThemeRuntime.current
    val colorScheme = remember(snapshot) { snapshot.materialColorScheme() }
    val reducedMotion = MarinerMotion.rememberReducedMotion()
    CompositionLocalProvider(
        LocalMarinerThemeSnapshot provides snapshot,
        MarinerMotion.LocalReducedMotion provides reducedMotion
    ) {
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
