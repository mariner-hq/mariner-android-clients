package blue.mariner.mariner.tv.navigation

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
