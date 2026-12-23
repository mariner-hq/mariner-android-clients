package blue.mariner.mariner.navigation

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.PaginatedLibraryEntries
import blue.mariner.mariner.core.api.SearchResponse
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.BrowseState
import blue.mariner.mariner.discovery.BrowseViewModel
import blue.mariner.mariner.discovery.DiscoveryContentMapper
import blue.mariner.mariner.discovery.FakeDiscoveryGateway
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.SearchResultState
import blue.mariner.mariner.discovery.SearchViewModel
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.sampleMediaEntry
import blue.mariner.mariner.discovery.testSession
import blue.mariner.mariner.error.MarinerErrorMessages
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DiscoveryStateRetentionTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `tab destination owners retain Search and Browse state across tab switches`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.searchHandler = { query, _, _, _ ->
            SearchResponse(
                items = listOf(sampleMediaEntry(title = "For $query")),
                total = 1,
                offset = 0,
                limit = 20
            )
        }
        discovery.browseHandler = {
            PaginatedLibraryEntries(
                items = listOf(sampleMediaEntry(title = "Movie")),
                total = 1,
                offset = 0,
                limit = 24
            )
        }
        val session = FakeSessionGateway()
        val savedState = SavedStateHandle()
        val navigation = DiscoveryNavigationViewModel(session, savedState)
        val factory = TestViewModelFactory(context, discovery, session)

        navigation.selectTab(PrimaryDestination.Search)
        val searchOwner = navigation.ownerFor(
            PrimaryDestination.Search,
            DiscoveryDestination.Search
        )
        val searchViewModel = ViewModelProvider(searchOwner, factory)[SearchViewModel::class.java]
        searchViewModel.onQueryChange("arrival")
        searchViewModel.submit()
        val searchState = searchViewModel.uiState.awaitState {
            it.result is SearchResultState.Success
        }
        assertEquals("arrival", searchState.query)
        assertEquals(
            "For arrival",
            (searchState.result as SearchResultState.Success).items.single().title
        )

        val browse = DiscoveryDestination.Browse("lib-1", "Movies", "movie")
        navigation.navigate(browse)
        assertEquals(PrimaryDestination.Library, navigation.uiState.value.selected)
        val browseOwner = navigation.ownerFor(PrimaryDestination.Library, browse)
        val browseViewModel = ViewModelProvider(browseOwner, factory)[BrowseViewModel::class.java]
        browseViewModel.load("lib-1", "Movies", "movie")
        browseViewModel.uiState.awaitState { it.state is BrowseState.Loaded }

        navigation.selectTab(PrimaryDestination.Home)
        navigation.selectTab(PrimaryDestination.Search)
        navigation.selectTab(PrimaryDestination.Library)

        // Switching tabs keeps the same owners and view model instances.
        assertSame(
            searchOwner,
            navigation.ownerFor(PrimaryDestination.Search, DiscoveryDestination.Search)
        )
        assertSame(browseOwner, navigation.ownerFor(PrimaryDestination.Library, browse))
        val retainedSearch = ViewModelProvider(
            navigation.ownerFor(PrimaryDestination.Search, DiscoveryDestination.Search),
            factory
        )[SearchViewModel::class.java]
        val retainedBrowse = ViewModelProvider(
            navigation.ownerFor(PrimaryDestination.Library, browse),
            factory
        )[BrowseViewModel::class.java]
        assertSame(searchViewModel, retainedSearch)
        assertSame(browseViewModel, retainedBrowse)
        assertEquals("arrival", retainedSearch.uiState.value.query)
        assertEquals(
            "For arrival",
            (retainedSearch.uiState.value.result as SearchResultState.Success)
                .items.single().title
        )
        val browseContent = retainedBrowse.uiState.value.state as BrowseState.Loaded
        assertEquals(listOf("Movie"), browseContent.entries.map { it.title })

        // Process restoration keeps selected tab and every retained stack.
        val restored = DiscoveryNavigationViewModel(session, savedState)
        assertEquals(PrimaryDestination.Library, restored.uiState.value.selected)
        assertEquals(
            listOf(DiscoveryDestination.Library, browse),
            restored.uiState.value.backStack
        )
        assertEquals(
            listOf(DiscoveryDestination.Search),
            restored.uiState.value.stackFor(PrimaryDestination.Search)
        )
        assertTrue(restored.back())
        assertEquals(DiscoveryDestination.Library, restored.uiState.value.current)
        assertTrue(restored.back())
        assertEquals(PrimaryDestination.Home, restored.uiState.value.selected)
    }

    @Test
    fun `popping a destination releases its retained store only`() = runTest {
        val discovery = FakeDiscoveryGateway()
        val session = FakeSessionGateway()
        val navigation = DiscoveryNavigationViewModel(session, SavedStateHandle())
        val factory = TestViewModelFactory(context, discovery, session)

        navigation.selectTab(PrimaryDestination.Search)
        val searchOwner = navigation.ownerFor(
            PrimaryDestination.Search,
            DiscoveryDestination.Search
        )
        ViewModelProvider(searchOwner, factory)[SearchViewModel::class.java]
        val browse = DiscoveryDestination.Browse("lib-1", "Movies", "movie")
        navigation.navigate(browse)
        val browseOwner = navigation.ownerFor(PrimaryDestination.Library, browse)
        ViewModelProvider(browseOwner, factory)[BrowseViewModel::class.java]

        assertTrue(navigation.back())
        navigation.retainDestinations(navigation.uiState.value.allDestinationKeys)

        assertSame(
            searchOwner,
            navigation.ownerFor(PrimaryDestination.Search, DiscoveryDestination.Search)
        )
        val newBrowseOwner = navigation.ownerFor(PrimaryDestination.Library, browse)
        assertNotSame(browseOwner, newBrowseOwner)
    }

    @Test
    fun `sign out clears retained destination stores and saved state epoch advances`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.searchHandler = { _, _, _, _ ->
            SearchResponse(
                items = listOf(sampleMediaEntry()),
                total = 1,
                offset = 0,
                limit = 20
            )
        }
        val session = FakeSessionGateway()
        val navigation = DiscoveryNavigationViewModel(session, SavedStateHandle())
        val factory = TestViewModelFactory(context, discovery, session)
        navigation.selectTab(PrimaryDestination.Search)
        val oldOwner = navigation.ownerFor(PrimaryDestination.Search, DiscoveryDestination.Search)
        val oldSearch = ViewModelProvider(oldOwner, factory)[SearchViewModel::class.java]
        oldSearch.onQueryChange("arrival")
        oldSearch.submit()
        oldSearch.uiState.awaitState { it.result is SearchResultState.Success }
        val epochBefore = navigation.uiState.value.sessionEpoch

        session.sessionState.value = null
        val reset = navigation.uiState.awaitState {
            it.selected == PrimaryDestination.Home &&
                it.stackFor(PrimaryDestination.Search) == listOf(DiscoveryDestination.Search)
        }

        assertEquals(epochBefore + 1, reset.sessionEpoch)
        val newOwner = navigation.ownerFor(PrimaryDestination.Search, DiscoveryDestination.Search)
        assertNotSame(oldOwner, newOwner)
        val newSearch = ViewModelProvider(newOwner, factory)[SearchViewModel::class.java]
        assertEquals("", newSearch.uiState.value.query)
        assertEquals(SearchResultState.Idle, newSearch.uiState.value.result)
    }

    @Test
    fun `account switch clears retained destination stores in every tab`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.searchHandler = { _, _, _, _ ->
            SearchResponse(
                items = listOf(sampleMediaEntry()),
                total = 1,
                offset = 0,
                limit = 20
            )
        }
        val session = FakeSessionGateway()
        val navigation = DiscoveryNavigationViewModel(session, SavedStateHandle())
        val factory = TestViewModelFactory(context, discovery, session)
        navigation.selectTab(PrimaryDestination.Search)
        val oldOwner = navigation.ownerFor(PrimaryDestination.Search, DiscoveryDestination.Search)
        val oldSearch = ViewModelProvider(oldOwner, factory)[SearchViewModel::class.java]
        oldSearch.onQueryChange("arrival")
        oldSearch.submit()
        oldSearch.uiState.awaitState { it.result is SearchResultState.Success }

        session.sessionState.value = testSession(userId = "user-2", username = "other")
        navigation.uiState.awaitState {
            it.selected == PrimaryDestination.Home &&
                it.stackFor(PrimaryDestination.Search) == listOf(DiscoveryDestination.Search)
        }

        val newOwner = navigation.ownerFor(PrimaryDestination.Search, DiscoveryDestination.Search)
        assertNotSame(oldOwner, newOwner)
        val newSearch = ViewModelProvider(newOwner, factory)[SearchViewModel::class.java]
        assertEquals("", newSearch.uiState.value.query)
        assertEquals(SearchResultState.Idle, newSearch.uiState.value.result)
    }

    private class TestViewModelFactory(
        private val context: Context,
        private val discovery: FakeDiscoveryGateway,
        private val session: FakeSessionGateway
    ) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            val viewModel: ViewModel = when (modelClass) {
                SearchViewModel::class.java -> SearchViewModel(
                    discoveryGateway = discovery,
                    sessionGateway = session,
                    contentMapper = DiscoveryContentMapper(context),
                    errorMessages = MarinerErrorMessages(context),
                    context = context
                )
                BrowseViewModel::class.java -> BrowseViewModel(
                    discoveryGateway = discovery,
                    sessionGateway = session,
                    contentMapper = DiscoveryContentMapper(context),
                    errorMessages = MarinerErrorMessages(context),
                    context = context
                )
                else -> error("Unexpected view model ${modelClass.name}")
            }
            return modelClass.cast(viewModel) ?: error("Could not create ${modelClass.name}")
        }
    }
}
