package blue.mariner.mariner.home

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.em
import blue.mariner.mariner.core.design.MarinerSpacing

internal val SpotlightLockupMaxWidth: Dp = MarinerSpacing.maxContentWidth * 0.78f

private const val TITLE_TRACKING_EM = -0.035f
private const val HEADLINE_TRACKING_EM = -0.015f
private const val MAX_DISPLAY_TITLE_LINES = 3
private const val MAX_HEADLINE_TITLE_LINES = 4

/**
 * Expanded heavy display title with measured fallbacks that keep full long
 * titles visible without truncation.
 */
@Composable
internal fun spotlightTitleStyle(
    title: String,
    viewportWidth: Dp,
    screenPadding: Dp,
    compactHeight: Boolean
): TextStyle {
    val headlineStyle = MaterialTheme.typography.headlineLarge.copy(
        fontWeight = FontWeight.Bold,
        letterSpacing = HEADLINE_TRACKING_EM.em
    )
    if (compactHeight) return headlineStyle
    val displayStyle = MaterialTheme.typography.displayLarge.copy(
        fontWeight = FontWeight.Black,
        letterSpacing = TITLE_TRACKING_EM.em
    )
    val density = LocalDensity.current
    val contentWidth = minOf(viewportWidth, MarinerSpacing.maxContentWidth) -
        screenPadding * 2
    val measureWidth = minOf(contentWidth, SpotlightLockupMaxWidth)
    val measurer = rememberTextMeasurer()
    val displayLines = remember(title, displayStyle, measureWidth, density) {
        measurer.measure(
            text = AnnotatedString(title),
            style = displayStyle,
            constraints = Constraints(
                maxWidth = with(density) { measureWidth.roundToPx().coerceAtLeast(1) }
            )
        ).lineCount
    }
    if (displayLines <= MAX_DISPLAY_TITLE_LINES) return displayStyle
    val headlineLines = remember(title, headlineStyle, measureWidth, density) {
        measurer.measure(
            text = AnnotatedString(title),
            style = headlineStyle,
            constraints = Constraints(
                maxWidth = with(density) { measureWidth.roundToPx().coerceAtLeast(1) }
            )
        ).lineCount
    }
    return if (headlineLines <= MAX_HEADLINE_TITLE_LINES) {
        headlineStyle
    } else {
        MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold)
    }
}
