package blue.mariner.mariner.core.api

/**
 * Client-only boot metadata: the resolved package plus the server theme
 * engine kill switch carried by `window.__MARINER_THEME_ENGINE__`.
 */
data class ThemeBootPayload(val theme: ResolvedTheme, val engineEnabled: Boolean = true)
