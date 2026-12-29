package blue.mariner.mariner.visual

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import blue.mariner.mariner.core.api.ResolvedTheme
import blue.mariner.mariner.core.design.MarinerThemeSnapshot

private const val LUMINANCE_OFFSET = 0.05f

internal fun contrastRatio(first: Color, second: Color): Float {
    val firstLuminance = first.luminance()
    val secondLuminance = second.luminance()
    val lighter = maxOf(firstLuminance, secondLuminance)
    val darker = minOf(firstLuminance, secondLuminance)
    return (lighter + LUMINANCE_OFFSET) / (darker + LUMINANCE_OFFSET)
}

internal fun productionThemes(): List<Pair<String, MarinerThemeSnapshot>> = listOf(
    "embedded-dark" to MarinerThemeSnapshot.MarinerDark,
    "embedded-light" to MarinerThemeSnapshot.MarinerLight,
    "production-server-dark" to snapshot(
        id = "production-server-dark",
        tokens = mapOf(
            "color-scheme" to "dark",
            "background" to "#0b1622",
            "on-primary" to "#ffffff"
        )
    ),
    "production-server-light" to snapshot(
        id = "production-server-light",
        tokens = mapOf(
            "color-scheme" to "light",
            "background" to "#f8fafc",
            "on-primary" to "#ffffff"
        )
    ),
    "custom-dark-low-contrast" to snapshot(
        id = "custom-dark-low-contrast",
        tokens = lowContrastAlternatives(
            scheme = "dark",
            primary = "#777777",
            alternative = "#7a7a7a"
        ) + mapOf("port-light" to "#777777")
    ),
    "custom-light-bright-brand" to snapshot(
        id = "custom-light-bright-brand",
        tokens = lowContrastAlternatives(
            scheme = "light",
            primary = "#f8fafc",
            alternative = "#f8fafc"
        ) + mapOf(
            "background" to "#f8fafc",
            "port-light" to "#37d2bc"
        )
    )
)

internal fun lowContrastAlternatives(
    scheme: String,
    primary: String,
    alternative: String
): Map<String, String> = buildMap {
    put("color-scheme", scheme)
    put("primary", primary)
    for (token in ALTERNATIVE_TOKENS) put(token, alternative)
}

private fun snapshot(id: String, tokens: Map<String, String>): MarinerThemeSnapshot =
    MarinerThemeSnapshot.from(ResolvedTheme(id = id, name = id, tokens = tokens))

private val ALTERNATIVE_TOKENS = listOf(
    "on-primary",
    "primary-foreground",
    "on-primary-fixed",
    "on-primary-fixed-variant",
    "on-primary-container",
    "on-surface",
    "on-background",
    "text-foam",
    "on-surface-variant",
    "muted-foreground",
    "on-secondary",
    "on-tertiary",
    "inverse-on-surface"
)
