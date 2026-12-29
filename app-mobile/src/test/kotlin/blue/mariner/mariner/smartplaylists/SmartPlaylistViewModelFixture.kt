package blue.mariner.mariner.smartplaylists

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.DiscoveryBreadthSessionFixture
import blue.mariner.mariner.discovery.DiscoveryContentMapper
import blue.mariner.mariner.discovery.FakeDiscoveryBreadthGateway
import blue.mariner.mariner.discovery.GenreLabels
import blue.mariner.mariner.error.MarinerErrorMessages
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.After
import org.junit.Rule

internal abstract class SmartPlaylistViewModelFixture<V : ViewModel>(
    dispatcher: TestDispatcher = UnconfinedTestDispatcher()
) {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(dispatcher)

    protected val context: Context = ApplicationProvider.getApplicationContext()
    protected val gateway = FakeDiscoveryBreadthGateway()
    protected val session = DiscoveryBreadthSessionFixture()
    protected val errors = MarinerErrorMessages(context)
    protected val mapper = playlistMapper(context)
    protected val signal = SmartPlaylistChangeSignal()

    private val model = lazy { createViewModel() }
    protected val viewModel by model

    protected abstract fun createViewModel(): V

    @After
    fun cancelRequests() {
        if (model.isInitialized()) viewModel.viewModelScope.cancel()
    }
}

internal fun playlistMapper(context: Context) = SmartPlaylistUiMapper(
    context,
    DiscoveryContentMapper(context),
    GenreLabels(context)
)
