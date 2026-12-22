package blue.mariner.mariner.preferences

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.playback.PlaybackPreferences
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.awaitState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PreferencesViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private class FakeStore : PreferencesStore {
        val stateFlow = MutableStateFlow(PreferencesState())
        override val state: StateFlow<PreferencesState> = stateFlow
        override val playbackPreferences: StateFlow<PlaybackPreferences> =
            MutableStateFlow(PlaybackPreferences())
        var ensureCalls = 0
        var refreshCalls = 0
        val submitted = mutableListOf<Pair<String, JsonElement>>()
        val resetKeys = mutableListOf<String>()

        override fun onForeground() = Unit
        override fun onBackground() = Unit
        override fun ensureLoaded() {
            ensureCalls += 1
        }
        override fun refresh() {
            refreshCalls += 1
        }
        override fun submit(key: String, value: JsonElement) {
            submitted += key to value
        }
        override fun reset(key: String) {
            resetKeys += key
        }
    }

    @Test
    fun `maps store states forwards intents and re-maps on locale change`() = runTest {
        val store = FakeStore()
        val viewModel = PreferencesViewModel(store, PreferencesUiMapper(context))
        viewModel.onVisible()
        assertEquals(1, store.ensureCalls)

        store.stateFlow.value = fullPreferencesState()
        val populated = viewModel.uiState.awaitState { it.hasPreferences }
        assertTrue(populated.sections.isNotEmpty())

        viewModel.retry()
        assertEquals(1, store.refreshCalls)
        viewModel.submitBoolean("playback.autoplay_next", false)
        viewModel.submitNumber("playback.default_volume", 45L)
        viewModel.submitString("interface.language", "ar")
        viewModel.submitString("interface.language", "")
        viewModel.reset("playback.on_finish")
        assertEquals(
            listOf(
                "playback.autoplay_next" to JsonPrimitive(false),
                "playback.default_volume" to JsonPrimitive(45L),
                "interface.language" to JsonPrimitive("ar")
            ),
            store.submitted
        )
        assertEquals(listOf("interface.language", "playback.on_finish"), store.resetKeys)

        store.stateFlow.value = PreferencesState(loaded = true, error = "stale")
        viewModel.onLocaleChanged()
        assertEquals("stale", viewModel.uiState.value.error)
    }
}
