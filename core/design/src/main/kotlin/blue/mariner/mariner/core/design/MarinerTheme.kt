package blue.mariner.mariner.core.design

import androidx.compose.foundation.Image
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource

private val MarinerDarkColorScheme = darkColorScheme(
    primary = MarinerPalette.Primary,
    onPrimary = MarinerPalette.OnPrimary,
    primaryContainer = MarinerPalette.PrimaryContainer,
    onPrimaryContainer = MarinerPalette.OnSurfaceVariant,
    background = MarinerPalette.Background,
    onBackground = MarinerPalette.OnSurface,
    surface = MarinerPalette.Background,
    onSurface = MarinerPalette.OnSurface,
    surfaceVariant = MarinerPalette.SurfaceVariant,
    onSurfaceVariant = MarinerPalette.OnSurfaceVariant,
    outline = MarinerPalette.Outline,
    outlineVariant = MarinerPalette.OutlineVariant,
    error = MarinerPalette.Error
)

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

@Composable
fun MarinerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MarinerDarkColorScheme,
        typography = MarinerMaterialTypography,
        content = content
    )
}

@Composable
fun PortLightMark(modifier: Modifier = Modifier, contentDescription: String? = null) {
    Image(
        painter = painterResource(R.drawable.ic_port_light),
        contentDescription = contentDescription,
        modifier = modifier
    )
}
