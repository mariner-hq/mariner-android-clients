package blue.mariner.mariner.navigation

import androidx.lifecycle.SavedStateHandle
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.testSession
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AccountNavigationTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `account destination persists restores and pops back home`() = runTest {
        val savedState = SavedStateHandle()
        val first = DiscoveryNavigationViewModel(FakeSessionGateway(), savedState)
        first.navigate(DiscoveryDestination.Account)

        val restored = DiscoveryNavigationViewModel(FakeSessionGateway(), savedState)
        assertEquals(PrimaryDestination.Account, restored.uiState.value.selected)
        assertEquals(listOf(DiscoveryDestination.Account), restored.uiState.value.backStack)
        assertEquals(DiscoveryDestination.Account, restored.uiState.value.current)
        assertTrue(restored.uiState.value.canGoBack)
        assertTrue(restored.back())
        assertEquals(PrimaryDestination.Home, restored.uiState.value.selected)
        assertEquals(DiscoveryDestination.Home, restored.uiState.value.current)
    }

    @Test
    fun `activity restores on the account tab and Back returns to account`() = runTest {
        val savedState = SavedStateHandle()
        val first = DiscoveryNavigationViewModel(FakeSessionGateway(), savedState)
        first.navigate(DiscoveryDestination.Account)
        first.navigate(DiscoveryDestination.ActivityFeed)
        val restored = DiscoveryNavigationViewModel(FakeSessionGateway(), savedState)
        assertEquals(PrimaryDestination.Account, restored.uiState.value.selected)
        assertEquals(DiscoveryDestination.ActivityFeed, restored.uiState.value.current)
        assertTrue(restored.back())
        assertEquals(DiscoveryDestination.Account, restored.uiState.value.current)
    }

    @Test
    fun `preferences destination persists restores and pops back to account`() = runTest {
        val savedState = SavedStateHandle()
        val first = DiscoveryNavigationViewModel(FakeSessionGateway(), savedState)
        first.navigate(DiscoveryDestination.Account)
        first.navigate(DiscoveryDestination.Preferences)
        assertEquals("preferences", DiscoveryDestination.Preferences.key)

        val restored = DiscoveryNavigationViewModel(FakeSessionGateway(), savedState)
        assertEquals(
            listOf(DiscoveryDestination.Account, DiscoveryDestination.Preferences),
            restored.uiState.value.backStack
        )
        assertTrue(restored.back())
        assertEquals(DiscoveryDestination.Account, restored.uiState.value.current)
        assertTrue(restored.back())
        assertEquals(PrimaryDestination.Home, restored.uiState.value.selected)
        assertEquals(DiscoveryDestination.Home, restored.uiState.value.current)
    }

    @Test
    fun `finish navigation helpers return to home root or current item details`() = runTest {
        val viewModel = DiscoveryNavigationViewModel(FakeSessionGateway(), SavedStateHandle())
        viewModel.navigate(DiscoveryDestination.ItemDetail("item-1"))
        viewModel.navigate(DiscoveryDestination.Playback("item-1", "Arrival"))
        viewModel.goToItemDetail("item-1")
        assertEquals(DiscoveryDestination.ItemDetail("item-1"), viewModel.uiState.value.current)
        assertEquals(2, viewModel.uiState.value.backStack.size)

        viewModel.navigate(DiscoveryDestination.Playback("item-2", "Other"))
        viewModel.goHome()
        assertEquals(listOf(DiscoveryDestination.Home), viewModel.uiState.value.backStack)

        val switched = DiscoveryNavigationViewModel(FakeSessionGateway(), SavedStateHandle())
        switched.navigate(DiscoveryDestination.Playback("item-2", "Other"))
        switched.goToItemDetail("item-2")
        assertEquals(DiscoveryDestination.ItemDetail("item-2"), switched.uiState.value.current)
        assertEquals(
            listOf(DiscoveryDestination.Home, DiscoveryDestination.ItemDetail("item-2")),
            switched.uiState.value.backStack
        )
    }

    @Test
    fun `account destination has a stable key and resets on sign out`() = runTest {
        assertEquals("account", DiscoveryDestination.Account.key)
        val session = FakeSessionGateway()
        val viewModel = DiscoveryNavigationViewModel(session, SavedStateHandle())
        viewModel.navigate(DiscoveryDestination.Account)

        session.sessionState.value = null
        val reset = viewModel.uiState.awaitState {
            it.backStack == listOf(DiscoveryDestination.Home)
        }
        assertEquals(DiscoveryDestination.Home, reset.current)
    }

    @Test
    fun `account destination resets on account switch`() = runTest {
        val session = FakeSessionGateway()
        val viewModel = DiscoveryNavigationViewModel(session, SavedStateHandle())
        viewModel.navigate(DiscoveryDestination.Account)
        session.sessionState.value = testSession(userId = "user-2", username = "other")
        val reset = viewModel.uiState.awaitState {
            it.backStack == listOf(DiscoveryDestination.Home)
        }
        assertEquals(DiscoveryDestination.Home, reset.current)
    }
}
