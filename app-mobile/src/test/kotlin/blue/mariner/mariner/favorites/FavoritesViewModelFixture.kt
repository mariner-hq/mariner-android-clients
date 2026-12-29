package blue.mariner.mariner.favorites

import blue.mariner.mariner.core.api.MediaItem
import blue.mariner.mariner.core.api.PaginatedMediaItems
import blue.mariner.mariner.discovery.DiscoveryBreadthSessionFixture
import blue.mariner.mariner.discovery.FakeDiscoveryBreadthGateway
import blue.mariner.mariner.discovery.FakeDiscoveryGateway
import blue.mariner.mariner.discovery.ListingViewModelFixture

internal abstract class FavoritesViewModelFixture : ListingViewModelFixture<FavoritesViewModel>() {
    override fun createViewModel(
        discovery: FakeDiscoveryGateway,
        breadth: FakeDiscoveryBreadthGateway,
        session: DiscoveryBreadthSessionFixture
    ) = FavoritesViewModel(breadth, discovery, session, mapper, errors, context)
}

internal val arrival = MediaItem(id = "a", title = "Arrival")
internal val dune = MediaItem(id = "b", title = "Dune")
internal val moon = MediaItem(id = "c", title = "Moon")
internal val singleFavorite = PaginatedMediaItems(items = listOf(arrival), total = 1)
