package blue.mariner.mariner.core.api

/**
 * Typed image-serving endpoints used by remote artwork and avatar transport.
 * DTO `poster_url`/`backdrop_url`/`headshot_url` values resolve to these
 * server paths; the binary responses are fetched by `fetchArtwork` rather than
 * a Retrofit JSON method, while the paths and status contracts stay pinned in
 * [MarinerEndpointCatalog] and the OpenAPI manifest. The static `/avatars/
 * {key}.webp` assets are bundled app artwork served outside the API catalog.
 */
sealed interface ArtworkEndpoint : MarinerEndpoint {
    data object ItemImage : ArtworkEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/items/{id}/images/{kind}"
        override val path: String = MarinerApiPaths.ITEM_IMAGE

        override fun concretePath(vararg parameters: String): String = MarinerApiPaths.itemImage(
            requireParameter(parameters, 0, "ItemImage"),
            requireParameter(parameters, 1, "ItemImage")
        )
    }

    data object ShowImage : ArtworkEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/shows/{id}/images/{kind}"
        override val path: String = MarinerApiPaths.SHOW_IMAGE

        override fun concretePath(vararg parameters: String): String = MarinerApiPaths.showImage(
            requireParameter(parameters, 0, "ShowImage"),
            requireParameter(parameters, 1, "ShowImage")
        )
    }

    data object SeasonImage : ArtworkEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/seasons/{id}/images/{kind}"
        override val path: String = MarinerApiPaths.SEASON_IMAGE

        override fun concretePath(vararg parameters: String): String = MarinerApiPaths.seasonImage(
            requireParameter(parameters, 0, "SeasonImage"),
            requireParameter(parameters, 1, "SeasonImage")
        )
    }

    data object PersonImage : ArtworkEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/people/{id}/images/{kind}"
        override val path: String = MarinerApiPaths.PERSON_IMAGE

        override fun concretePath(vararg parameters: String): String = MarinerApiPaths.personImage(
            requireParameter(parameters, 0, "PersonImage"),
            requireParameter(parameters, 1, "PersonImage")
        )
    }
}

/** Catalog slice for the typed image-serving endpoints. */
internal object ArtworkEndpoints {
    val all: List<MarinerEndpoint> = listOf(
        ArtworkEndpoint.ItemImage,
        ArtworkEndpoint.ShowImage,
        ArtworkEndpoint.SeasonImage,
        ArtworkEndpoint.PersonImage
    )
}

private fun requireParameter(parameters: Array<out String>, index: Int, endpoint: String): String {
    require(parameters.size == 2) { "$endpoint expects exactly two path parameters" }
    return parameters[index]
}
