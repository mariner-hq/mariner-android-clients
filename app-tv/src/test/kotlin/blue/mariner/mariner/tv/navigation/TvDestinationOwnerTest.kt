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
import blue.mariner.mariner.tv.replaceSignIn
import blue.mariner.mariner.tv.testTvSession
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
    fun `episode replacement owns fresh playback and Back returns directly to detail`() {
        val handle = SavedStateHandle()
        val session = FakeTvSessionGateway()
        val navigation = TvNavigationViewModel(session, handle)
        val detail = TvDestination.ItemDetail("a")
        val first = TvDestination.Playback("a", "One")
        val next = TvDestination.Playback("b", "Two")
        navigation.navigate(detail)
        navigation.navigate(first)
        val original = navigation.uiState.value.currentScopeKey
        navigation.replacePlayback(first, next)
        navigation.replacePlayback(first, TvDestination.Playback("c", "Stale"))
        assertNotEquals(original, navigation.uiState.value.currentScopeKey)
        val restored = TvNavigationViewModel(
            session,
            restoreHandle(handle.savedStateProvider().saveState())
        )
        assertEquals(next, restored.uiState.value.current)
        assertTrue(restored.back())
        assertEquals(detail, restored.uiState.value.current)
    }

    @Test
    fun `title revisited from filmography owns separate state and restores through Back`() {
        val handle = SavedStateHandle()
        val session = FakeTvSessionGateway()
        val navigation = TvNavigationViewModel(session, handle)
        val title = TvDestination.ShowDetail("series")
        val person = TvDestination.PersonDetail("person 1")
        navigation.navigate(title)
        val original = navigation.uiState.value.currentScopeKey
        navigation.navigate(person)
        navigation.navigate(title)
        val repeat = navigation.uiState.value.currentScopeKey
        assertNotEquals(original, repeat)
        val restored = TvNavigationViewModel(
            session,
            restoreHandle(handle.savedStateProvider().saveState())
        )
        assertEquals(repeat, restored.uiState.value.currentScopeKey)
        restored.back()
        assertEquals(person, restored.uiState.value.current)
        restored.back()
        assertEquals(original, restored.uiState.value.currentScopeKey)
    }

    @Test
    fun `only changed rail stacks are encoded and all four restore after login reset`() {
        val handle = SavedStateHandle()
        val session = FakeTvSessionGateway()
        val navigation = TvNavigationViewModel(session, handle)
        navigation.reset()
        val tabs = TvPrimaryDestination.entries
        tabs.forEach { tab ->
            navigation.selectTab(tab)
            navigation.navigate(TvDestination.ItemDetail("${tab.key}/1 | á"))
        }
        fun encoded(tab: TvPrimaryDestination) =
            checkNotNull(handle.get<ArrayList<String>>("tv_tab_stack_${tab.key}"))

        val saved = tabs.associateWith(::encoded)
        navigation.selectTab(TvPrimaryDestination.Search)
        tabs.forEach { tab -> assertSame(tab.key, saved[tab], encoded(tab)) }
        navigation.navigate(TvDestination.Playback("search/1", "Film | 2"))
        tabs.forEach { tab ->
            if (tab == TvPrimaryDestination.Search) {
                assertNotSame(saved[tab], encoded(tab))
            } else {
                assertSame(tab.key, saved[tab], encoded(tab))
            }
        }
        val restored = TvNavigationViewModel(
            session,
            restoreHandle(handle.savedStateProvider().saveState())
        )
        // Reselect signals are transient and must not replay after restoration.
        assertEquals(
            navigation.uiState.value.copy(reselectTokens = emptyMap()),
            restored.uiState.value
        )
        assertTrue(restored.back())
        assertEquals(
            TvDestination.ItemDetail("tv-tab-search/1 | á"),
            restored.uiState.value.current
        )
    }

    @Test
    fun `reopening a restored show changes only its own tab content key`() {
        val handle = SavedStateHandle()
        val session = FakeTvSessionGateway()
        val first = TvNavigationViewModel(session, handle)
        val show = TvDestination.ShowDetail("same")
        first.navigate(show)
        val home = first.uiState.value.currentScopeKey
        first.selectTab(TvPrimaryDestination.Search)
        first.navigate(show)
        val search = first.uiState.value.currentScopeKey
        val before = first.uiState.value
        val restored = TvNavigationViewModel(
            session,
            restoreHandle(handle.savedStateProvider().saveState())
        )
        assertEquals(before, restored.uiState.value)
        assertTrue(restored.back())
        assertNull(restored.uiState.value.saveableKeys[search])
        restored.navigate(show)
        val reopened = restored.uiState.value
        assertEquals(before.tabStacks, reopened.tabStacks)
        assertEquals(before.saveableKey(home), reopened.saveableKey(home))
        assertNotEquals(before.saveableKey(search), reopened.saveableKey(search))
        restored.reset()
        assertTrue(restored.uiState.value.saveableKeys.isEmpty())
    }

    @Test
    fun `popped restored detail cannot recover stale state before the next composition`() {
        val handle = SavedStateHandle()
        val session = FakeTvSessionGateway()
        val original = TvNavigationViewModel(session, handle)
        val item = TvDestination.ItemDetail("same")
        original.selectTab(TvPrimaryDestination.Search)
        original.seedSearchDetail(item)
        val restored = TvNavigationViewModel(
            session,
            restoreHandle(handle.savedStateProvider().saveState())
        )
        assertTrue(restored.back())
        restored.navigate(item)
        assertNull(createViewModel(restored.ownerFor(TvPrimaryDestination.Search, item)).value)
        val search = restored.ownerFor(TvPrimaryDestination.Search, TvDestination.Search)
        assertEquals("search-state", createViewModel(search).value)
    }

    @Test
    fun `popping a destination clears its scope and saved state`() = runTest {
        val navigation = TvNavigationViewModel(FakeTvSessionGateway(), SavedStateHandle())
        navigation.navigate(TvDestination.Search)
        val item = TvDestination.ItemDetail("item/1")
        navigation.navigate(item)
        val oldOwner = navigation.ownerFor(TvPrimaryDestination.Search, item)
        val oldViewModel = createViewModel(oldOwner)
        oldViewModel.value = "popped"

        assertTrue(navigation.back())
        val state = navigation.uiState.value
        assertEquals(TvDestination.Search, state.current)
        navigation.retainDestinations(state.allDestinationKeys)

        assertTrue(oldViewModel.cleared)
        val newOwner = navigation.ownerFor(TvPrimaryDestination.Search, item)
        assertNotSame(oldOwner, newOwner)
        val newViewModel = createViewModel(newOwner)
        assertNotSame(oldViewModel.savedStateHandle, newViewModel.savedStateHandle)
        assertNull(newViewModel.value)
    }

    @Test
    fun `switching rail destinations retains independent scoped stacks`() {
        runTest {
            val navigation = TvNavigationViewModel(FakeTvSessionGateway(), SavedStateHandle())
            navigation.selectTab(TvPrimaryDestination.Search)
            val searchRoot = TvDestination.Search
            val searchOwner = navigation.ownerFor(TvPrimaryDestination.Search, searchRoot)
            val searchViewModel = createViewModel(searchOwner)
            searchViewModel.value = "search-query"

            navigation.selectTab(TvPrimaryDestination.Library)
            val libraryRoot = TvDestination.Browse
            val libraryOwner = navigation.ownerFor(TvPrimaryDestination.Library, libraryRoot)
            val libraryViewModel = createViewModel(libraryOwner)
            libraryViewModel.value = "library-state"

            navigation.navigate(TvDestination.ItemDetail("shared-item"))
            val item = navigation.uiState.value.current as TvDestination.ItemDetail
            navigation.selectTab(TvPrimaryDestination.Search)
            navigation.navigate(item)

            val state = navigation.uiState.value
            assertEquals(TvPrimaryDestination.Search, state.selected)
            assertEquals(listOf(searchRoot, item), state.stackFor(TvPrimaryDestination.Search))
            assertEquals(
                listOf(libraryRoot, TvDestination.ItemDetail("shared-item")),
                state.stackFor(TvPrimaryDestination.Library)
            )
            navigation.retainDestinations(state.allDestinationKeys)
            assertEquals("search-query", createViewModel(searchOwner).value)
            assertEquals("library-state", createViewModel(libraryOwner).value)
            assertNotSame(
                navigation.ownerFor(TvPrimaryDestination.Search, item),
                navigation.ownerFor(TvPrimaryDestination.Library, item)
            )
        }
    }

    @Test
    fun `reselecting a rail destination pops it to root while keeping other stacks`() = runTest {
        val navigation = TvNavigationViewModel(FakeTvSessionGateway(), SavedStateHandle())
        navigation.selectTab(TvPrimaryDestination.Library)
        navigation.navigate(TvDestination.ItemDetail("item-1"))
        navigation.selectTab(TvPrimaryDestination.Home)
        navigation.selectTab(TvPrimaryDestination.Library)
        assertEquals(
            listOf(TvDestination.Browse, TvDestination.ItemDetail("item-1")),
            navigation.uiState.value.backStack
        )

        navigation.selectTab(TvPrimaryDestination.Library)
        val state = navigation.uiState.value
        assertEquals(TvPrimaryDestination.Library, state.selected)
        assertEquals(listOf(TvDestination.Browse), state.backStack)
        assertEquals(1L, state.reselectTokenFor(TvPrimaryDestination.Library))
        assertTrue(state.canGoBack)
    }

    @Test
    fun `back from a non-home rail root returns home and retains every stack`() = runTest {
        val navigation = TvNavigationViewModel(FakeTvSessionGateway(), SavedStateHandle())
        navigation.selectTab(TvPrimaryDestination.Library)
        navigation.navigate(TvDestination.ItemDetail("item-1"))
        navigation.back()
        assertEquals(TvDestination.Browse, navigation.uiState.value.current)
        assertTrue(navigation.back())
        val home = navigation.uiState.value
        assertEquals(TvPrimaryDestination.Home, home.selected)
        assertEquals(TvDestination.Home, home.current)
        assertEquals(
            listOf(TvDestination.Browse),
            home.stackFor(TvPrimaryDestination.Library)
        )
    }

    @Test
    fun `profile edits retain stacks but a new sign in for the same user clears owners`() =
        runTest {
            val session = FakeTvSessionGateway()
            val navigation = TvNavigationViewModel(session, SavedStateHandle())
            navigation.navigate(TvDestination.Search)
            val owner = navigation.ownerFor(navigation.uiState.value.currentScopeKey)
            val search = createViewModel(owner)
            navigation.navigate(TvDestination.ItemDetail("item-1"))
            val before = navigation.uiState.value
            session.sessionState.value = testTvSession(displayName = "Updated")
            testScheduler.advanceUntilIdle()
            assertEquals(before, navigation.uiState.value)
            assertTrue(!search.cleared)
            session.replaceSignIn()
            testScheduler.advanceUntilIdle()
            assertEquals(TvNavigationState(sessionEpoch = 1), navigation.uiState.value)
            assertTrue(search.cleared)
        }

    @Test
    fun `navigation rejects queued detail after silent client replacement`() = runTest {
        val session = FakeTvSessionGateway()
        session.replaceSignIn()
        val navigation = TvNavigationViewModel(session, SavedStateHandle())
        navigation.navigate(TvDestination.Search)
        val search = createViewModel(navigation.ownerFor(navigation.uiState.value.currentScopeKey))
        session.replaceSignIn()
        navigation.navigate(TvDestination.ItemDetail("stale"))
        assertTrue(search.cleared)
        assertEquals(TvNavigationState(sessionEpoch = 1), navigation.uiState.value)
        navigation.selectTab(TvPrimaryDestination.Library)
        assertEquals(TvDestination.Browse, navigation.uiState.value.current)
    }

    @Test
    fun `account change clears every destination scope and saved state`() = runTest {
        val session = FakeTvSessionGateway()
        val navigation = TvNavigationViewModel(session, SavedStateHandle())
        navigation.navigate(TvDestination.Search)
        val search = navigation.ownerFor(TvPrimaryDestination.Search, TvDestination.Search)
        val searchViewModel = createViewModel(search)
        searchViewModel.value = "signed-in"

        session.sessionState.value = testTvSession(userId = "user-2", username = "other")
        navigation.uiState.awaitTvState {
            it.selected == TvPrimaryDestination.Home &&
                it.backStack == listOf(TvDestination.Home)
        }

        assertTrue(searchViewModel.cleared)
        val newOwner = navigation.ownerFor(TvPrimaryDestination.Search, TvDestination.Search)
        assertNotSame(search, newOwner)
        val newViewModel = createViewModel(newOwner)
        assertNotSame(searchViewModel.savedStateHandle, newViewModel.savedStateHandle)
        assertNull(newViewModel.value)
    }

    @Test
    fun `saved state provider roundtrip restores selected rail and destination state`() = runTest {
        val firstHandle = SavedStateHandle()
        val first = TvNavigationViewModel(FakeTvSessionGateway(), firstHandle)
        val search = TvDestination.Search
        val item = TvDestination.ItemDetail("item/1")
        first.selectTab(TvPrimaryDestination.Search)
        first.seedSearchDetail(item)

        val saved = restoreHandle(firstHandle.savedStateProvider().saveState())
        val restored = TvNavigationViewModel(FakeTvSessionGateway(), saved)

        assertEquals(TvPrimaryDestination.Search, restored.uiState.value.selected)
        assertEquals(listOf(search, item), restored.uiState.value.backStack)
        assertEquals(
            "search-state",
            createViewModel(restored.ownerFor(TvPrimaryDestination.Search, search)).value
        )
        assertEquals(
            "item-state",
            createViewModel(restored.ownerFor(TvPrimaryDestination.Search, item)).value
        )
    }

    @Test
    fun `popped pending destination state is dropped before composition`() = runTest {
        val firstHandle = SavedStateHandle()
        val first = TvNavigationViewModel(FakeTvSessionGateway(), firstHandle)
        val search = TvDestination.Search
        val item = TvDestination.ItemDetail("item/1")
        first.navigate(search)
        first.seedSearchDetail(item)

        val restoredHandle = restoreHandle(firstHandle.savedStateProvider().saveState())
        val restored = TvNavigationViewModel(FakeTvSessionGateway(), restoredHandle)
        assertTrue(restored.back())
        val activeState = restored.uiState.value
        assertEquals(search, activeState.current)
        restored.retainDestinations(activeState.allDestinationKeys)

        val afterPopHandle = restoreHandle(restoredHandle.savedStateProvider().saveState())
        val afterPop = TvNavigationViewModel(FakeTvSessionGateway(), afterPopHandle)
        assertEquals(TvPrimaryDestination.Search, afterPop.uiState.value.selected)
        assertEquals(listOf(search), afterPop.uiState.value.backStack)
        assertEquals(
            "search-state",
            createViewModel(afterPop.ownerFor(TvPrimaryDestination.Search, search)).value
        )
        assertNull(createViewModel(afterPop.ownerFor(TvPrimaryDestination.Search, item)).value)
    }

    @Test
    fun `account reset after restoration clears pending destination state`() = runTest {
        val firstHandle = SavedStateHandle()
        val first = TvNavigationViewModel(FakeTvSessionGateway(), firstHandle)
        val search = TvDestination.Search
        first.navigate(search)
        createViewModel(first.ownerFor(TvPrimaryDestination.Search, search)).value = "search-state"

        val restoredHandle = restoreHandle(firstHandle.savedStateProvider().saveState())
        val session = FakeTvSessionGateway()
        val restored = TvNavigationViewModel(session, restoredHandle)
        session.sessionState.value = testTvSession(userId = "user-2", username = "other")
        restored.uiState.awaitTvState { it.backStack == listOf(TvDestination.Home) }

        val afterResetHandle = restoreHandle(restoredHandle.savedStateProvider().saveState())
        val afterReset = TvNavigationViewModel(FakeTvSessionGateway(), afterResetHandle)
        assertEquals(1L, afterReset.uiState.value.sessionEpoch)
        assertEquals(listOf(TvDestination.Home), afterReset.uiState.value.backStack)
        assertNull(createViewModel(afterReset.ownerFor(TvPrimaryDestination.Search, search)).value)
    }

    @Test
    fun `legacy saved state migrates into owning rail stacks immediately`() {
        runTest {
            val legacy = SavedStateHandle()
            legacy[LEGACY_BACK_STACK_KEY] = arrayListOf(
                "home",
                "browse",
                "item|item-1",
                "playback|item-1|Arrival"
            )
            val migrated = TvNavigationViewModel(FakeTvSessionGateway(), legacy)
            val state = migrated.uiState.value
            assertEquals(TvPrimaryDestination.Library, state.selected)
            assertEquals(
                listOf(
                    TvDestination.Browse,
                    TvDestination.ItemDetail("item-1"),
                    TvDestination.Playback("item-1", "Arrival")
                ),
                state.backStack
            )
            assertEquals(listOf(TvDestination.Home), state.stackFor(TvPrimaryDestination.Home))
            assertNull(legacy.get<ArrayList<String>>(LEGACY_BACK_STACK_KEY))

            val restored = TvNavigationViewModel(
                FakeTvSessionGateway(),
                restoreHandle(legacy.savedStateProvider().saveState())
            )
            assertEquals(TvPrimaryDestination.Library, restored.uiState.value.selected)
            assertEquals(state.backStack, restored.uiState.value.backStack)
        }
    }

    @Test
    fun `legacy search stack restores nested routes on the search rail stack`() = runTest {
        val legacy = SavedStateHandle()
        legacy[LEGACY_BACK_STACK_KEY] = arrayListOf(
            "home",
            "search",
            "season|season-1",
            "show|show-1"
        )
        val migrated = TvNavigationViewModel(FakeTvSessionGateway(), legacy)
        val state = migrated.uiState.value
        assertEquals(TvPrimaryDestination.Search, state.selected)
        assertEquals(
            listOf(
                TvDestination.Search,
                TvDestination.SeasonDetail("season-1"),
                TvDestination.ShowDetail("show-1")
            ),
            state.backStack
        )
    }

    @Test
    fun `rail keeps home selected for home detail while playback hides the rail`() = runTest {
        val navigation = TvNavigationViewModel(FakeTvSessionGateway(), SavedStateHandle())
        navigation.navigate(TvDestination.ItemDetail("item-1"))
        assertEquals(TvPrimaryDestination.Home, navigation.uiState.value.selected)
        assertTrue(navigation.uiState.value.showRail)
        navigation.navigate(TvDestination.Playback("item-1", "Arrival"))
        assertEquals(TvPrimaryDestination.Home, navigation.uiState.value.selected)
        assertEquals(false, navigation.uiState.value.showRail)
        navigation.back()
        assertTrue(navigation.uiState.value.showRail)
        assertEquals(TvDestination.ItemDetail("item-1"), navigation.uiState.value.current)
    }

    private fun TvNavigationViewModel.seedSearchDetail(item: TvDestination.ItemDetail) {
        navigate(item)
        val tab = TvPrimaryDestination.Search
        createViewModel(ownerFor(tab, TvDestination.Search)).value = "search-state"
        createViewModel(ownerFor(tab, item)).value = "item-state"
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
        const val LEGACY_BACK_STACK_KEY = "tv_back_stack"
        val factory: ViewModelProvider.Factory = DestinationViewModelFactory()
    }
}
