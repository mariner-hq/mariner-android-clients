package blue.mariner.mariner.navigation

import androidx.lifecycle.SavedStateHandle
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.FakeSessionGateway
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PartyNavigationTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `party destinations round trip through saved state`() = runTest {
        val savedState = SavedStateHandle()
        val first = DiscoveryNavigationViewModel(FakeSessionGateway(), savedState)
        val lobby = DiscoveryDestination.PartyLobby("party 1/ä?")
        val live = DiscoveryDestination.PartyLive("party 2|live")
        first.navigate(DiscoveryDestination.Parties)
        first.navigate(lobby)
        first.navigate(live)

        val restored = DiscoveryNavigationViewModel(FakeSessionGateway(), savedState)
        assertEquals(PrimaryDestination.Library, restored.uiState.value.selected)
        assertEquals(
            listOf(
                DiscoveryDestination.Library,
                DiscoveryDestination.Parties,
                lobby,
                live
            ),
            restored.uiState.value.backStack
        )
        assertTrue(restored.back())
        assertEquals(lobby, restored.uiState.value.current)
        assertTrue(restored.back())
        assertEquals(DiscoveryDestination.Parties, restored.uiState.value.current)
    }

    @Test
    fun `party destination keys distinguish routes`() {
        assertEquals("parties", DiscoveryDestination.Parties.key)
        assertTrue(
            DiscoveryDestination.PartyLobby("a").key !=
                DiscoveryDestination.PartyLobby("b").key
        )
        assertTrue(
            DiscoveryDestination.PartyLive("a").key !=
                DiscoveryDestination.PartyLobby("a").key
        )
    }
}
