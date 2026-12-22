package blue.mariner.mariner.core.api

/** Milestone 12 theme catalog, selection and public boot script endpoints. */
sealed interface ThemeEndpoint : MarinerEndpoint {
    data object Themes : ThemeEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/themes"
        override val path: String = MarinerApiPaths.THEMES
    }

    data object SetTheme : ThemeEndpoint {
        override val method: String = "PUT"
        override val pathTemplate: String = "/api/v1/me/theme"
        override val path: String = MarinerApiPaths.ME_THEME
    }

    data object ThemeBoot : ThemeEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/theme/boot.js"
        override val path: String = MarinerApiPaths.THEME_BOOT
    }
}

/** Catalog slice for the Milestone 12 theme endpoints. */
internal object ThemeEndpoints {
    val all: List<MarinerEndpoint> = listOf(
        ThemeEndpoint.Themes,
        ThemeEndpoint.SetTheme,
        ThemeEndpoint.ThemeBoot
    )
}
