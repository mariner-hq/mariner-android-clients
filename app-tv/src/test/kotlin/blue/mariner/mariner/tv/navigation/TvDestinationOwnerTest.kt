package blue.mariner.mariner.tv.navigation

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.SavedStateViewModelFactory
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStoreOwner
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.tv.FakeTvSessionGateway
import blue.mariner.mariner.tv.awaitTvState
import blue.mariner.mariner.tv.testTvSession
import dagger.hilt.android.ViewModelLifecycle
import dagger.hilt.android.components.ViewModelComponent
import dagger.hilt.android.internal.builders.ViewModelComponentBuilder
import dagger.hilt.android.internal.lifecycle.HiltViewModelFactory
import dagger.hilt.internal.GeneratedComponent
import javax.inject.Provider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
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
    fun `hilt view model creation through destination owner supplies a saved state handle`() =
        runTest {
            val navigation = TvNavigationViewModel(
                FakeTvSessionGateway(),
                SavedStateHandle()
            )
            val harness = HiltFactoryHarness()
            val owner = navigation.ownerFor(TvDestination.Search.key)

            val viewModel = harness.create(owner)
            viewModel.value = "tv-search"

            assertEquals("tv-search", viewModel.value)
        }

    @Test
    fun `distinct detail entries keep distinct owners and saved state handles`() = runTest {
        val navigation = TvNavigationViewModel(
            FakeTvSessionGateway(),
            SavedStateHandle()
        )
        navigation.navigate(TvDestination.ItemDetail("item-a"))
        navigation.navigate(TvDestination.ItemDetail("item-b"))
        val harness = HiltFactoryHarness()
        val firstOwner = navigation.ownerFor(TvDestination.ItemDetail("item-a").key)
        val secondOwner = navigation.ownerFor(TvDestination.ItemDetail("item-b").key)

        val first = harness.create(firstOwner)
        val second = harness.create(secondOwner)
        first.value = "first"
        second.value = "second"

        assertNotSame(firstOwner, secondOwner)
        assertNotSame(first, second)
        assertNotSame(first.savedStateHandle, second.savedStateHandle)
        assertEquals("first", first.value)
        assertEquals("second", second.value)
    }

    @Test
    fun `configuration retains the destination owner view model and handle`() = runTest {
        val navigation = TvNavigationViewModel(
            FakeTvSessionGateway(),
            SavedStateHandle()
        )
        navigation.navigate(TvDestination.Search)
        val harness = HiltFactoryHarness()
        val owner = navigation.ownerFor(TvDestination.Search.key)
        val first = harness.create(owner)
        first.value = "retained"

        val recreatedOwner = navigation.ownerFor(TvDestination.Search.key)
        val recreated = harness.create(recreatedOwner)

        assertSame(owner, recreatedOwner)
        assertSame(first, recreated)
        assertEquals("retained", recreated.value)
    }

    @Test
    fun `popping a destination clears its view model and discards its saved state`() = runTest {
        val navigation = TvNavigationViewModel(
            FakeTvSessionGateway(),
            SavedStateHandle()
        )
        navigation.navigate(TvDestination.Search)
        val harness = HiltFactoryHarness()
        val oldOwner = navigation.ownerFor(TvDestination.Search.key)
        val oldViewModel = harness.create(oldOwner)
        oldViewModel.value = "popped"

        assertTrue(navigation.back())
        navigation.retainDestinations(navigation.uiState.value.backStack.map { it.key }.toSet())

        assertTrue(oldViewModel.cleared)
        val newOwner = navigation.ownerFor(TvDestination.Search.key)
        assertNotSame(oldOwner, newOwner)
        val newViewModel = harness.create(newOwner)
        assertNotSame(oldViewModel, newViewModel)
        assertNotSame(oldViewModel.savedStateHandle, newViewModel.savedStateHandle)
        assertNull(newViewModel.value)
    }

    @Test
    fun `account change clears destination scopes and handles`() = runTest {
        val session = FakeTvSessionGateway()
        val navigation = TvNavigationViewModel(session, SavedStateHandle())
        navigation.navigate(TvDestination.Search)
        val harness = HiltFactoryHarness()
        val oldOwner = navigation.ownerFor(TvDestination.Search.key)
        val oldViewModel = harness.create(oldOwner)
        oldViewModel.value = "signed-in"

        session.sessionState.value = testTvSession(userId = "user-2", username = "other")
        navigation.uiState.awaitTvState { it.backStack == listOf(TvDestination.Home) }

        assertTrue(oldViewModel.cleared)
        val newOwner = navigation.ownerFor(TvDestination.Search.key)
        assertNotSame(oldOwner, newOwner)
        val newViewModel = harness.create(newOwner)
        assertNotSame(oldViewModel.savedStateHandle, newViewModel.savedStateHandle)
        assertNull(newViewModel.value)
    }

    @Test
    fun `process restoration recreates the destination owner with its saved state`() = runTest {
        val firstHandle = SavedStateHandle()
        val first = TvNavigationViewModel(FakeTvSessionGateway(), firstHandle)
        first.navigate(TvDestination.Search)
        val harness = HiltFactoryHarness()
        val firstOwner = first.ownerFor(TvDestination.Search.key)
        val firstViewModel = harness.create(firstOwner)
        firstViewModel.value = "restored"

        val saved = firstHandle.savedStateProvider().saveState()
        val restoredHandle = SavedStateHandle.createHandle(saved, null)
        val restored = TvNavigationViewModel(FakeTvSessionGateway(), restoredHandle)
        assertEquals(
            listOf(TvDestination.Home, TvDestination.Search),
            restored.uiState.value.backStack
        )

        val restoredOwner = restored.ownerFor(TvDestination.Search.key)
        val restoredViewModel = harness.create(restoredOwner)

        assertNotSame(firstOwner, restoredOwner)
        assertNotSame(firstViewModel, restoredViewModel)
        assertNotSame(firstViewModel.savedStateHandle, restoredViewModel.savedStateHandle)
        assertEquals("restored", restoredViewModel.value)
    }

    private class HiltFactoryHarness {
        private val builder = RecordingViewModelComponentBuilder()
        private val factory: ViewModelProvider.Factory = HiltViewModelFactory(
            mapOf<Class<*>, Boolean>(TestDestinationViewModel::class.java to true),
            SavedStateViewModelFactory(),
            builder
        )

        fun create(owner: ViewModelStoreOwner): TestDestinationViewModel =
            ViewModelProvider(owner, factory)[TestDestinationViewModel::class.java]
    }

    private class RecordingViewModelComponentBuilder : ViewModelComponentBuilder {
        private var savedStateHandle: SavedStateHandle? = null

        override fun savedStateHandle(
            savedStateHandle: SavedStateHandle
        ): ViewModelComponentBuilder {
            this.savedStateHandle = savedStateHandle
            return this
        }

        override fun viewModelLifecycle(
            viewModelLifecycle: ViewModelLifecycle
        ): ViewModelComponentBuilder = this

        override fun build(): ViewModelComponent {
            val handle = checkNotNull(savedStateHandle)
            return TestViewModelComponent(handle)
        }
    }

    private class TestViewModelComponent(private val savedStateHandle: SavedStateHandle) :
        ViewModelComponent,
        GeneratedComponent,
        HiltViewModelFactory.ViewModelFactoriesEntryPoint {
        override fun getHiltViewModelMap(): Map<Class<*>, Provider<ViewModel>> = mapOf(
            TestDestinationViewModel::class.java to Provider {
                TestDestinationViewModel(savedStateHandle)
            }
        )

        override fun getHiltViewModelAssistedMap(): Map<Class<*>, Any?> = emptyMap()
    }

    private class TestDestinationViewModel(val savedStateHandle: SavedStateHandle) : ViewModel() {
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
}
