package blue.mariner.mariner.navigation

import android.os.Bundle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.DiscoveryBreadthSessionFixture
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.testSession
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class DiscoveryDestinationOwnerTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `mini survives browsing and expands above current stack with the same owner`() {
        val handle = SavedStateHandle()
        val session = FakeSessionGateway()
        val navigation = DiscoveryNavigationViewModel(session, handle)
        val player = DiscoveryDestination.Playback("one", "First")
        val detail = DiscoveryDestination.ItemDetail("one")
        navigation.navigate(detail)
        navigation.navigate(player)
        val owner = navigation.ownerFor(player.key)
        val model = createViewModel(owner)
        navigation.minimize(player)
        assertEquals(detail, navigation.uiState.value.current)
        navigation.selectTab(PrimaryDestination.Search)
        navigation.navigate(DiscoveryDestination.ItemDetail("two"))
        navigation.back()
        val browsing = navigation.uiState.value
        assertSame(player, browsing.minimized)
        assertSame(owner, navigation.ownerFor(player.key))
        val cold = DiscoveryNavigationViewModel(
            session,
            restoreHandle(handle.savedStateProvider().saveState())
        )
        assertNull(cold.uiState.value.minimized)
        assertEquals(browsing.tabStacks, cold.uiState.value.tabStacks)
        navigation.restore(player)
        assertNull(navigation.uiState.value.minimized)
        assertSame(owner, navigation.ownerFor(navigation.uiState.value.currentScopeKey))
        navigation.back()
        assertTrue(model.cleared)
        assertEquals(browsing.tabStacks, navigation.uiState.value.tabStacks)
    }

    @Test
    fun `starting playback retires covered player without losing subtitle or detail history`() {
        val navigation = DiscoveryNavigationViewModel(FakeSessionGateway(), SavedStateHandle())
        val player = DiscoveryDestination.Playback("one", "First")
        val detail = DiscoveryDestination.ItemDetail(player.itemId)
        val subtitles = DiscoveryDestination.SubtitleManagement(player.itemId, player.title)
        navigation.navigate(detail)
        navigation.navigate(player)
        val model = createViewModel(navigation.ownerFor(player.key))
        navigation.navigate(subtitles)
        navigation.selectTab(PrimaryDestination.Search)
        assertFalse(model.cleared)
        navigation.navigate(DiscoveryDestination.Playback("two", "Second"))
        assertTrue(model.cleared)
        val next = createViewModel(navigation.ownerFor(navigation.uiState.value.currentScopeKey))
        assertEquals(
            listOf(DiscoveryDestination.Home, detail, subtitles),
            navigation.uiState.value.stackFor(PrimaryDestination.Home)
        )
        navigation.goHome()
        assertTrue(next.cleared)
    }

    @Test
    fun `replacement party close and session expiry retire mini before reuse`() = runTest {
        val session = FakeSessionGateway()
        val navigation = DiscoveryNavigationViewModel(session, SavedStateHandle())
        val first = DiscoveryDestination.Playback("one", "First")
        navigation.navigate(first)
        val model = createViewModel(navigation.ownerFor(first.key))
        navigation.minimize(first)
        val next = DiscoveryDestination.Playback("two", "Second")
        navigation.navigate(next)
        assertTrue(model.cleared)
        val second = createViewModel(navigation.ownerFor(next.key))
        navigation.minimize(next)
        navigation.closeMini(first)
        assertSame(next, navigation.uiState.value.minimized)
        navigation.navigate(DiscoveryDestination.PartyLobby("party"))
        assertTrue(second.cleared)
        assertNull(navigation.uiState.value.minimized)
        navigation.back()
        navigation.navigate(first)
        val third = createViewModel(navigation.ownerFor(first.key))
        navigation.minimize(first)
        navigation.closeMini(first)
        assertTrue(third.cleared)
        assertEquals(DiscoveryDestination.Home, navigation.uiState.value.current)
        navigation.navigate(next)
        val fourth = createViewModel(navigation.ownerFor(next.key))
        navigation.minimize(next)
        session.sessionState.value = null
        runCurrent()
        assertTrue(fourth.cleared)
        assertNull(navigation.uiState.value.minimized)
    }

    @Test
    fun `immediate reopen drops pending detail state and retains inactive tab and feed`() {
        val handle = SavedStateHandle()
        val session = FakeSessionGateway()
        val first = DiscoveryNavigationViewModel(session, handle)
        val item = DiscoveryDestination.ItemDetail("same")
        first.navigate(item)
        createViewModel(first.ownerFor(PrimaryDestination.Home, item)).value = "home"
        createViewModel(first.ownerFor(SHARED_HOME_SCOPE_KEY)).value = "feed"
        first.selectTab(PrimaryDestination.Search)
        first.navigate(item)
        createViewModel(first.ownerFor(PrimaryDestination.Search, item)).value = "old"

        val restored = DiscoveryNavigationViewModel(
            session,
            restoreHandle(handle.savedStateProvider().saveState())
        )
        val original = first.uiState.value
        assertEquals(original.saveableKeys, restored.uiState.value.saveableKeys)
        assertTrue(restored.back())
        restored.navigate(item)
        val reopened = restored.uiState.value
        assertNotEquals(
            original.saveableKey(original.currentScopeKey),
            reopened.saveableKey(reopened.currentScopeKey)
        )
        assertNull(createViewModel(restored.ownerFor(PrimaryDestination.Search, item)).value)
        val home = restored.ownerFor(PrimaryDestination.Home, item)
        assertEquals("home", createViewModel(home).value)
        assertEquals("feed", createViewModel(restored.ownerFor(SHARED_HOME_SCOPE_KEY)).value)
    }

    @Test
    fun `same depth replacement clears only the removed scope before saving`() {
        val handle = SavedStateHandle()
        val session = FakeSessionGateway()
        val navigation = DiscoveryNavigationViewModel(session, handle)
        val feed = createViewModel(navigation.ownerFor(SHARED_HOME_SCOPE_KEY))
        val item = DiscoveryDestination.ItemDetail("one")
        navigation.navigate(item)
        val detail = createViewModel(navigation.ownerFor(PrimaryDestination.Home, item))
        val first = DiscoveryDestination.Playback("one", "First")
        val next = DiscoveryDestination.Playback("two", "Second")
        navigation.navigate(first)
        val player = createViewModel(navigation.ownerFor(PrimaryDestination.Home, first))
        player.value = "old"

        navigation.replaceCurrent(next)
        assertTrue(player.cleared)
        assertFalse(feed.cleared)
        assertFalse(detail.cleared)
        val restored = DiscoveryNavigationViewModel(
            session,
            restoreHandle(handle.savedStateProvider().saveState())
        )
        assertEquals(
            listOf(DiscoveryDestination.Home, item, next),
            restored.uiState.value.backStack
        )
        restored.replaceCurrent(first)
        assertNull(createViewModel(restored.ownerFor(PrimaryDestination.Home, first)).value)
    }

    @Test
    fun `same user login clears every stack and shared Home but profile edits retain them`() =
        runTest {
            val session = DiscoveryBreadthSessionFixture()
            val handle = SavedStateHandle()
            val navigation = DiscoveryNavigationViewModel(session, handle)
            val item = DiscoveryDestination.ItemDetail("old")
            val models = PrimaryDestination.entries.map { tab ->
                navigation.selectTab(tab)
                navigation.navigate(item)
                createViewModel(navigation.ownerFor(tab, item)).apply { value = tab.key }
            } + createViewModel(navigation.ownerFor(SHARED_HOME_SCOPE_KEY))
            val before = navigation.uiState.value
            session.sessionState.value = testSession(displayName = "Renamed")
            runCurrent()
            assertEquals(before, navigation.uiState.value)
            assertTrue(models.none { it.cleared })

            session.relogin()
            runCurrent()
            assertEquals(DiscoveryNavigationState(sessionEpoch = 1), navigation.uiState.value)
            assertTrue(models.all { it.cleared })
            val restored = DiscoveryNavigationViewModel(
                session,
                restoreHandle(handle.savedStateProvider().saveState())
            )
            assertEquals(navigation.uiState.value, restored.uiState.value)
            PrimaryDestination.entries.forEach { tab ->
                assertNull(createViewModel(restored.ownerFor(tab, item)).value)
            }
        }

    @Test
    fun `popping a destination clears its scope and saved state`() = runTest {
        val navigation = DiscoveryNavigationViewModel(FakeSessionGateway(), SavedStateHandle())
        navigation.selectTab(PrimaryDestination.Search)
        navigation.navigate(DiscoveryDestination.ItemDetail("item/1"))
        val item = DiscoveryDestination.ItemDetail("item/1")
        val oldOwner = navigation.ownerFor(PrimaryDestination.Search, item)
        val oldViewModel = createViewModel(oldOwner)
        oldViewModel.value = "popped"

        assertTrue(navigation.back())
        navigation.retainDestinations(navigation.uiState.value.allDestinationKeys)

        assertTrue(oldViewModel.cleared)
        val newOwner = navigation.ownerFor(PrimaryDestination.Search, item)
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
        val oldOwner = navigation.ownerFor(PrimaryDestination.Search, DiscoveryDestination.Search)
        val oldViewModel = createViewModel(oldOwner)
        oldViewModel.value = "signed-in"

        session.sessionState.value = null
        navigation.uiState.awaitState { it.backStack == listOf(DiscoveryDestination.Home) }

        assertTrue(oldViewModel.cleared)
        val newOwner = navigation.ownerFor(PrimaryDestination.Search, DiscoveryDestination.Search)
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
        first.selectTab(PrimaryDestination.Search)
        first.navigate(item)
        createViewModel(first.ownerFor(PrimaryDestination.Search, search)).value = "search-state"
        createViewModel(first.ownerFor(PrimaryDestination.Search, item)).value = "item-state"

        val saved = restoreHandle(firstHandle.savedStateProvider().saveState())
        val restored = DiscoveryNavigationViewModel(FakeSessionGateway(), saved)

        assertEquals(PrimaryDestination.Search, restored.uiState.value.selected)
        assertEquals(listOf(search, item), restored.uiState.value.backStack)
        assertEquals(
            "search-state",
            createViewModel(restored.ownerFor(PrimaryDestination.Search, search)).value
        )
        assertEquals(
            "item-state",
            createViewModel(restored.ownerFor(PrimaryDestination.Search, item)).value
        )
    }

    @Test
    fun `popped pending destination state is dropped before composition`() = runTest {
        val firstHandle = SavedStateHandle()
        val first = DiscoveryNavigationViewModel(FakeSessionGateway(), firstHandle)
        val search = DiscoveryDestination.Search
        val item = DiscoveryDestination.ItemDetail("item/1")
        first.selectTab(PrimaryDestination.Search)
        first.navigate(item)
        createViewModel(first.ownerFor(PrimaryDestination.Search, search)).value = "search-state"
        createViewModel(first.ownerFor(PrimaryDestination.Search, item)).value = "item-state"

        val restoredHandle = restoreHandle(firstHandle.savedStateProvider().saveState())
        val restored = DiscoveryNavigationViewModel(FakeSessionGateway(), restoredHandle)
        assertTrue(restored.back())
        val activeState = restored.uiState.value
        assertEquals(search, activeState.current)
        restored.retainDestinations(activeState.allDestinationKeys)

        val afterPopHandle = restoreHandle(restoredHandle.savedStateProvider().saveState())
        val afterPop = DiscoveryNavigationViewModel(FakeSessionGateway(), afterPopHandle)
        assertEquals(listOf(search), afterPop.uiState.value.backStack)
        assertEquals(
            "search-state",
            createViewModel(afterPop.ownerFor(PrimaryDestination.Search, search)).value
        )
        assertNull(createViewModel(afterPop.ownerFor(PrimaryDestination.Search, item)).value)
    }

    @Test
    fun `account reset after restoration clears pending destination state`() = runTest {
        val firstHandle = SavedStateHandle()
        val first = DiscoveryNavigationViewModel(FakeSessionGateway(), firstHandle)
        first.selectTab(PrimaryDestination.Search)
        val search = DiscoveryDestination.Search
        createViewModel(first.ownerFor(PrimaryDestination.Search, search)).value = "search-state"

        val restoredHandle = restoreHandle(firstHandle.savedStateProvider().saveState())
        val session = FakeSessionGateway()
        val restored = DiscoveryNavigationViewModel(session, restoredHandle)
        session.sessionState.value = testSession(userId = "user-2", username = "other")
        restored.uiState.awaitState { it.backStack == listOf(DiscoveryDestination.Home) }

        val afterResetHandle = restoreHandle(restoredHandle.savedStateProvider().saveState())
        val afterReset = DiscoveryNavigationViewModel(FakeSessionGateway(), afterResetHandle)
        assertEquals(listOf(DiscoveryDestination.Home), afterReset.uiState.value.backStack)
        assertNull(createViewModel(afterReset.ownerFor(PrimaryDestination.Search, search)).value)
    }

    @Test
    fun `same item in Home and Search keeps independent owners and saved state`() = runTest {
        val firstHandle = SavedStateHandle()
        val first = DiscoveryNavigationViewModel(FakeSessionGateway(), firstHandle)
        val item = DiscoveryDestination.ItemDetail("item/1")
        first.navigate(item)
        first.selectTab(PrimaryDestination.Search)
        first.navigate(item)

        val homeOwner = first.ownerFor(PrimaryDestination.Home, item)
        val searchOwner = first.ownerFor(PrimaryDestination.Search, item)
        assertNotSame(homeOwner, searchOwner)
        val homeViewModel = createViewModel(homeOwner)
        val searchViewModel = createViewModel(searchOwner)
        homeViewModel.value = "home-state"
        searchViewModel.value = "search-state"
        assertNotSame(homeViewModel.savedStateHandle, searchViewModel.savedStateHandle)

        val restoredHandle = restoreHandle(firstHandle.savedStateProvider().saveState())
        val restored = DiscoveryNavigationViewModel(FakeSessionGateway(), restoredHandle)
        assertEquals(
            listOf(DiscoveryDestination.Home, item),
            restored.uiState.value.stackFor(PrimaryDestination.Home)
        )
        assertEquals(
            listOf(DiscoveryDestination.Search, item),
            restored.uiState.value.stackFor(PrimaryDestination.Search)
        )
        assertEquals(
            "home-state",
            createViewModel(restored.ownerFor(PrimaryDestination.Home, item)).value
        )
        assertEquals(
            "search-state",
            createViewModel(restored.ownerFor(PrimaryDestination.Search, item)).value
        )
    }

    @Test
    fun `popping same item in one tab disposes only that tab scope`() = runTest {
        val navigation = DiscoveryNavigationViewModel(FakeSessionGateway(), SavedStateHandle())
        val item = DiscoveryDestination.ItemDetail("item/1")
        navigation.navigate(item)
        navigation.selectTab(PrimaryDestination.Search)
        navigation.navigate(item)
        val homeOwner = navigation.ownerFor(PrimaryDestination.Home, item)
        val homeViewModel = createViewModel(homeOwner)
        homeViewModel.value = "home-state"
        val searchOwner = navigation.ownerFor(PrimaryDestination.Search, item)
        val searchViewModel = createViewModel(searchOwner)
        searchViewModel.value = "search-state"

        assertTrue(navigation.back())
        navigation.retainDestinations(navigation.uiState.value.allDestinationKeys)

        assertFalse(homeViewModel.cleared)
        assertTrue(searchViewModel.cleared)
        assertSame(homeOwner, navigation.ownerFor(PrimaryDestination.Home, item))
        assertEquals(
            "home-state",
            createViewModel(navigation.ownerFor(PrimaryDestination.Home, item)).value
        )
        val newSearchOwner = navigation.ownerFor(PrimaryDestination.Search, item)
        assertNotSame(searchOwner, newSearchOwner)
        assertNull(createViewModel(newSearchOwner).value)
    }

    @Test
    fun `account change clears same item scopes in both tabs`() = runTest {
        val session = FakeSessionGateway()
        val handle = SavedStateHandle()
        val navigation = DiscoveryNavigationViewModel(session, handle)
        val item = DiscoveryDestination.ItemDetail("item/1")
        navigation.navigate(item)
        navigation.selectTab(PrimaryDestination.Search)
        navigation.navigate(item)
        val homeOwner = navigation.ownerFor(PrimaryDestination.Home, item)
        val homeViewModel = createViewModel(homeOwner)
        homeViewModel.value = "home-state"
        val searchOwner = navigation.ownerFor(PrimaryDestination.Search, item)
        val searchViewModel = createViewModel(searchOwner)
        searchViewModel.value = "search-state"

        session.sessionState.value = testSession(userId = "user-2", username = "other")
        navigation.uiState.awaitState {
            it.selected == PrimaryDestination.Home &&
                it.stackFor(PrimaryDestination.Home) == listOf(DiscoveryDestination.Home) &&
                it.stackFor(PrimaryDestination.Search) == listOf(DiscoveryDestination.Search)
        }

        assertTrue(homeViewModel.cleared)
        assertTrue(searchViewModel.cleared)
        val newHomeOwner = navigation.ownerFor(PrimaryDestination.Home, item)
        val newSearchOwner = navigation.ownerFor(PrimaryDestination.Search, item)
        assertNotSame(homeOwner, newHomeOwner)
        assertNotSame(searchOwner, newSearchOwner)
        assertNull(createViewModel(newHomeOwner).value)
        assertNull(createViewModel(newSearchOwner).value)

        val restoredHandle = restoreHandle(handle.savedStateProvider().saveState())
        val recreated = DiscoveryNavigationViewModel(FakeSessionGateway(), restoredHandle)
        assertNull(createViewModel(recreated.ownerFor(PrimaryDestination.Home, item)).value)
        assertNull(createViewModel(recreated.ownerFor(PrimaryDestination.Search, item)).value)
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
