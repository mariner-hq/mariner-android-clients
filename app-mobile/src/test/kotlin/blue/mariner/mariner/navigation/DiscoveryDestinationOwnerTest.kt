package blue.mariner.mariner.navigation

import android.os.Bundle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.testSession
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DiscoveryDestinationOwnerTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `popping a destination clears its scope and saved state`() = runTest {
        val navigation = DiscoveryNavigationViewModel(FakeSessionGateway(), SavedStateHandle())
        navigation.navigate(DiscoveryDestination.Search)
        val oldOwner = navigation.ownerFor(DiscoveryDestination.Search.key)
        val oldViewModel = createViewModel(oldOwner)
        oldViewModel.value = "popped"

        assertTrue(navigation.back())
        navigation.retainDestinations(navigation.uiState.value.backStack.map { it.key }.toSet())

        assertTrue(oldViewModel.cleared)
        val newOwner = navigation.ownerFor(DiscoveryDestination.Search.key)
        assertNotSame(oldOwner, newOwner)
        val newViewModel = createViewModel(newOwner)
        assertNotSame(oldViewModel.savedStateHandle, newViewModel.savedStateHandle)
        assertNull(newViewModel.value)
    }

    @Test
    fun `session reset clears destination scopes and saved state`() = runTest {
        val session = FakeSessionGateway()
        val navigation = DiscoveryNavigationViewModel(session, SavedStateHandle())
        navigation.navigate(DiscoveryDestination.Search)
        val oldOwner = navigation.ownerFor(DiscoveryDestination.Search.key)
        val oldViewModel = createViewModel(oldOwner)
        oldViewModel.value = "signed-in"

        session.sessionState.value = null
        navigation.uiState.awaitState { it.backStack == listOf(DiscoveryDestination.Home) }

        assertTrue(oldViewModel.cleared)
        val newOwner = navigation.ownerFor(DiscoveryDestination.Search.key)
        assertNotSame(oldOwner, newOwner)
        val newViewModel = createViewModel(newOwner)
        assertNotSame(oldViewModel.savedStateHandle, newViewModel.savedStateHandle)
        assertNull(newViewModel.value)
    }

    @Test
    fun `saved state provider roundtrip restores route and destination state`() = runTest {
        val firstHandle = SavedStateHandle()
        val first = DiscoveryNavigationViewModel(FakeSessionGateway(), firstHandle)
        val search = DiscoveryDestination.Search
        val item = DiscoveryDestination.ItemDetail("item/1")
        first.navigate(search)
        first.navigate(item)
        createViewModel(first.ownerFor(search.key)).value = "search-state"
        createViewModel(first.ownerFor(item.key)).value = "item-state"

        val saved = restoreHandle(firstHandle.savedStateProvider().saveState())
        val restored = DiscoveryNavigationViewModel(FakeSessionGateway(), saved)

        assertEquals(
            listOf(DiscoveryDestination.Home, search, item),
            restored.uiState.value.backStack
        )
        assertEquals("search-state", createViewModel(restored.ownerFor(search.key)).value)
        assertEquals("item-state", createViewModel(restored.ownerFor(item.key)).value)
    }

    @Test
    fun `popped pending destination state is dropped before composition`() = runTest {
        val firstHandle = SavedStateHandle()
        val first = DiscoveryNavigationViewModel(FakeSessionGateway(), firstHandle)
        val search = DiscoveryDestination.Search
        val item = DiscoveryDestination.ItemDetail("item/1")
        first.navigate(search)
        first.navigate(item)
        createViewModel(first.ownerFor(search.key)).value = "search-state"
        createViewModel(first.ownerFor(item.key)).value = "item-state"

        val restoredHandle = restoreHandle(firstHandle.savedStateProvider().saveState())
        val restored = DiscoveryNavigationViewModel(FakeSessionGateway(), restoredHandle)
        assertTrue(restored.back())
        val activeState = restored.uiState.value
        assertEquals(search, activeState.current)
        restored.retainDestinations(activeState.backStack.map { it.key }.toSet())

        val afterPopHandle = restoreHandle(restoredHandle.savedStateProvider().saveState())
        val afterPop = DiscoveryNavigationViewModel(FakeSessionGateway(), afterPopHandle)
        assertEquals(listOf(DiscoveryDestination.Home, search), afterPop.uiState.value.backStack)
        assertEquals("search-state", createViewModel(afterPop.ownerFor(search.key)).value)
        assertNull(createViewModel(afterPop.ownerFor(item.key)).value)
    }

    @Test
    fun `account reset after restoration clears pending destination state`() = runTest {
        val firstHandle = SavedStateHandle()
        val first = DiscoveryNavigationViewModel(FakeSessionGateway(), firstHandle)
        first.navigate(DiscoveryDestination.Search)
        val search = DiscoveryDestination.Search
        createViewModel(first.ownerFor(search.key)).value = "search-state"

        val restoredHandle = restoreHandle(firstHandle.savedStateProvider().saveState())
        val session = FakeSessionGateway()
        val restored = DiscoveryNavigationViewModel(session, restoredHandle)
        session.sessionState.value = testSession(userId = "user-2", username = "other")
        restored.uiState.awaitState { it.backStack == listOf(DiscoveryDestination.Home) }

        val afterResetHandle = restoreHandle(restoredHandle.savedStateProvider().saveState())
        val afterReset = DiscoveryNavigationViewModel(FakeSessionGateway(), afterResetHandle)
        assertEquals(listOf(DiscoveryDestination.Home), afterReset.uiState.value.backStack)
        assertNull(createViewModel(afterReset.ownerFor(search.key)).value)
    }

    private fun restoreHandle(saved: Bundle): SavedStateHandle =
        SavedStateHandle.createHandle(saved, null)

    private fun createViewModel(owner: ViewModelStoreOwner): DestinationViewModel =
        ViewModelProvider(owner, factory)[DestinationViewModel::class.java]

    private class DestinationViewModelFactory : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
            val viewModel = DestinationViewModel(extras.createSavedStateHandle())
            return modelClass.cast(viewModel)
                ?: error("Unexpected view model ${modelClass.name}")
        }
    }

    private class DestinationViewModel(val savedStateHandle: SavedStateHandle) : ViewModel() {
        var cleared: Boolean = false
            private set

        var value: String?
            get() = savedStateHandle[VALUE_KEY]
            set(newValue) {
                savedStateHandle[VALUE_KEY] = newValue
            }

        override fun onCleared() {
            cleared = true
        }

        private companion object {
            const val VALUE_KEY = "destination_value"
        }
    }

    private companion object {
        val factory: ViewModelProvider.Factory = DestinationViewModelFactory()
    }
}
