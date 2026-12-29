package blue.mariner.mariner.tv

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.MarinerTheme
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TvRootLifecycleTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `theme follows started intervals once including removal while stopped`() {
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this)
        }
        val gateway = FakeTvSessionGateway(null).apply { restoreHandler = { awaitCancellation() } }
        val theme = FakeTvThemeStore()
        val model = TvAppViewModel(gateway, ApplicationProvider.getApplicationContext(), theme)
        val visible = mutableStateOf(true)
        rule.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.STARTED }
        rule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                MarinerTheme { if (visible.value) TvRoot(model) }
            }
        }
        rule.waitForIdle()
        assertEquals(1, theme.foregroundCalls)
        rule.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.CREATED }
        assertEquals(1, theme.backgroundCalls)
        rule.runOnIdle { visible.value = false }
        rule.waitForIdle()
        assertEquals(1, theme.backgroundCalls)
        rule.runOnIdle { visible.value = true }
        rule.waitForIdle()
        assertEquals(1, theme.foregroundCalls)
        rule.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.STARTED }
        assertEquals(2, theme.foregroundCalls)
        rule.runOnIdle { visible.value = false }
        rule.waitForIdle()
        assertEquals(2, theme.backgroundCalls)
        model.viewModelScope.cancel()
    }
}
