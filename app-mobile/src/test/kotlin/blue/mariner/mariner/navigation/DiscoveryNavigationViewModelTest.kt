package blue.mariner.mariner.navigation

import androidx.lifecycle.SavedStateHandle
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.DiscoveryBreadthSessionFixture
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.testSession
import blue.mariner.mariner.session.SessionGateway
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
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
    fun `watched changes reach retained seasons once without replacing their stacks`() {
        val navigation = DiscoveryNavigationViewModel(FakeSessionGateway(), SavedStateHandle())
        val season = DiscoveryDestination.SeasonDetail("season")
        navigation.navigate(season)
        val original = navigation.uiState.value
        navigation.selectTab(PrimaryDestination.Search)
        navigation.navigate(season)
        navigation.navigate(DiscoveryDestination.ItemDetail("episode"))
        navigation.progressChanged("episode")
        navigation.progressChanged("episode")
        navigation.back()
        assertEquals(setOf("episode"), navigation.takePlayedEpisodes(navigation.uiState.value))
        navigation.selectTab(PrimaryDestination.Home)
        assertEquals(original.backStack, navigation.uiState.value.backStack)
        assertEquals(setOf("episode"), navigation.takePlayedEpisodes(navigation.uiState.value))
        assertTrue(navigation.takePlayedEpisodes(navigation.uiState.value).isEmpty())
    }

    @Test
    fun `credit person restores on original tab and Back returns to the same entry`() {
        val person = DiscoveryDestination.PersonDetail("12345678-1234-1234-1234-123456789abc", "Jo")
        val tabs = listOf(
            PrimaryDestination.Home,
            PrimaryDestination.Search,
            PrimaryDestination.Library
        )
        for (tab in tabs) {
            val handle = SavedStateHandle()
            val navigation = DiscoveryNavigationViewModel(FakeSessionGateway(), handle)
            if (tab != PrimaryDestination.Home) navigation.selectTab(tab)
            navigation.navigate(DiscoveryDestination.ShowDetail("series"))
            navigation.navigate(DiscoveryDestination.SeasonDetail("season"))
            navigation.navigate(DiscoveryDestination.ItemDetail("episode"))
            val origin = navigation.uiState.value
            navigation.openCredit(person.personId, person.name)
            val restored = DiscoveryNavigationViewModel(FakeSessionGateway(), handle)
            assertEquals(tab, restored.uiState.value.selected)
            assertEquals(origin.backStack + person, restored.uiState.value.backStack)
            assertTrue(restored.back())
            assertEquals(origin, restored.uiState.value)
        }
    }

    @Test
    fun `navigation rejects an old action before the login collector runs`() {
        val source = DiscoveryBreadthSessionFixture()
        val gateway = object : SessionGateway by source {
            override val signOutFence = MutableStateFlow(source.currentSignOutFence())
        }
        val navigation = DiscoveryNavigationViewModel(gateway, SavedStateHandle())
        navigation.selectTab(PrimaryDestination.Search)
        source.relogin()
        navigation.navigate(DiscoveryDestination.ItemDetail("old"))
        assertEquals(DiscoveryNavigationState(sessionEpoch = 1), navigation.uiState.value)
        gateway.signOutFence.value = source.currentSignOutFence()
        navigation.selectTab(PrimaryDestination.Library)
        assertEquals(1L, navigation.uiState.value.sessionEpoch)
        assertEquals(PrimaryDestination.Library, navigation.uiState.value.selected)
    }

    @Test
    fun `switching and editing other tabs keeps the encoded Home stack`() {
        val handle = SavedStateHandle()
        val navigation = DiscoveryNavigationViewModel(FakeSessionGateway(), handle)
        navigation.navigate(DiscoveryDestination.ItemDetail("item"))
        val home = checkNotNull(handle.get<ArrayList<String>>("discovery_tab_stack_tab-home"))
        navigation.selectTab(PrimaryDestination.Search)
        navigation.navigate(DiscoveryDestination.ItemDetail("other"))
        assertSame(home, handle.get<ArrayList<String>>("discovery_tab_stack_tab-home"))
        val restored = DiscoveryNavigationViewModel(FakeSessionGateway(), handle)
        assertEquals(navigation.uiState.value.tabStacks, restored.uiState.value.tabStacks)
        assertEquals(PrimaryDestination.Search, restored.uiState.value.selected)
    }

    @Test
    fun `search and library restore independent directory paths and back history`() {
        val paths = listOf(
            DiscoveryDestination.Genres to DiscoveryDestination.GenreDetail("g/1", "Drama"),
            DiscoveryDestination.People to DiscoveryDestination.PersonDetail("p/1", "أحمد"),
            DiscoveryDestination.Collections to
                DiscoveryDestination.CollectionDetail("c/1", "Family | Films")
        )
        paths.forEach { (directory, detail) ->
            val handle = SavedStateHandle()
            val navigation = DiscoveryNavigationViewModel(FakeSessionGateway(), handle)
            navigation.navigate(directory)
            navigation.openDirectoryDetail(detail)
            val library = listOf(DiscoveryDestination.Library, directory, detail)
            assertEquals(library, navigation.uiState.value.backStack)
            navigation.openInTab(PrimaryDestination.Search, directory)
            navigation.openDirectoryDetail(detail)
            val search = listOf(DiscoveryDestination.Search, directory, detail)
            assertEquals(search, navigation.uiState.value.backStack)

            val restored = DiscoveryNavigationViewModel(FakeSessionGateway(), handle)
            assertEquals(PrimaryDestination.Search, restored.uiState.value.selected)
            assertEquals(search, restored.uiState.value.backStack)
            assertTrue(restored.back())
            assertEquals(directory, restored.uiState.value.current)
            assertTrue(restored.back())
            assertEquals(DiscoveryDestination.Search, restored.uiState.value.current)
            restored.selectTab(PrimaryDestination.Library)
            assertEquals(library, restored.uiState.value.backStack)
            assertTrue(restored.back())
            assertEquals(directory, restored.uiState.value.current)
            assertTrue(restored.back())
            assertEquals(DiscoveryDestination.Library, restored.uiState.value.current)
        }
    }

    @Test
    fun `starts at Home with five primary roots and navigates on the owning tab`() = runTest {
        val viewModel = DiscoveryNavigationViewModel(FakeSessionGateway(), SavedStateHandle())
        val initial = viewModel.uiState.value
        assertEquals(PrimaryDestination.Home, initial.selected)
        assertEquals(DiscoveryDestination.Home, initial.current)
        assertFalse(initial.canGoBack)
        assertEquals(
            PrimaryDestination.entries,
            initial.tabStacks.keys.sortedBy { it.ordinal }
        )
        PrimaryDestination.entries.forEach { tab ->
            assertEquals(listOf(tab.root), initial.stackFor(tab))
        }

        viewModel.navigate(DiscoveryDestination.ItemDetail("item-1"))
        assertEquals(
            listOf(DiscoveryDestination.Home, DiscoveryDestination.ItemDetail("item-1")),
            viewModel.uiState.value.backStack
        )

        val library = DiscoveryDestination.Browse("lib-1", "Movies", "movie")
        viewModel.navigate(library)
        assertEquals(PrimaryDestination.Library, viewModel.uiState.value.selected)
        assertEquals(
            listOf(DiscoveryDestination.Library, library),
            viewModel.uiState.value.backStack
        )
        assertEquals(
            listOf(DiscoveryDestination.Home, DiscoveryDestination.ItemDetail("item-1")),
            viewModel.uiState.value.stackFor(PrimaryDestination.Home)
        )

        assertTrue(viewModel.back())
        assertEquals(DiscoveryDestination.Library, viewModel.uiState.value.current)
        assertTrue(viewModel.back())
        assertEquals(PrimaryDestination.Home, viewModel.uiState.value.selected)
        assertEquals(DiscoveryDestination.ItemDetail("item-1"), viewModel.uiState.value.current)
        assertTrue(viewModel.back())
        assertEquals(DiscoveryDestination.Home, viewModel.uiState.value.current)
        assertFalse(viewModel.back())
    }

    @Test
    fun `switching tabs retains each stack and reselecting active pops to root`() = runTest {
        val viewModel = DiscoveryNavigationViewModel(FakeSessionGateway(), SavedStateHandle())
        viewModel.navigate(DiscoveryDestination.ItemDetail("home-detail"))
        viewModel.selectTab(PrimaryDestination.Search)
        viewModel.navigate(DiscoveryDestination.ItemDetail("search-detail"))
        assertEquals(
            listOf(DiscoveryDestination.Search, DiscoveryDestination.ItemDetail("search-detail")),
            viewModel.uiState.value.backStack
        )

        viewModel.selectTab(PrimaryDestination.Home)
        assertEquals(
            DiscoveryDestination.ItemDetail("home-detail"),
            viewModel.uiState.value.current
        )
        viewModel.selectTab(PrimaryDestination.Search)
        assertEquals(
            DiscoveryDestination.ItemDetail("search-detail"),
            viewModel.uiState.value.current
        )

        val before = viewModel.uiState.value.reselectTokenFor(PrimaryDestination.Search)
        viewModel.selectTab(PrimaryDestination.Search)
        assertEquals(listOf(DiscoveryDestination.Search), viewModel.uiState.value.backStack)
        assertEquals(
            before + 1,
            viewModel.uiState.value.reselectTokenFor(PrimaryDestination.Search)
        )

        // Reselecting a root tab with no stack still signals a scroll-to-top.
        viewModel.selectTab(PrimaryDestination.Home)
        viewModel.selectTab(PrimaryDestination.Home)
        assertEquals(listOf(DiscoveryDestination.Home), viewModel.uiState.value.backStack)
        assertEquals(1L, viewModel.uiState.value.reselectTokenFor(PrimaryDestination.Home))
    }

    @Test
    fun `primary roots select tabs without duplicating a destination`() = runTest {
        val viewModel = DiscoveryNavigationViewModel(FakeSessionGateway(), SavedStateHandle())
        viewModel.selectTab(PrimaryDestination.Search)
        viewModel.navigate(DiscoveryDestination.Search)
        assertEquals(listOf(DiscoveryDestination.Search), viewModel.uiState.value.backStack)
        viewModel.navigate(DiscoveryDestination.ItemDetail("item-1"))
        viewModel.navigate(DiscoveryDestination.ItemDetail("item-1"))
        assertEquals(2, viewModel.uiState.value.backStack.size)
    }

    @Test
    fun `library entry opens Browse on the Library tab and back returns to hub`() = runTest {
        val viewModel = DiscoveryNavigationViewModel(FakeSessionGateway(), SavedStateHandle())
        val browse = DiscoveryDestination.Browse("lib 1/ä", "My | Library", "tv")
        viewModel.openInTab(PrimaryDestination.Library, browse)
        assertEquals(PrimaryDestination.Library, viewModel.uiState.value.selected)
        assertEquals(
            listOf(DiscoveryDestination.Library, browse),
            viewModel.uiState.value.backStack
        )
        assertTrue(viewModel.back())
        assertEquals(DiscoveryDestination.Library, viewModel.uiState.value.current)
        assertTrue(viewModel.back())
        assertEquals(PrimaryDestination.Home, viewModel.uiState.value.selected)
    }

    @Test
    fun `persists selected tab and every stack through saved state`() = runTest {
        val savedState = SavedStateHandle()
        val first = DiscoveryNavigationViewModel(FakeSessionGateway(), savedState)
        val browse = DiscoveryDestination.Browse("lib 1/ä", "My | Library", "tv")
        val item = DiscoveryDestination.ItemDetail("item?1")
        first.navigate(item)
        first.openInTab(PrimaryDestination.Library, browse)
        first.selectTab(PrimaryDestination.Account)
        first.navigate(DiscoveryDestination.Preferences)

        val restored = DiscoveryNavigationViewModel(FakeSessionGateway(), savedState)
        assertEquals(PrimaryDestination.Account, restored.uiState.value.selected)
        assertEquals(
            listOf(DiscoveryDestination.Account, DiscoveryDestination.Preferences),
            restored.uiState.value.backStack
        )
        assertEquals(
            listOf(DiscoveryDestination.Home, item),
            restored.uiState.value.stackFor(PrimaryDestination.Home)
        )
        assertEquals(
            listOf(DiscoveryDestination.Library, browse),
            restored.uiState.value.stackFor(PrimaryDestination.Library)
        )
        assertEquals(
            listOf(DiscoveryDestination.Search),
            restored.uiState.value.stackFor(PrimaryDestination.Search)
        )
    }

    @Test
    fun `migrates legacy single stack saved state into owning tabs`() = runTest {
        val legacy = SavedStateHandle()
        val browse = DiscoveryDestination.Browse("lib 1", "Movies", "tv")
        legacy["discovery_back_stack"] = arrayListOf(
            DiscoveryDestinationCodec.encode(DiscoveryDestination.Home),
            DiscoveryDestinationCodec.encode(DiscoveryDestination.ItemDetail("item?1")),
            DiscoveryDestinationCodec.encode(browse),
            DiscoveryDestinationCodec.encode(DiscoveryDestination.Parties)
        )
        val restored = DiscoveryNavigationViewModel(FakeSessionGateway(), legacy)
        val state = restored.uiState.value
        assertEquals(PrimaryDestination.Library, state.selected)
        assertEquals(
            listOf(DiscoveryDestination.Home, DiscoveryDestination.ItemDetail("item?1")),
            state.stackFor(PrimaryDestination.Home)
        )
        assertEquals(
            listOf(DiscoveryDestination.Library, browse, DiscoveryDestination.Parties),
            state.stackFor(PrimaryDestination.Library)
        )
    }

    @Test
    fun `legacy migration persists tab stacks before the next recreation`() = runTest {
        val legacy = SavedStateHandle()
        val item = DiscoveryDestination.ItemDetail("item?1")
        val browse = DiscoveryDestination.Browse("lib 1", "Movies", "tv")
        legacy["discovery_back_stack"] = arrayListOf(
            DiscoveryDestinationCodec.encode(DiscoveryDestination.Home),
            DiscoveryDestinationCodec.encode(item),
            DiscoveryDestinationCodec.encode(browse),
            DiscoveryDestinationCodec.encode(DiscoveryDestination.Parties)
        )
        val migrated = DiscoveryNavigationViewModel(FakeSessionGateway(), legacy)
        assertEquals(PrimaryDestination.Library, migrated.uiState.value.selected)
        assertFalse(legacy.contains("discovery_back_stack"))

        val immediateSave = legacy.savedStateProvider().saveState()
        assertFalse(immediateSave.containsKey("discovery_back_stack"))
        val recreated = DiscoveryNavigationViewModel(
            FakeSessionGateway(),
            SavedStateHandle.createHandle(immediateSave, null)
        )
        val state = recreated.uiState.value
        assertEquals(PrimaryDestination.Library, state.selected)
        assertEquals(
            listOf(DiscoveryDestination.Home, item),
            state.stackFor(PrimaryDestination.Home)
        )
        assertEquals(
            listOf(DiscoveryDestination.Library, browse, DiscoveryDestination.Parties),
            state.stackFor(PrimaryDestination.Library)
        )
    }

    @Test
    fun `destination scope keys distinguish the same route in different tabs`() = runTest {
        val navigation = DiscoveryNavigationViewModel(FakeSessionGateway(), SavedStateHandle())
        val item = DiscoveryDestination.ItemDetail("shared")
        navigation.navigate(item)
        navigation.selectTab(PrimaryDestination.Search)
        navigation.navigate(item)

        val homeKey = PrimaryDestination.Home.scopeKeyFor(item)
        val searchKey = PrimaryDestination.Search.scopeKeyFor(item)
        assertTrue(homeKey != searchKey)
        val state = navigation.uiState.value
        assertTrue(homeKey in state.allDestinationKeys)
        assertTrue(searchKey in state.allDestinationKeys)
        assertEquals(PrimaryDestination.entries.size + 2, state.allDestinationKeys.size)
        assertEquals(searchKey, state.currentScopeKey)
    }

    @Test
    fun `resets every tab to its root on sign out`() = runTest {
        val session = FakeSessionGateway()
        val viewModel = DiscoveryNavigationViewModel(session, SavedStateHandle())
        viewModel.navigate(DiscoveryDestination.Browse("lib-1", "Movies", "movie"))
        viewModel.selectTab(PrimaryDestination.Account)
        viewModel.navigate(DiscoveryDestination.Preferences)

        session.sessionState.value = null

        val reset = viewModel.uiState.awaitState {
            it.selected == PrimaryDestination.Home &&
                it.allDestinationKeys == PrimaryDestination.entries
                    .mapTo(mutableSetOf()) { tab -> tab.scopeKeyFor(tab.root) }
        }
        assertEquals(DiscoveryDestination.Home, reset.current)
    }

    @Test
    fun `resets every tab on account change but not on display name refresh`() = runTest {
        val session = FakeSessionGateway()
        val viewModel = DiscoveryNavigationViewModel(session, SavedStateHandle())
        viewModel.selectTab(PrimaryDestination.Search)
        viewModel.navigate(DiscoveryDestination.ItemDetail("item-1"))

        session.sessionState.value = testSession(displayName = "Renamed")
        assertEquals(PrimaryDestination.Search, viewModel.uiState.value.selected)
        assertEquals(DiscoveryDestination.ItemDetail("item-1"), viewModel.uiState.value.current)

        session.sessionState.value = testSession(userId = "user-2", username = "other")
        val reset = viewModel.uiState.awaitState {
            it.selected == PrimaryDestination.Home &&
                it.stackFor(PrimaryDestination.Search) == listOf(DiscoveryDestination.Search)
        }
        assertEquals(DiscoveryDestination.Home, reset.current)
    }

    @Test
    fun `destination keys distinguish routes including Library`() {
        assertTrue(DiscoveryDestination.Home.key.isNotBlank())
        assertEquals("library", DiscoveryDestination.Library.key)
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
