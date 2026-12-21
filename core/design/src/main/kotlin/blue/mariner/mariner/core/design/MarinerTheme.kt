package blue.mariner.mariner.core.design

import androidx.compose.foundation.Image
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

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

private val MarinerTypography = Typography(
    displayLarge = TextStyle(
        fontSize = 40.sp,
        lineHeight = 48.sp,
        fontWeight = FontWeight.Bold
    ),
    headlineLarge = TextStyle(
        fontSize = 32.sp,
        lineHeight = 40.sp,
        fontWeight = FontWeight.SemiBold
    ),
    headlineMedium = TextStyle(
        fontSize = 24.sp,
        lineHeight = 32.sp,
        fontWeight = FontWeight.SemiBold
    ),
    bodyLarge = TextStyle(
        fontSize = 16.sp,
        lineHeight = 24.sp
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium
    )
)

@Composable
fun MarinerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MarinerDarkColorScheme,
        typography = MarinerTypography,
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
