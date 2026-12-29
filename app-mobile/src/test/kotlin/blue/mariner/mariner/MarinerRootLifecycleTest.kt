package blue.mariner.mariner

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.account.FakeAccountGateway
import blue.mariner.mariner.account.FakeThemeStore
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.offline.LocalPlaybackAccess
import blue.mariner.mariner.offline.OfflineFakeSessionGateway
import blue.mariner.mariner.offline.RecordingOfflineHooks
import blue.mariner.mariner.offline.SessionLifecycleCoordinator
import blue.mariner.mariner.offline.offlineTestSession
import blue.mariner.mariner.onboarding.OnboardingShellViewModel
import blue.mariner.mariner.preferences.PreferencesRepository
import blue.mariner.mariner.preferences.PreferencesShellViewModel
import blue.mariner.mariner.preferences.PreferencesStore
import blue.mariner.mariner.realtime.ViewerInvalidationBus
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MarinerRootLifecycleTest {
    @get:Rule
    val rule = createComposeRule()

    private val owner = object : LifecycleOwner {
        override val lifecycle = LifecycleRegistry(this)
    }
    private val visible = mutableStateOf(true)
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val session = OfflineFakeSessionGateway(offlineTestSession())
    private val hooks = RecordingOfflineHooks()
    private val model = AppViewModel(
        session,
        context,
        SessionLifecycleCoordinator(session, hooks, LocalPlaybackAccess())
    )
    private val account = FakeAccountGateway()
    private val onboarding = OnboardingShellViewModel(session, account)
    private val theme = FakeThemeStore()
    private val repository = PreferencesRepository(
        FakeAccountGateway(),
        session,
        MarinerErrorMessages(context),
        ViewerInvalidationBus(),
        model.viewModelScope
    )
    private val store = object : PreferencesStore by repository {
        var starts = 0
        var stops = 0
        override fun onForeground() {
            starts++
            repository.onForeground()
        }

        override fun onBackground() {
            stops++
            repository.onBackground()
        }
    }
    private val preferences = PreferencesShellViewModel(store)

    @After
    fun tearDown() {
        model.viewModelScope.cancel()
        onboarding.viewModelScope.cancel()
        preferences.viewModelScope.cancel()
    }

    private fun render(initial: Lifecycle.State) {
        rule.runOnIdle { owner.lifecycle.currentState = initial }
        rule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                if (visible.value) MarinerRootLifecycle(model, onboarding, preferences, theme)
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun `a stopped root defers account work and maintenance until start`() {
        render(Lifecycle.State.CREATED)
        assertEquals(0, account.preferencesCalls)
        assertEquals(0, store.starts)
        assertEquals(0, theme.foregroundCalls)
        assertEquals(listOf("restore:user-1"), hooks.events)
        rule.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.STARTED }
        assertEquals(1, account.preferencesCalls)
        assertEquals(1, store.starts)
        assertEquals(1, theme.foregroundCalls)
        assertEquals(listOf("restore:user-1", "maintenance:user-1"), hooks.events)
    }

    @Test
    fun `removing a stopped root does not background the theme again`() {
        render(Lifecycle.State.STARTED)
        rule.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.CREATED }
        assertEquals(1, theme.backgroundCalls)
        rule.runOnIdle { visible.value = false }
        rule.waitForIdle()
        assertEquals(1, theme.backgroundCalls)
        assertEquals(1, store.stops)
    }

    @Test
    fun `already started root pairs each start with one stop or disposal`() {
        render(Lifecycle.State.STARTED)
        assertEquals(1, store.starts)
        rule.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.CREATED }
        rule.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.STARTED }
        rule.runOnIdle { visible.value = false }
        rule.waitForIdle()
        assertEquals(2, theme.foregroundCalls)
        assertEquals(2, theme.backgroundCalls)
        assertEquals(2, store.starts)
        assertEquals(2, store.stops)
        assertEquals(1, session.restoreCalls)
        assertEquals(
            listOf("restore:user-1", "maintenance:user-1", "maintenance:user-1"),
            hooks.events
        )
    }
}
