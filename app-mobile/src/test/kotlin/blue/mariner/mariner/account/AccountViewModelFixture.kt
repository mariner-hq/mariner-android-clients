package blue.mariner.mariner.account

import android.content.Context
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.realtime.ViewerInvalidationBus
import blue.mariner.mariner.session.SessionGateway
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule

internal class GenerationSession(delegate: SessionGateway) : SessionGateway by delegate {
    val generation = MutableStateFlow(1L)
    override val signOutFence = combine(session, generation) { active, id ->
        active?.let { SessionSignOutFence.from(it, id) }
    }

    override fun currentSignOutFence() =
        session.value?.let { SessionSignOutFence.from(it, generation.value) }
}

internal abstract class AccountViewModelFixture {
    private val dispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(dispatcher)

    protected val context: Context = ApplicationProvider.getApplicationContext()
    protected val gateway = FakeAccountGateway()
    protected val session = AccountFakeSessionGateway()
    private val sessions = GenerationSession(session)
    protected val generation = sessions.generation
    protected val invalidations = ViewerInvalidationBus()
    protected val viewModel by lazy {
        AccountViewModel(
            accountGateway = gateway,
            sessionGateway = sessions,
            mapper = AccountUiMapper(context),
            errorMessages = MarinerErrorMessages(context),
            invalidations = invalidations,
            context = context,
            themeStore = FakeThemeStore()
        )
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    protected fun settle(): AccountUiState {
        val state = viewModel.uiState
        dispatcher.scheduler.runCurrent()
        return state.value
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    protected fun advanceClock() {
        dispatcher.scheduler.advanceTimeBy(30_000L)
    }

    protected fun sessionsBeforeAndAfterRevoke() {
        val current = sampleSession(id = "current", isCurrent = true)
        gateway.sessionsHandler = {
            if (gateway.sessionsCalls == 1) {
                listOf(current, sampleSession(id = "other"))
            } else {
                listOf(current)
            }
        }
    }

    protected fun assertExpired() {
        assertEquals(AccountUiState(), settle())
        assertEquals(1, session.unauthorizedCalls)
        assertNull(session.session.value)
    }

    @After
    fun cancelAccountWork() {
        viewModel.viewModelScope.cancel()
    }
}
