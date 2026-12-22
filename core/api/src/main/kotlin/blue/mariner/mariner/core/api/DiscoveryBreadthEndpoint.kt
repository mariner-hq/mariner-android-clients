package blue.mariner.mariner.core.api

/**
 * Milestone 7 discovery-breadth endpoints: favorites, collections, smart
 * playlists, genres and people. Registered in [MarinerEndpointCatalog].
 */
sealed interface DiscoveryBreadthEndpoint : MarinerEndpoint {
    data object Favorites : DiscoveryBreadthEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/favorites"
        override val path: String = MarinerApiPaths.FAVORITES
    }

    data object AddFavorite : DiscoveryBreadthEndpoint {
        override val method: String = "PUT"
        override val pathTemplate: String = "/api/v1/favorites/{itemId}"
        override val path: String = MarinerApiPaths.FAVORITE

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.favorite(singleParameter(parameters, "AddFavorite"))
    }

    data object RemoveFavorite : DiscoveryBreadthEndpoint {
        override val method: String = "DELETE"
        override val pathTemplate: String = "/api/v1/favorites/{itemId}"
        override val path: String = MarinerApiPaths.FAVORITE

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.favorite(singleParameter(parameters, "RemoveFavorite"))
    }

    data object BrowseFavorites : DiscoveryBreadthEndpoint {
        override val method: String = "POST"
        override val pathTemplate: String = "/api/v1/browse/favorites"
        override val path: String = MarinerApiPaths.BROWSE_FAVORITES
    }

    data object Collections : DiscoveryBreadthEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/collections"
        override val path: String = MarinerApiPaths.COLLECTIONS
    }

    data object CreateCollection : DiscoveryBreadthEndpoint {
        override val method: String = "POST"
        override val pathTemplate: String = "/api/v1/collections"
        override val path: String = MarinerApiPaths.COLLECTIONS
    }

    data object Collection : DiscoveryBreadthEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/collections/{id}"
        override val path: String = MarinerApiPaths.COLLECTION

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.collection(singleParameter(parameters, "Collection"))
    }

    data object UpdateCollection : DiscoveryBreadthEndpoint {
        override val method: String = "PUT"
        override val pathTemplate: String = "/api/v1/collections/{id}"
        override val path: String = MarinerApiPaths.COLLECTION

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.collection(singleParameter(parameters, "UpdateCollection"))
    }

    data object DeleteCollection : DiscoveryBreadthEndpoint {
        override val method: String = "DELETE"
        override val pathTemplate: String = "/api/v1/collections/{id}"
        override val path: String = MarinerApiPaths.COLLECTION

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.collection(singleParameter(parameters, "DeleteCollection"))
    }

    data object CollectionItems : DiscoveryBreadthEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/collections/{id}/items"
        override val path: String = MarinerApiPaths.COLLECTION_ITEMS

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.collectionItems(singleParameter(parameters, "CollectionItems"))
    }

    data object AddCollectionItem : DiscoveryBreadthEndpoint {
        override val method: String = "POST"
        override val pathTemplate: String = "/api/v1/collections/{id}/items"
        override val path: String = MarinerApiPaths.COLLECTION_ITEMS

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.collectionItems(singleParameter(parameters, "AddCollectionItem"))
    }

    data object RemoveCollectionItem : DiscoveryBreadthEndpoint {
        override val method: String = "DELETE"
        override val pathTemplate: String = "/api/v1/collections/{id}/items/{itemId}"
        override val path: String = MarinerApiPaths.COLLECTION_ITEM

        override fun concretePath(vararg parameters: String): String {
            require(parameters.size == 2) {
                "RemoveCollectionItem expects exactly two path parameters"
            }
            return MarinerApiPaths.collectionItem(parameters[0], parameters[1])
        }
    }

    data object SmartPlaylists : DiscoveryBreadthEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/smart-playlists"
        override val path: String = MarinerApiPaths.SMART_PLAYLISTS
    }

    data object CreateSmartPlaylist : DiscoveryBreadthEndpoint {
        override val method: String = "POST"
        override val pathTemplate: String = "/api/v1/smart-playlists"
        override val path: String = MarinerApiPaths.SMART_PLAYLISTS
    }

    data object SmartPlaylist : DiscoveryBreadthEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/smart-playlists/{id}"
        override val path: String = MarinerApiPaths.SMART_PLAYLIST

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.smartPlaylist(singleParameter(parameters, "SmartPlaylist"))
    }

    data object UpdateSmartPlaylist : DiscoveryBreadthEndpoint {
        override val method: String = "PUT"
        override val pathTemplate: String = "/api/v1/smart-playlists/{id}"
        override val path: String = MarinerApiPaths.SMART_PLAYLIST

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.smartPlaylist(singleParameter(parameters, "UpdateSmartPlaylist"))
    }

    data object DeleteSmartPlaylist : DiscoveryBreadthEndpoint {
        override val method: String = "DELETE"
        override val pathTemplate: String = "/api/v1/smart-playlists/{id}"
        override val path: String = MarinerApiPaths.SMART_PLAYLIST

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.smartPlaylist(singleParameter(parameters, "DeleteSmartPlaylist"))
    }

    data object SmartPlaylistItems : DiscoveryBreadthEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/smart-playlists/{id}/items"
        override val path: String = MarinerApiPaths.SMART_PLAYLIST_ITEMS

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.smartPlaylistItems(singleParameter(parameters, "SmartPlaylistItems"))
    }

    data object Genres : DiscoveryBreadthEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/genres"
        override val path: String = MarinerApiPaths.GENRES
    }

    data object Genre : DiscoveryBreadthEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/genres/{id}"
        override val path: String = MarinerApiPaths.GENRE

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.genre(singleParameter(parameters, "Genre"))
    }

    data object GenreItems : DiscoveryBreadthEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/genres/{id}/items"
        override val path: String = MarinerApiPaths.GENRE_ITEMS

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.genreItems(singleParameter(parameters, "GenreItems"))
    }

    data object People : DiscoveryBreadthEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/people"
        override val path: String = MarinerApiPaths.PEOPLE
    }

    data object Person : DiscoveryBreadthEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/people/{id}"
        override val path: String = MarinerApiPaths.PERSON

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.person(singleParameter(parameters, "Person"))
    }

    data object PersonCredits : DiscoveryBreadthEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/people/{id}/credits"
        override val path: String = MarinerApiPaths.PERSON_CREDITS

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.personCredits(singleParameter(parameters, "PersonCredits"))
    }
}

