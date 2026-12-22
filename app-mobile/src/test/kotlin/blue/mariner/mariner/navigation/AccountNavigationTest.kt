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
        assertEquals(
            listOf(DiscoveryDestination.Home, DiscoveryDestination.Account),
            restored.uiState.value.backStack
        )
        assertEquals(DiscoveryDestination.Account, restored.uiState.value.current)
        assertTrue(restored.uiState.value.canGoBack)
        assertTrue(restored.back())
        assertEquals(DiscoveryDestination.Home, restored.uiState.value.current)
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
