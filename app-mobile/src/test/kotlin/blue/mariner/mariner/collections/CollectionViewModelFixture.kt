package blue.mariner.mariner.collections

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.LibraryEntry
import blue.mariner.mariner.core.api.PaginatedLibraryEntries
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.DiscoveryBreadthMapper
import blue.mariner.mariner.discovery.DiscoveryBreadthSessionFixture
import blue.mariner.mariner.discovery.DiscoveryContentMapper
import blue.mariner.mariner.discovery.FakeDiscoveryBreadthGateway
import blue.mariner.mariner.discovery.GenreLabels
import blue.mariner.mariner.discovery.sampleCollection
import blue.mariner.mariner.discovery.sampleMediaEntry
import blue.mariner.mariner.error.MarinerErrorMessages
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Rule

internal abstract class CollectionViewModelFixture<V : ViewModel> {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    protected val context: Context = ApplicationProvider.getApplicationContext()
    protected val gateway = FakeDiscoveryBreadthGateway()
    protected val session = DiscoveryBreadthSessionFixture()
    protected val errors = MarinerErrorMessages(context)
    protected val mapper = DiscoveryBreadthMapper(
        context,
        DiscoveryContentMapper(context),
        GenreLabels(context)
    )

    private val model = lazy { createViewModel() }
    protected val viewModel by model

    protected abstract fun createViewModel(): V

    @After
    fun cancelRequests() {
        if (model.isInitialized()) viewModel.viewModelScope.cancel()
    }
}

internal fun collectionPage(vararg ids: String) = PaginatedLibraryEntries(
    items = ids.map { sampleMediaEntry(id = it) },
    total = ids.size.toLong(),
    offset = 0,
    limit = 0
)

internal abstract class CollectionDetailFixture :
    CollectionViewModelFixture<CollectionDetailViewModel>() {
    override fun createViewModel() = CollectionDetailViewModel(
        breadthGateway = gateway,
        sessionGateway = session,
        mapper = mapper,
        errorMessages = errors,
        context = context
    )

    protected fun serveCollection(entries: MutableList<LibraryEntry>) {
        gateway.collectionHandler = { id ->
            sampleCollection(id = id, name = "Weekend", itemCount = entries.size.toLong())
        }
        gateway.collectionItemsHandler = { _, offset, limit ->
            val start = offset ?: 0L
            val size = limit ?: 20L
            PaginatedLibraryEntries(
                items = entries.drop(start.toInt()).take(size.toInt()),
                total = entries.size.toLong(),
                offset = start,
                limit = size
            )
        }
        gateway.removeCollectionItemHandler = { _, itemId ->
            entries.removeAll { it.item?.id == itemId || it.show?.id == itemId }
        }
    }
}
