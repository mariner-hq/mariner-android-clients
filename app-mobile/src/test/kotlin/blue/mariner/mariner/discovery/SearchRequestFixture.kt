package blue.mariner.mariner.discovery

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.LibraryEntry
import blue.mariner.mariner.core.api.Person
import blue.mariner.mariner.core.api.SearchResponse
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.session.SessionGateway
import kotlinx.coroutines.CompletableDeferred
import org.junit.Rule

internal abstract class SearchRequestFixture {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    protected val context: Context = ApplicationProvider.getApplicationContext()
    protected val discovery = FakeDiscoveryGateway()
    protected val session = FakeSessionGateway()
    protected val viewModel by lazy { createViewModel(discovery, session) }

    protected fun createViewModel(
        discovery: FakeDiscoveryGateway,
        session: SessionGateway = FakeSessionGateway()
    ): SearchViewModel = SearchViewModel(
        discoveryGateway = discovery,
        sessionGateway = session,
        contentMapper = DiscoveryContentMapper(context),
        errorMessages = MarinerErrorMessages(context),
        context = context
    )

    protected fun submit(query: String) {
        viewModel.onQueryChange(query)
        viewModel.submit()
    }
}

internal class SearchRequestGate {
    private val started = CompletableDeferred<Unit>()
    private val release = CompletableDeferred<Unit>()

    suspend fun pause() {
        started.complete(Unit)
        release.await()
    }

    suspend fun awaitStart() = started.await()

    fun resume() = release.complete(Unit)
}

internal fun searchPage(
    items: List<LibraryEntry> = emptyList(),
    people: List<Person> = emptyList(),
    suggestion: String? = null,
    total: Long = items.size.toLong(),
    offset: Long = 0
): SearchResponse = SearchResponse(
    items = items,
    people = people,
    suggestion = suggestion,
    total = total,
    offset = offset,
    limit = 20
)
