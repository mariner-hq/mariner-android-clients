package blue.mariner.mariner.core.api

/** One typed server endpoint used by the contract manifest checks. */
sealed interface MarinerEndpoint {
    val method: String

    /** Server OpenAPI path template, with a leading slash. */
    val pathTemplate: String

    /** Concrete request path without a leading slash, relative to the base URL. */
    val path: String

    data object Login : MarinerEndpoint {
        override val method: String = "POST"
        override val pathTemplate: String = "/api/v1/auth/login"
        override val path: String = MarinerApiPaths.LOGIN
    }

    data object Me : MarinerEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/auth/me"
        override val path: String = MarinerApiPaths.ME
    }

    data object Home : MarinerEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/home"
        override val path: String = MarinerApiPaths.HOME
    }

    data object Logout : MarinerEndpoint {
        override val method: String = "POST"
        override val pathTemplate: String = "/api/v1/auth/logout"
        override val path: String = MarinerApiPaths.LOGOUT
    }
}

internal object MarinerApiPaths {
    const val LOGIN = "api/v1/auth/login"
    const val ME = "api/v1/auth/me"
    const val HOME = "api/v1/home"
    const val LOGOUT = "api/v1/auth/logout"
}

/** Single catalog of endpoints implemented by the Android client. */
object MarinerEndpointCatalog {
    val all: List<MarinerEndpoint> = listOf(
        MarinerEndpoint.Login,
        MarinerEndpoint.Me,
        MarinerEndpoint.Logout,
        MarinerEndpoint.Home
    )
}
