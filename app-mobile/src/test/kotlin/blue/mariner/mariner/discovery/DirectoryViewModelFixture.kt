package blue.mariner.mariner.discovery

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.error.MarinerErrorMessages
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Rule

/** People and Genres share a session and gateway but use different wire paging rules. */
internal abstract class DirectoryViewModelFixture {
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
    private val models = mutableListOf<ViewModel>()

    protected fun <T : ViewModel> model(create: () -> T) = lazy { create().also(models::add) }

    @After
    fun cancelModels() {
        models.forEach { it.viewModelScope.cancel() }
    }
}

/** Simulates a response that arrives even after the caller cancelled the request. */
internal class DirectoryResponseGate {
    private val release = CompletableDeferred<Unit>()
    private val started = CompletableDeferred<Unit>()

    suspend fun pause() {
        started.complete(Unit)
        withContext(NonCancellable) { release.await() }
    }

    suspend fun awaitStart() = started.await()

    fun resume() = release.complete(Unit)
}
