package blue.mariner.mariner.core.api

/** One typed server endpoint used by the contract manifest checks. */
sealed interface MarinerEndpoint {
    val method: String

    /** Server OpenAPI path template, with a leading slash. */
    val pathTemplate: String

    /**
     * Relative server path without a leading slash. Fixed endpoints carry
     * their concrete path; parameterized endpoints carry the path template.
     */
    val path: String

    /**
     * Concrete relative request path with path parameters escaped as single
     * segments. Fixed endpoints take no parameters.
     */
    fun concretePath(vararg parameters: String): String {
        require(parameters.isEmpty()) { "Endpoint takes no path parameters" }
        return path
    }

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

    data object Browse : MarinerEndpoint {
        override val method: String = "POST"
        override val pathTemplate: String = "/api/v1/browse"
        override val path: String = MarinerApiPaths.BROWSE
    }

    data object Item : MarinerEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/items/{id}"
        override val path: String = MarinerApiPaths.ITEM

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.item(singleParameter(parameters, "Item"))
    }

    data object Show : MarinerEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/shows/{id}"
        override val path: String = MarinerApiPaths.SHOW

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.show(singleParameter(parameters, "Show"))
    }

    data object Season : MarinerEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/seasons/{id}"
        override val path: String = MarinerApiPaths.SEASON

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.season(singleParameter(parameters, "Season"))
    }

    data object SeasonItems : MarinerEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/seasons/{id}/items"
        override val path: String = MarinerApiPaths.SEASON_ITEMS

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.seasonItems(singleParameter(parameters, "SeasonItems"))
    }

    data object Search : MarinerEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/search"
        override val path: String = MarinerApiPaths.SEARCH
    }
}

internal fun singleParameter(parameters: Array<out String>, endpoint: String): String {
    require(parameters.size == 1) { "$endpoint expects exactly one path parameter" }
    return parameters[0]
}

internal object MarinerApiPaths {
    const val LOGIN = "api/v1/auth/login"
    const val ME = "api/v1/auth/me"
    const val HOME = "api/v1/home"
    const val LOGOUT = "api/v1/auth/logout"
    const val BROWSE = "api/v1/browse"
    const val ITEM = "api/v1/items/{id}"
    const val SHOW = "api/v1/shows/{id}"
    const val SEASON = "api/v1/seasons/{id}"
    const val SEASON_ITEMS = "api/v1/seasons/{id}/items"
    const val SEARCH = "api/v1/search"

    fun item(id: String): String = "api/v1/items/${MarinerPathSegment.encode(id)}"

    fun show(id: String): String = "api/v1/shows/${MarinerPathSegment.encode(id)}"

    fun season(id: String): String = "api/v1/seasons/${MarinerPathSegment.encode(id)}"

    fun seasonItems(id: String): String = "api/v1/seasons/${MarinerPathSegment.encode(id)}/items"
}

/** Single catalog of endpoints implemented by the Android client. */
object MarinerEndpointCatalog {
    val all: List<MarinerEndpoint> = listOf(
        MarinerEndpoint.Login,
        MarinerEndpoint.Me,
        MarinerEndpoint.Logout,
        MarinerEndpoint.Home,
        MarinerEndpoint.Browse,
        MarinerEndpoint.Item,
        MarinerEndpoint.Show,
        MarinerEndpoint.Season,
        MarinerEndpoint.SeasonItems,
        MarinerEndpoint.Search
    )
}
