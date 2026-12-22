package blue.mariner.mariner.tv.navigation

import android.os.Bundle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.tv.FakeTvSessionGateway
import blue.mariner.mariner.tv.awaitTvState
import blue.mariner.mariner.tv.testTvSession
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
class TvDestinationOwnerTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `popping a destination clears its scope and saved state`() = runTest {
        val navigation = TvNavigationViewModel(FakeTvSessionGateway(), SavedStateHandle())
        navigation.navigate(TvDestination.Search)
        val oldOwner = navigation.ownerFor(TvDestination.Search.key)
        val oldViewModel = createViewModel(oldOwner)
        oldViewModel.value = "popped"

        assertTrue(navigation.back())
        navigation.retainDestinations(navigation.uiState.value.backStack.map { it.key }.toSet())

        assertTrue(oldViewModel.cleared)
        val newOwner = navigation.ownerFor(TvDestination.Search.key)
        assertNotSame(oldOwner, newOwner)
        val newViewModel = createViewModel(newOwner)
        assertNotSame(oldViewModel.savedStateHandle, newViewModel.savedStateHandle)
        assertNull(newViewModel.value)
    }

    @Test
    fun `account change clears destination scopes and saved state`() = runTest {
        val session = FakeTvSessionGateway()
        val navigation = TvNavigationViewModel(session, SavedStateHandle())
        navigation.navigate(TvDestination.Search)
        val oldOwner = navigation.ownerFor(TvDestination.Search.key)
        val oldViewModel = createViewModel(oldOwner)
        oldViewModel.value = "signed-in"

        session.sessionState.value = testTvSession(userId = "user-2", username = "other")
        navigation.uiState.awaitTvState { it.backStack == listOf(TvDestination.Home) }

        assertTrue(oldViewModel.cleared)
        val newOwner = navigation.ownerFor(TvDestination.Search.key)
        assertNotSame(oldOwner, newOwner)
        val newViewModel = createViewModel(newOwner)
        assertNotSame(oldViewModel.savedStateHandle, newViewModel.savedStateHandle)
        assertNull(newViewModel.value)
    }

    @Test
    fun `saved state provider roundtrip restores route and destination state`() = runTest {
        val firstHandle = SavedStateHandle()
        val first = TvNavigationViewModel(FakeTvSessionGateway(), firstHandle)
        val search = TvDestination.Search
        val item = TvDestination.ItemDetail("item/1")
        first.navigate(search)
        first.navigate(item)
        createViewModel(first.ownerFor(search.key)).value = "search-state"
        createViewModel(first.ownerFor(item.key)).value = "item-state"

        val saved = restoreHandle(firstHandle.savedStateProvider().saveState())
        val restored = TvNavigationViewModel(FakeTvSessionGateway(), saved)

        assertEquals(listOf(TvDestination.Home, search, item), restored.uiState.value.backStack)
        assertEquals("search-state", createViewModel(restored.ownerFor(search.key)).value)
        assertEquals("item-state", createViewModel(restored.ownerFor(item.key)).value)
    }

    @Test
    fun `popped pending destination state is dropped before composition`() = runTest {
        val firstHandle = SavedStateHandle()
        val first = TvNavigationViewModel(FakeTvSessionGateway(), firstHandle)
        val search = TvDestination.Search
        val item = TvDestination.ItemDetail("item/1")
        first.navigate(search)
        first.navigate(item)
        createViewModel(first.ownerFor(search.key)).value = "search-state"
        createViewModel(first.ownerFor(item.key)).value = "item-state"

        val restoredHandle = restoreHandle(firstHandle.savedStateProvider().saveState())
        val restored = TvNavigationViewModel(FakeTvSessionGateway(), restoredHandle)
        assertTrue(restored.back())
        val activeState = restored.uiState.value
        assertEquals(search, activeState.current)
        restored.retainDestinations(activeState.backStack.map { it.key }.toSet())

        val afterPopHandle = restoreHandle(restoredHandle.savedStateProvider().saveState())
        val afterPop = TvNavigationViewModel(FakeTvSessionGateway(), afterPopHandle)
        assertEquals(listOf(TvDestination.Home, search), afterPop.uiState.value.backStack)
        assertEquals("search-state", createViewModel(afterPop.ownerFor(search.key)).value)
        assertNull(createViewModel(afterPop.ownerFor(item.key)).value)
    }

    @Test
    fun `account reset after restoration clears pending destination state`() = runTest {
        val firstHandle = SavedStateHandle()
        val first = TvNavigationViewModel(FakeTvSessionGateway(), firstHandle)
        val search = TvDestination.Search
        first.navigate(search)
        createViewModel(first.ownerFor(search.key)).value = "search-state"

        val restoredHandle = restoreHandle(firstHandle.savedStateProvider().saveState())
        val session = FakeTvSessionGateway()
        val restored = TvNavigationViewModel(session, restoredHandle)
        session.sessionState.value = testTvSession(userId = "user-2", username = "other")
        restored.uiState.awaitTvState { it.backStack == listOf(TvDestination.Home) }

        val afterResetHandle = restoreHandle(restoredHandle.savedStateProvider().saveState())
        val afterReset = TvNavigationViewModel(FakeTvSessionGateway(), afterResetHandle)
        assertEquals(listOf(TvDestination.Home), afterReset.uiState.value.backStack)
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
