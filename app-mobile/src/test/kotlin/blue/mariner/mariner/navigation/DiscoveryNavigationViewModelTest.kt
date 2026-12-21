package blue.mariner.mariner.navigation

import androidx.lifecycle.SavedStateHandle
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.testSession
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DiscoveryNavigationViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `starts at Home and navigates with a back stack`() = runTest {
        val viewModel = DiscoveryNavigationViewModel(FakeSessionGateway(), SavedStateHandle())
        assertEquals(DiscoveryDestination.Home, viewModel.uiState.value.current)
        assertFalse(viewModel.uiState.value.canGoBack)

        val library = DiscoveryDestination.Browse("lib-1", "Movies", "movie")
        viewModel.navigate(library)
        viewModel.navigate(DiscoveryDestination.ShowDetail("show-1"))
        viewModel.navigate(DiscoveryDestination.SeasonDetail("season-1"))
        viewModel.navigate(DiscoveryDestination.ItemDetail("item-1"))
        viewModel.navigate(DiscoveryDestination.Search)

        val state = viewModel.uiState.value
        assertEquals(DiscoveryDestination.Search, state.current)
        assertEquals(
            listOf(
                DiscoveryDestination.Home,
                library,
                DiscoveryDestination.ShowDetail("show-1"),
                DiscoveryDestination.SeasonDetail("season-1"),
                DiscoveryDestination.ItemDetail("item-1"),
                DiscoveryDestination.Search
            ),
            state.backStack
        )
        assertTrue(state.canGoBack)

        assertTrue(viewModel.back())
        assertEquals(DiscoveryDestination.ItemDetail("item-1"), viewModel.uiState.value.current)
        while (viewModel.back()) {
            // pop until Home
        }
        assertEquals(DiscoveryDestination.Home, viewModel.uiState.value.current)
        assertFalse(viewModel.back())
    }

    @Test
    fun `does not duplicate the current destination`() = runTest {
        val viewModel = DiscoveryNavigationViewModel(FakeSessionGateway(), SavedStateHandle())
        viewModel.navigate(DiscoveryDestination.Search)
        viewModel.navigate(DiscoveryDestination.Search)
        assertEquals(2, viewModel.uiState.value.backStack.size)
    }

    @Test
    fun `persists the stack through saved state and restores it for a new view model`() = runTest {
        val savedState = SavedStateHandle()
        val first = DiscoveryNavigationViewModel(FakeSessionGateway(), savedState)
        val browse = DiscoveryDestination.Browse("lib 1/ä", "My | Library", "tv")
        first.navigate(browse)
        first.navigate(DiscoveryDestination.ItemDetail("item?1"))

        val restored = DiscoveryNavigationViewModel(FakeSessionGateway(), savedState)
        assertEquals(
            listOf(DiscoveryDestination.Home, browse, DiscoveryDestination.ItemDetail("item?1")),
            restored.uiState.value.backStack
        )
    }

    @Test
    fun `resets to Home on sign out`() = runTest {
        val session = FakeSessionGateway()
        val viewModel = DiscoveryNavigationViewModel(session, SavedStateHandle())
        viewModel.navigate(DiscoveryDestination.Browse("lib-1", "Movies", "movie"))
        viewModel.navigate(DiscoveryDestination.ShowDetail("show-1"))

        session.sessionState.value = null

        val reset = viewModel.uiState.awaitState {
            it.backStack == listOf(DiscoveryDestination.Home)
        }
        assertEquals(DiscoveryDestination.Home, reset.current)
    }

    @Test
    fun `resets to Home on account change but not on display name refresh`() = runTest {
        val session = FakeSessionGateway()
        val viewModel = DiscoveryNavigationViewModel(session, SavedStateHandle())
        viewModel.navigate(DiscoveryDestination.Search)

        session.sessionState.value = testSession(displayName = "Renamed")
        assertEquals(DiscoveryDestination.Search, viewModel.uiState.value.current)

        session.sessionState.value = testSession(userId = "user-2", username = "other")
        val reset = viewModel.uiState.awaitState {
            it.backStack == listOf(DiscoveryDestination.Home)
        }
        assertEquals(DiscoveryDestination.Home, reset.current)
    }

    @Test
    fun `destination keys distinguish routes`() {
        assertTrue(DiscoveryDestination.Home.key.isNotBlank())
        assertTrue(
            DiscoveryDestination.ItemDetail("a").key !=
                DiscoveryDestination.ItemDetail("b").key
        )
        assertTrue(
            DiscoveryDestination.Browse("1", "A", "movie").key !=
                DiscoveryDestination.Browse("2", "A", "movie").key
        )
    }
}
