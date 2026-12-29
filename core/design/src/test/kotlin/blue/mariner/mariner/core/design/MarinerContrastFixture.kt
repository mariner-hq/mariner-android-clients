package blue.mariner.mariner.core.design

import blue.mariner.mariner.core.api.ResolvedTheme

internal fun customTheme(
    id: String,
    tokens: Map<String, String>,
    name: String = id
): MarinerThemeSnapshot = MarinerThemeSnapshot.from(
    ResolvedTheme(id = id, name = name, tokens = tokens)
)

internal val darkActionTokens = mapOf(
    "color-scheme" to "dark",
    "background" to "#0b1622",
    "on-primary" to "#ffffff"
)

internal val lightActionTokens = mapOf(
    "color-scheme" to "light",
    "background" to "#f8fafc",
    "on-primary" to "#ffffff"
)

internal val palePrimaryTokens = lightActionTokens + ("primary" to "#f8fafc")

// Keep this list independent of production foreground selection.
private val alternativeTokens = listOf(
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

internal fun lowContrastAlternatives(
    scheme: String,
    primary: String,
    alternative: String
): Map<String, String> = buildMap {
    put("color-scheme", scheme)
    put("primary", primary)
    for (token in alternativeTokens) put(token, alternative)
}

internal val lowContrastDarkTokens = lowContrastAlternatives("dark", "#c0c6da", "#b6bccb")
internal val midGreyTokens = lowContrastAlternatives("dark", "#777777", "#7a7a7a")
internal val translucentPrimaryTokens = lowContrastAlternatives(
    scheme = "dark",
    primary = "rgba(128, 128, 128, 0.5)",
    alternative = "rgba(128, 128, 128, 0.5)"
)
