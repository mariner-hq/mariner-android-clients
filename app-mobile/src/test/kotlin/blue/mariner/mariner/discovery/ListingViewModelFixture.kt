@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package blue.mariner.mariner.discovery

import android.content.Context
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.PaginatedLibraryEntries
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.smartplaylists.SmartPlaylistRuleField
import blue.mariner.mariner.smartplaylists.SmartPlaylistRuleNode
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import org.junit.After
import org.junit.Rule

internal abstract class ListingViewModelFixture<V : DiscoveryListingViewModel<*>> {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    protected val context: Context = ApplicationProvider.getApplicationContext()
    protected val discovery = FakeDiscoveryGateway()
    protected val breadth = FakeDiscoveryBreadthGateway()
    protected val session = DiscoveryBreadthSessionFixture()
    protected val mapper = DiscoveryContentMapper(context)
    protected val errors = MarinerErrorMessages(context)
    private val model = lazy { createViewModel(discovery, breadth, session) }
    protected val viewModel by model

    protected abstract fun createViewModel(
        discovery: FakeDiscoveryGateway,
        breadth: FakeDiscoveryBreadthGateway,
        session: DiscoveryBreadthSessionFixture
    ): V

    @After
    fun cancelListing() {
        if (model.isInitialized()) viewModel.viewModelScope.cancel()
    }

    protected fun TestScope.addClause(field: SmartPlaylistRuleField): String {
        viewModel.addFilterClause(requireNotNull(viewModel.query.filter.sheetDraft).root.id)
        advanceUntilIdle()
        val root = requireNotNull(viewModel.query.filter.sheetDraft).root
        val id = (root.kind as SmartPlaylistRuleNode.Kind.Group).group.children.single().id
        viewModel.updateFilterField(id, field)
        return id
    }

    protected fun TestScope.applyTitle(text: String) {
        viewModel.onFilterTextChange(addClause(SmartPlaylistRuleField.Title), text)
        viewModel.applyFilter()
    }
}

internal abstract class BrowseViewModelFixture : ListingViewModelFixture<BrowseViewModel>() {
    override fun createViewModel(
        discovery: FakeDiscoveryGateway,
        breadth: FakeDiscoveryBreadthGateway,
        session: DiscoveryBreadthSessionFixture
    ) = BrowseViewModel(discovery, session, mapper, errors, context, breadth)

    protected fun loadMovies() = viewModel.load("lib-1", "Movies", "movie")

    protected fun serveMoviesByOffset() {
        discovery.browseHandler = { request ->
            when (request.offset) {
                0L -> firstPage
                2L -> secondPage
                else -> error("Unexpected offset ${request.offset}")
            }
        }
    }

    protected val firstPage = PaginatedLibraryEntries(
        items = listOf(
            sampleMediaEntry(id = "m1", title = "One"),
            sampleMediaEntry(id = "m2", title = "Two")
        ),
        total = 3,
        limit = 24
    )
    protected val secondPage = PaginatedLibraryEntries(
        items = listOf(sampleMediaEntry(id = "m3", title = "Three")),
        total = 3,
        offset = 2,
        limit = 24
    )
}

internal fun moviePage(offset: Int, title: String) = PaginatedLibraryEntries(
    items = (offset + 1..offset + 24).map { index ->
        sampleMediaEntry(id = "movie-$index", title = "$title $index")
    },
    total = 72,
    offset = offset.toLong(),
    limit = 24
)
