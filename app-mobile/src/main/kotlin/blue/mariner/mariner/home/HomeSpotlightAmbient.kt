package blue.mariner.mariner.home

import android.graphics.Color as AndroidColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.core.graphics.get
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerImageResult
import kotlin.math.roundToInt

private const val AMBIENT_SAMPLE_GRID = 5
private const val AMBIENT_MIN_SATURATION = 0.34f
private const val AMBIENT_MAX_SATURATION = 0.72f
private const val AMBIENT_MIN_VALUE = 0.46f
private const val AMBIENT_MAX_VALUE = 0.72f

/**
 * Samples a restrained ambient tint from the already decoded stage artwork.
 * The load call shares the same cache entry as [blue.mariner.mariner.core.design.MarinerRemoteImage],
 * so no second network request or decode is performed for the same rendition.
 * The tint state is keyed by path, rendition and namespace so a changed stage
 * clears the old tint immediately instead of painting it over new artwork.
 */
@Composable
internal fun rememberHomeAmbientTint(
    path: String?,
    rendition: MarinerImageRendition,
    loader: MarinerImageLoader = MarinerImageLoader.Shared
): Color? {
    val namespace = loader.namespace
    val trimmed = path?.trim()?.takeIf(String::isNotEmpty)
    var tint by remember(loader, trimmed, rendition, namespace) {
        mutableStateOf<Color?>(null)
    }
    LaunchedEffect(loader, trimmed, rendition, namespace) {
        tint = null
        if (trimmed == null) return@LaunchedEffect
        when (val result = loader.load(trimmed, rendition)) {
            is MarinerImageResult.Success -> tint = sampleAmbientTint(result.image)
            is MarinerImageResult.Unavailable -> tint = null
        }
    }
    return tint
}

private fun sampleAmbientTint(image: ImageBitmap): Color? {
    val bitmap = image.asAndroidBitmap()
    if (bitmap.width <= 0 || bitmap.height <= 0) return null
    var red = 0.0
    var green = 0.0
    var blue = 0.0
    var samples = 0
    for (row in 0 until AMBIENT_SAMPLE_GRID) {
        val y = (((row + 0.5f) * bitmap.height) / AMBIENT_SAMPLE_GRID)
            .toInt()
            .coerceIn(0, bitmap.height - 1)
        for (column in 0 until AMBIENT_SAMPLE_GRID) {
            val x = (((column + 0.5f) * bitmap.width) / AMBIENT_SAMPLE_GRID)
                .toInt()
                .coerceIn(0, bitmap.width - 1)
            val pixel = bitmap[x, y]
            red += AndroidColor.red(pixel)
            green += AndroidColor.green(pixel)
            blue += AndroidColor.blue(pixel)
            samples += 1
        }
    }
    if (samples == 0) return null
    val averageRed = (red / samples).roundToInt().coerceIn(0, 255)
    val averageGreen = (green / samples).roundToInt().coerceIn(0, 255)
    val averageBlue = (blue / samples).roundToInt().coerceIn(0, 255)
    val hsv = FloatArray(3)
    AndroidColor.RGBToHSV(averageRed, averageGreen, averageBlue, hsv)
    val saturation = hsv[1].coerceIn(AMBIENT_MIN_SATURATION, AMBIENT_MAX_SATURATION)
    val brightness = hsv[2].coerceIn(AMBIENT_MIN_VALUE, AMBIENT_MAX_VALUE)
    return Color.hsv(hue = hsv[0], saturation = saturation, value = brightness)
}
