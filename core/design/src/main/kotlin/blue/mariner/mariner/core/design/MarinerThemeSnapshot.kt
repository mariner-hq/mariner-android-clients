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
 * [capabilities] (for example [showRatingText]). Android deliberately parses
 * and exposes the layout roles without applying them to screens, navigation,
 * cards, focus, chrome or motion yet; applying layout roles is deferred work
 * tracked as a documented platform gap rather than an implicit runtime
 * behavior.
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

    internal val resolvedPrimaryActionColors: PrimaryActionColors by lazy {
        MarinerPalette.resolvePrimaryActionColors(this)
    }

    internal val resolvedPortLightActionColors: PrimaryActionColors by lazy {
        MarinerPalette.resolvePortLightActionColors(this)
    }

    internal val resolvedPortLightForeground: Color by lazy {
        MarinerPalette.resolvePortLightForeground(this)
    }

    internal val resolvedFocusRingColors: FocusRingColors by lazy {
        MarinerPalette.resolveFocusRingColors(this)
    }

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
            "border" to "#45474c",
            "card" to "#201f21",
            "card-foreground" to "#e5e2e3",
            "chrome-border" to "rgba(255, 255, 255, 0.1)",
            "chrome-border-strong" to "rgba(255, 255, 255, 0.25)",
            "chrome-hover" to "rgba(255, 255, 255, 0.1)",
            "chrome-scrim" to "rgba(19, 19, 20, 0.55)",
            "chrome-surface" to "rgba(255, 255, 255, 0.05)",
            "color-scheme" to "dark",
            "destructive" to "#ffb4ab",
            "destructive-foreground" to "#690005",
            "error" to "#ffb4ab",
            "error-container" to "#93000a",
            "focus-color" to "#14b8a6",
            "foreground" to "#e5e2e3",
            "hero-button-bg" to "rgba(0, 0, 0, 0.4)",
            "hero-button-bg-hover" to "rgba(0, 0, 0, 0.6)",
            "hero-button-border" to "rgba(255, 255, 255, 0.15)",
            "hero-button-border-hover" to "rgba(255, 255, 255, 0.25)",
            "input" to "#45474c",
            "inverse-on-surface" to "#303031",
            "inverse-primary" to "#585e6f",
            "inverse-surface" to "#e5e2e3",
            "maritime-inner" to "#1a2235",
            "maritime-outer" to "#0b1220",
            "muted" to "#1b1b1d",
            "muted-foreground" to "#c6c6cc",
            "muted-foreground-reading" to "#d8dee9",
            "on-background" to "#e5e2e3",
            "on-error" to "#690005",
            "on-error-container" to "#ffdad6",
            "on-media" to "#f8fafc",
            "on-media-accent" to "#7fd3ff",
            "on-primary" to "#2a3040",
            "on-primary-container" to "#777d8f",
            "on-primary-fixed" to "#151b2a",
            "on-primary-fixed-variant" to "#404757",
            "on-secondary" to "#283042",
            "on-secondary-container" to "#acb5cc",
            "on-secondary-fixed" to "#131c2d",
            "on-secondary-fixed-variant" to "#3e475a",
            "on-surface" to "#e5e2e3",
            "on-surface-variant" to "#c6c6cc",
            "on-tertiary" to "#263143",
            "on-tertiary-container" to "#737e93",
            "on-tertiary-fixed" to "#111c2d",
            "on-tertiary-fixed-variant" to "#3c475a",
            "outline" to "#909096",
            "outline-variant" to "#45474c",
            "overlay-scrim" to "rgba(0, 0, 0, 0.7)",
            "primary" to "#c0c6da",
            "primary-container" to "#0b1220",
            "primary-fixed" to "#dce2f6",
            "primary-fixed-dim" to "#c0c6da",
            "primary-foreground" to "#2a3040",
            "qr-ink" to "#0a0a0a",
            "ring" to "#14b8a6",
            "secondary" to "#bec6dd",
            "secondary-container" to "#3e475a",
            "secondary-fixed" to "#dae2fa",
            "secondary-fixed-dim" to "#bec6dd",
            "secondary-foreground" to "#283042",
            "surface" to "#131314",
            "surface-bright" to "#39393a",
            "surface-container" to "#201f21",
            "surface-container-high" to "#2a2a2b",
            "surface-container-highest" to "#353436",
            "surface-container-low" to "#1b1b1d",
            "surface-container-lowest" to "#0e0e0f",
            "surface-dim" to "#131314",
            "surface-tint" to "#c0c6da",
            "surface-variant" to "#353436",
            "tertiary" to "#bcc7de",
            "tertiary-container" to "#071223",
            "tertiary-fixed" to "#d8e3fb",
            "tertiary-fixed-dim" to "#bcc7de",
            "tertiary-foreground" to "#263143",
            "text-foam" to "#f8fafc",
            "text-muted" to "#94a3b8",
            "vignette-color" to "rgba(0, 0, 0, 0.8)",
            "warning" to "#fbbf24"
        )

        /** Embedded mariner-light baseline mirroring the server package. */
        val lightTokens: Map<String, String> = mapOf(
            "accent-sea-glass" to "#115e59",
            "background" to "#f8fafc",
            "border" to "#cbd5e1",
            "card" to "#ffffff",
            "card-foreground" to "#0f172a",
            "chrome-border" to "rgba(15, 23, 42, 0.12)",
            "chrome-border-strong" to "rgba(15, 23, 42, 0.25)",
            "chrome-hover" to "rgba(15, 23, 42, 0.08)",
            "chrome-scrim" to "rgba(248, 250, 252, 0.78)",
            "chrome-surface" to "rgba(15, 23, 42, 0.04)",
            "color-scheme" to "light",
            "destructive" to "#b91c1c",
            "destructive-foreground" to "#ffffff",
            "error" to "#b91c1c",
            "error-container" to "#fee2e2",
            "focus-color" to "#0d9488",
            "foreground" to "#0f172a",
            "hero-button-bg" to "rgba(0, 0, 0, 0.4)",
            "hero-button-bg-hover" to "rgba(0, 0, 0, 0.6)",
            "hero-button-border" to "rgba(255, 255, 255, 0.15)",
            "hero-button-border-hover" to "rgba(255, 255, 255, 0.25)",
            "input" to "#64748b",
            "inverse-on-surface" to "#f8fafc",
            "inverse-primary" to "#5eead4",
            "inverse-surface" to "#0f172a",
            "maritime-inner" to "#e2e8f0",
            "maritime-outer" to "#f8fafc",
            "muted" to "#e2e8f0",
            "muted-foreground" to "#475569",
            "muted-foreground-reading" to "#334155",
            "on-background" to "#0f172a",
            "on-error" to "#ffffff",
            "on-error-container" to "#7f1d1d",
            "on-media" to "#f8fafc",
            "on-media-accent" to "#5eead4",
            "on-primary" to "#ffffff",
            "on-primary-container" to "#134e4a",
            "on-primary-fixed" to "#042f2e",
            "on-primary-fixed-variant" to "#115e59",
            "on-secondary" to "#ffffff",
            "on-secondary-container" to "#075985",
            "on-secondary-fixed" to "#082f49",
            "on-secondary-fixed-variant" to "#075985",
            "on-surface" to "#0f172a",
            "on-surface-variant" to "#475569",
            "on-tertiary" to "#ffffff",
            "on-tertiary-container" to "#4c1d95",
            "on-tertiary-fixed" to "#2e1065",
            "on-tertiary-fixed-variant" to "#5b21b6",
            "outline" to "#64748b",
            "outline-variant" to "#cbd5e1",
            "overlay-scrim" to "rgba(15, 23, 42, 0.65)",
            "primary" to "#0f766e",
            "primary-container" to "#ccfbf1",
            "primary-fixed" to "#ccfbf1",
            "primary-fixed-dim" to "#99f6e4",
            "primary-foreground" to "#ffffff",
            "qr-ink" to "#0a0a0a",
            "ring" to "#0d9488",
            "secondary" to "#0369a1",
            "secondary-container" to "#e0f2fe",
            "secondary-fixed" to "#e0f2fe",
            "secondary-fixed-dim" to "#bae6fd",
            "secondary-foreground" to "#ffffff",
            "surface" to "#f8fafc",
            "surface-bright" to "#ffffff",
            "surface-container" to "#f1f5f9",
            "surface-container-high" to "#e2e8f0",
            "surface-container-highest" to "#cbd5e1",
            "surface-container-low" to "#f8fafc",
            "surface-container-lowest" to "#ffffff",
            "surface-dim" to "#e2e8f0",
            "surface-tint" to "#0f766e",
            "surface-variant" to "#e2e8f0",
            "tertiary" to "#6d28d9",
            "tertiary-container" to "#ede9fe",
            "tertiary-fixed" to "#ede9fe",
            "tertiary-fixed-dim" to "#ddd6fe",
            "tertiary-foreground" to "#263143",
            "text-foam" to "#0f172a",
            "text-muted" to "#475569",
            "vignette-color" to "rgba(15, 23, 42, 0.12)",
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
