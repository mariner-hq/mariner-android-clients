package blue.mariner.mariner.core.design

import androidx.compose.ui.graphics.Color
import blue.mariner.mariner.core.api.ResolvedTheme
import blue.mariner.mariner.core.api.ThemeBootPayload
import blue.mariner.mariner.core.api.ThemeCapabilities
import blue.mariner.mariner.core.api.ThemeLayout
import java.util.Locale

/**
 * Immutable resolved palette snapshot consumed by [MarinerPalette] and
 * [MarinerTheme]. Explicit valid tokens win; missing, malformed or cyclic
 * tokens fall back to the embedded mariner-dark or mariner-light baseline for
 * the active scheme.
 *
 * Layout roles are parsed and exposed in [layout] and capabilities in
 * [capabilities] (for example [showRatingText]); applying semantic layout roles
 * on Android screens is left to app integration and is not part of this
 * runtime.
 */
class MarinerThemeSnapshot(
    val id: String,
    val name: String,
    val description: String? = null,
    colorScheme: String = "dark",
    val layout: ThemeLayout = ThemeLayout(),
    val capabilities: ThemeCapabilities = ThemeCapabilities(),
    tokens: Map<String, String> = emptyMap()
) {
    val colorScheme: String = normalizedScheme(tokens["color-scheme"])
        ?: normalizedScheme(colorScheme)
        ?: "dark"

    /** Resolved token strings including baseline fallbacks. */
    val tokens: Map<String, String> = ThemeTokenResolver.resolve(
        scheme = this.colorScheme,
        raw = tokens,
        baseline = if (this.colorScheme == "light") lightTokens else defaultTokens
    )

    private val colors: Map<String, ThemeColor> = this.tokens.mapNotNull { (key, value) ->
        ThemeColor.parse(value, this.tokens)?.let { key to it }
    }.toMap()

    val isLight: Boolean get() = colorScheme == "light"

    val showRatingText: Boolean get() = capabilities.showRatingText

    /** Resolved colour for a server palette token, or null when unavailable. */
    fun color(token: String): Color? = colors[token]?.toComposeColor()

    /** Resolved sRGB components for a server palette token. */
    fun themeColor(token: String): ThemeColor? = colors[token]

    /** Resolved token string, including baseline fallbacks. */
    fun tokenValue(token: String): String? = tokens[token]

    /** WCAG contrast ratio between two resolved colour tokens. */
    fun contrastRatio(firstToken: String, secondToken: String): Double? {
        val first = colors[firstToken] ?: return null
        val second = colors[secondToken] ?: return null
        return first.contrastRatio(second)
    }

    override fun equals(other: Any?): Boolean = this === other ||
        other is MarinerThemeSnapshot &&
        id == other.id &&
        name == other.name &&
        description == other.description &&
        colorScheme == other.colorScheme &&
        layout == other.layout &&
        capabilities == other.capabilities &&
        tokens == other.tokens

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + name.hashCode()
        result = 31 * result + (description?.hashCode() ?: 0)
        result = 31 * result + colorScheme.hashCode()
        result = 31 * result + layout.hashCode()
        result = 31 * result + capabilities.hashCode()
        result = 31 * result + tokens.hashCode()
        return result
    }

    override fun toString(): String = "MarinerThemeSnapshot(id=$id, colorScheme=$colorScheme)"

    companion object {
        /** Embedded mariner-dark baseline mirroring the server package. */
        val defaultTokens: Map<String, String> = mapOf(
            "accent-sea-glass" to "#14b8a6",
            "background" to "#131314",
            "color-scheme" to "dark",
            "error" to "#ffb4ab",
            "maritime-inner" to "#1a2235",
            "maritime-outer" to "#0b1220",
            "on-media" to "#f8fafc",
            "on-primary" to "#2a3040",
            "on-surface" to "#e5e2e3",
            "on-surface-variant" to "#c6c6cc",
            "outline" to "#909096",
            "outline-variant" to "#45474c",
            "overlay-scrim" to "rgba(0, 0, 0, 0.7)",
            "primary" to "#c0c6da",
            "primary-container" to "#0b1220",
            "surface-container" to "#201f21",
            "surface-container-high" to "#2a2a2b",
            "surface-container-highest" to "#353436",
            "surface-container-low" to "#1b1b1d",
            "surface-container-lowest" to "#0e0e0f",
            "surface-variant" to "#353436",
            "text-foam" to "#f8fafc",
            "text-muted" to "#94a3b8",
            "warning" to "#fbbf24"
        )

        /** Embedded mariner-light baseline mirroring the server package. */
        val lightTokens: Map<String, String> = mapOf(
            "accent-sea-glass" to "#115e59",
            "background" to "#f8fafc",
            "color-scheme" to "light",
            "error" to "#b91c1c",
            "maritime-inner" to "#e2e8f0",
            "maritime-outer" to "#f8fafc",
            "on-media" to "#f8fafc",
            "on-primary" to "#ffffff",
            "on-surface" to "#0f172a",
            "on-surface-variant" to "#475569",
            "outline" to "#64748b",
            "outline-variant" to "#cbd5e1",
            "overlay-scrim" to "rgba(15, 23, 42, 0.65)",
            "primary" to "#0f766e",
            "primary-container" to "#ccfbf1",
            "surface-container" to "#f1f5f9",
            "surface-container-high" to "#e2e8f0",
            "surface-container-highest" to "#cbd5e1",
            "surface-container-low" to "#f8fafc",
            "surface-container-lowest" to "#ffffff",
            "surface-variant" to "#e2e8f0",
            "text-foam" to "#0f172a",
            "text-muted" to "#475569",
            "warning" to "#b45309"
        )

        val MarinerDark: MarinerThemeSnapshot = MarinerThemeSnapshot(
            id = "mariner-dark",
            name = "Mariner Dark",
            description = "The default dark-first Mariner appearance.",
            colorScheme = "dark",
            tokens = defaultTokens
        )

        val MarinerLight: MarinerThemeSnapshot = MarinerThemeSnapshot(
            id = "mariner-light",
            name = "Mariner Light",
            description = "The Mariner palette on a calm light canvas.",
            colorScheme = "light",
            tokens = lightTokens
        )

        fun from(resolvedTheme: ResolvedTheme): MarinerThemeSnapshot = MarinerThemeSnapshot(
            id = resolvedTheme.id,
            name = resolvedTheme.name,
            description = resolvedTheme.description,
            colorScheme = resolvedTheme.tokens["color-scheme"] ?: "dark",
            layout = resolvedTheme.layout,
            capabilities = resolvedTheme.capabilities,
            tokens = resolvedTheme.tokens
        )

        fun from(payload: ThemeBootPayload): MarinerThemeSnapshot = from(payload.theme)

        private fun normalizedScheme(raw: String?): String? {
            val value = raw?.trim()?.lowercase(Locale.ROOT) ?: return null
            return value.takeIf { it == "light" || it == "dark" }
        }
    }
}