/** Catalog slice for the Milestone 7 discovery-breadth endpoints. */
internal object DiscoveryBreadthEndpoints {
    val all: List<MarinerEndpoint> = listOf(
        DiscoveryBreadthEndpoint.Favorites,
        DiscoveryBreadthEndpoint.AddFavorite,
        DiscoveryBreadthEndpoint.RemoveFavorite,
        DiscoveryBreadthEndpoint.BrowseFavorites,
        DiscoveryBreadthEndpoint.Collections,
        DiscoveryBreadthEndpoint.CreateCollection,
        DiscoveryBreadthEndpoint.Collection,
        DiscoveryBreadthEndpoint.UpdateCollection,
        DiscoveryBreadthEndpoint.DeleteCollection,
        DiscoveryBreadthEndpoint.CollectionItems,
        DiscoveryBreadthEndpoint.AddCollectionItem,
        DiscoveryBreadthEndpoint.RemoveCollectionItem,
        DiscoveryBreadthEndpoint.SmartPlaylists,
        DiscoveryBreadthEndpoint.CreateSmartPlaylist,
        DiscoveryBreadthEndpoint.SmartPlaylist,
        DiscoveryBreadthEndpoint.UpdateSmartPlaylist,
        DiscoveryBreadthEndpoint.DeleteSmartPlaylist,
        DiscoveryBreadthEndpoint.SmartPlaylistItems,
        DiscoveryBreadthEndpoint.Genres,
        DiscoveryBreadthEndpoint.Genre,
        DiscoveryBreadthEndpoint.GenreItems,
        DiscoveryBreadthEndpoint.People,
        DiscoveryBreadthEndpoint.Person,
        DiscoveryBreadthEndpoint.PersonCredits
    )
}
