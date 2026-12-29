package blue.mariner.mariner.navigation

import androidx.lifecycle.SavedStateHandle
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.testSession
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DiscoveryBreadthNavigationTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `persists and restores every discovery breadth destination`() = runTest {
        val savedState = SavedStateHandle()
        val first = DiscoveryNavigationViewModel(FakeSessionGateway(), savedState)
        val destinations = listOf(
            DiscoveryDestination.Favorites,
            DiscoveryDestination.Collections,
            DiscoveryDestination.CollectionDetail("collection|1/ä", "My | Collection"),
            DiscoveryDestination.AddToCollection(
                kind = CollectionPickerTargetKind.Item,
                targetId = "item?1",
                title = "Arrival | 2016"
            ),
            DiscoveryDestination.AddToCollection(
                kind = CollectionPickerTargetKind.Show,
                targetId = "show/1",
                title = "The Show"
            ),
            DiscoveryDestination.SmartPlaylists,
            DiscoveryDestination.SmartPlaylistDetail("playlist|1", "Smart | Name"),
            DiscoveryDestination.SmartPlaylistEditor(playlistId = null, name = null),
            DiscoveryDestination.SmartPlaylistEditor(
                playlistId = "playlist|2",
                name = "Edit | Name"
            ),
            DiscoveryDestination.SmartPlaylistEditor(playlistId = "playlist|3", name = ""),
            DiscoveryDestination.Genres,
            DiscoveryDestination.GenreDetail("genre|1", "Science fiction"),
            DiscoveryDestination.People,
            DiscoveryDestination.PersonDetail("person|1", "Jane Doe")
        )
        destinations.forEach(first::navigate)

        val restored = DiscoveryNavigationViewModel(FakeSessionGateway(), savedState)
        assertEquals(PrimaryDestination.Library, restored.uiState.value.selected)
        assertEquals(
            listOf(DiscoveryDestination.Library) + destinations,
            restored.uiState.value.backStack
        )
        assertTrue(restored.back())
        assertEquals(destinations[destinations.size - 2], restored.uiState.value.current)
    }

    @Test
    fun `destination keys are stable and distinguish targets`() {
        val keys = listOf(
            DiscoveryDestination.Favorites.key,
            DiscoveryDestination.Collections.key,
            DiscoveryDestination.CollectionDetail("c1", "A").key,
            DiscoveryDestination.AddToCollection(CollectionPickerTargetKind.Item, "i1", "A").key,
            DiscoveryDestination.AddToCollection(CollectionPickerTargetKind.Show, "i1", "A").key,
            DiscoveryDestination.SmartPlaylists.key,
            DiscoveryDestination.SmartPlaylistDetail("p1", "A").key,
            DiscoveryDestination.SmartPlaylistEditor(null, null).key,
            DiscoveryDestination.SmartPlaylistEditor("p1", "A").key,
            DiscoveryDestination.Genres.key,
            DiscoveryDestination.GenreDetail("g1", "A").key,
            DiscoveryDestination.People.key,
            DiscoveryDestination.PersonDetail("p1", "A").key
        )
        assertEquals(keys.size, keys.distinct().size)
        assertEquals(
            DiscoveryDestination.AddToCollection(
                CollectionPickerTargetKind.Item,
                "i1",
                "A"
            ).key,
            DiscoveryDestination.AddToCollection(
                CollectionPickerTargetKind.Item,
                "i1",
                "Different title"
            ).key
        )
        assertNotEquals(
            DiscoveryDestination.SmartPlaylistDetail("p1", "A").key,
            DiscoveryDestination.SmartPlaylistDetail("p2", "A").key
        )
    }

    @Test
    fun `resets breadth destination stack on account switch`() = runTest {
        val session = FakeSessionGateway()
        val viewModel = DiscoveryNavigationViewModel(session, SavedStateHandle())
        viewModel.navigate(DiscoveryDestination.Collections)
        viewModel.navigate(DiscoveryDestination.CollectionDetail("c1", "One"))

        session.sessionState.value = testSession(userId = "user-2", username = "other")

        val reset = viewModel.uiState.awaitState {
            it.backStack == listOf(DiscoveryDestination.Home)
        }
        assertEquals(DiscoveryDestination.Home, reset.current)
        assertEquals(1L, reset.sessionEpoch)
    }
}
