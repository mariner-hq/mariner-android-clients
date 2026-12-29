package blue.mariner.mariner.core.navigation

import android.os.Bundle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DestinationScopeStoreTest {
    @Test
    fun `owners provide creation extras and isolated saved state handles`() {
        val store = DestinationScopeStore(SavedStateHandle(), STATE_KEY)

        val firstOwner = store.ownerFor("item:first")
        val secondOwner = store.ownerFor("item:second")
        val first = viewModel(firstOwner)
        val second = viewModel(secondOwner)
        first.value = "first-state"
        second.value = "second-state"

        assertNotSame(firstOwner, secondOwner)
        assertNotSame(first, second)
        assertNotSame(first.savedStateHandle, second.savedStateHandle)
        assertEquals("first-state", first.value)
        assertEquals("second-state", second.value)
    }

    @Test
    fun `real saved state roundtrip restores scopes and preserves uncomposed entries`() {
        val firstHandle = SavedStateHandle()
        val firstStore = DestinationScopeStore(firstHandle, STATE_KEY)
        val firstViewModel = viewModel(firstStore.ownerFor("item:first"))
        firstViewModel.value = "first-state"
        val secondViewModel = viewModel(firstStore.ownerFor("item:second"))
        secondViewModel.value = "second-state"

        val restoredHandle = restoreHandle(firstHandle.savedStateProvider().saveState())
        val restoredStore = DestinationScopeStore(restoredHandle, STATE_KEY)
        val restoredFirst = viewModel(restoredStore.ownerFor("item:first"))
        assertEquals("first-state", restoredFirst.value)

        val secondSave = restoredHandle.savedStateProvider().saveState()
        val secondRestoreStore = DestinationScopeStore(restoreHandle(secondSave), STATE_KEY)
        val restoredSecond = viewModel(secondRestoreStore.ownerFor("item:second"))
        assertEquals("second-state", restoredSecond.value)
    }

    @Test
    fun `restored uncomposed entry drops when popped before composing`() {
        val restoredHandle = restoreHandle(savedStateWithTwoEntries())
        val store = DestinationScopeStore(restoredHandle, STATE_KEY)
        viewModel(store.ownerFor("item:first"))

        store.retain(setOf("item:first"))

        val afterPopStore = DestinationScopeStore(
            restoreHandle(restoredHandle.savedStateProvider().saveState()),
            STATE_KEY
        )
        val freshSecond = viewModel(afterPopStore.ownerFor("item:second"))
        assertNull(freshSecond.value)
    }

    @Test
    fun `clear drops active and uncomposed restored scopes`() {
        val restoredHandle = restoreHandle(savedStateWithTwoEntries())
        val store = DestinationScopeStore(restoredHandle, STATE_KEY)
        val active = viewModel(store.ownerFor("item:first"))
        active.value = "changed"

        store.clear()

        assertTrue(active.cleared)
        val afterClearStore = DestinationScopeStore(
            restoreHandle(restoredHandle.savedStateProvider().saveState()),
            STATE_KEY
        )
        val freshFirst = viewModel(afterClearStore.ownerFor("item:first"))
        val freshSecond = viewModel(afterClearStore.ownerFor("item:second"))
        assertNull(freshFirst.value)
        assertNull(freshSecond.value)
    }

    private fun savedStateWithTwoEntries(): Bundle {
        val handle = SavedStateHandle()
        val store = DestinationScopeStore(handle, STATE_KEY)
        viewModel(store.ownerFor("item:first")).value = "first-state"
        viewModel(store.ownerFor("item:second")).value = "second-state"
        return handle.savedStateProvider().saveState()
    }

    private fun restoreHandle(saved: Bundle): SavedStateHandle =
        SavedStateHandle.createHandle(saved, null)

    private fun viewModel(owner: ViewModelStoreOwner): SavedStateViewModel =
        ViewModelProvider(owner, factory)[SavedStateViewModel::class.java]

    private class SavedStateDestinationViewModelFactory : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
            val viewModel = SavedStateViewModel(extras.createSavedStateHandle())
            return modelClass.cast(viewModel)
                ?: error("Unexpected view model ${modelClass.name}")
        }
    }

    private class SavedStateViewModel(val savedStateHandle: SavedStateHandle) : ViewModel() {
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
        const val STATE_KEY = "destination_states"
        val factory: ViewModelProvider.Factory = SavedStateDestinationViewModelFactory()
    }
}
