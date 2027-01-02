package blue.mariner.mariner.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import blue.mariner.mariner.R
import blue.mariner.mariner.playback.MiniPlayer
import blue.mariner.mariner.playback.PlaybackScreen
import blue.mariner.mariner.playback.PlaybackScreenFixture
import blue.mariner.mariner.playback.PlaybackUiPhase
import blue.mariner.mariner.playback.PlaybackUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
internal class MiniPlayerTest : PlaybackScreenFixture() {
    private val player = DiscoveryDestination.Playback("one", "Arrival")
    private var playback by mutableStateOf(
        PlaybackUiState("one", player.title, PlaybackUiPhase.Ready, isPlaying = true)
    )
    private var state by mutableStateOf(DiscoveryNavigationState(minimized = player))
    private var restores = 0
    private val keyboard = object : InputModeManager {
        override val inputMode = InputMode.Keyboard

        override fun requestInputMode(inputMode: InputMode) = inputMode == InputMode.Keyboard
    }

    private fun showMini(rtl: Boolean = false): StateRestorationTester {
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            ShellTestTheme(rtl = rtl) {
                DiscoveryShell(
                    state = state,
                    onSelectTab = { state = state.copy(selected = it) },
                    miniPlayer = {
                        CompositionLocalProvider(LocalInputModeManager provides keyboard) {
                            MiniPlayer(
                                state = playback,
                                onTogglePlayPause = {
                                    playback = playback.copy(isPlaying = !playback.isPlaying)
                                },
                                onRestore = { restores++ },
                                onClose = { state = state.copy(minimized = null) }
                            ) { Box(it) }
                        }
                    }
                ) {
                    Box(Modifier.fillMaxSize().testTag("browsing"))
                }
            }
        }
        return restoration
    }

    @Test
    @Config(qualifiers = "ar-w320dp-h640dp", fontScale = 2f)
    fun `large RTL controls sit between content and tabs and keep state across recreation`() {
        val restoration = showMini(rtl = true)
        val content = composeRule.onNodeWithTag("browsing").fetchSemanticsNode().boundsInRoot
        val tabs = composeRule.onNodeWithTag("primary-navigation-bottom")
            .fetchSemanticsNode().boundsInRoot
        val restore = description(R.string.playback_restore, player.title).assertIsDisplayed()
        val bounds = restore.fetchSemanticsNode().boundsInRoot
        assertTrue(bounds.top >= content.bottom && bounds.bottom <= tabs.top)
        composeRule.onNodeWithText(player.title).assertIsDisplayed()
        restore.performSemanticsAction(SemanticsActions.RequestFocus)
        restore.assertIsFocused()
        assertEquals(0, restores)
        description(R.string.playback_pause).clickTouchTarget()
        composeRule.selectTab(PrimaryDestination.Library) { state.selected }
        restoration.emulateSavedInstanceStateRestore()
        description(R.string.playback_play).clickTouchTarget()
        description(R.string.playback_pause).assertIsDisplayed()
        description(R.string.playback_miniClose).clickTouchTarget()
        description(R.string.playback_restore, player.title).assertDoesNotExist()
        assertEquals(PrimaryDestination.Library, state.selected)
    }

    @Test
    @Config(qualifiers = "en-w800dp-h600dp")
    fun `tablet rail remains accessible and finished playback requires explicit restore`() {
        playback = playback.copy(phase = PlaybackUiPhase.Ended, isPlaying = false)
        showMini()
        composeRule.onNodeWithTag("primary-navigation-rail").assertIsDisplayed()
        description(R.string.playback_play).assertDoesNotExist()
        text(R.string.playback_ended).assertIsDisplayed()
        description(R.string.playback_restore, player.title).clickTouchTarget()
        assertEquals(1, restores)
    }

    @Test
    @Config(qualifiers = "en-w320dp-h640dp")
    fun `fullscreen minimize is separate from close and unavailable during startup`() {
        var minimized = 0
        var closed = 0
        composeRule.setContent {
            ShellTestTheme {
                PlaybackScreen(
                    state = playback,
                    onClose = { closed++ },
                    onMinimize = { minimized++ },
                    onRetry = {},
                    onTogglePlayPause = {},
                    onSeek = {},
                    onReplay = {}
                )
            }
        }
        description(R.string.playback_minimize).clickTouchTarget()
        assertEquals(1, minimized)
        assertEquals(0, closed)
        composeRule.runOnIdle { playback = playback.copy(phase = PlaybackUiPhase.Loading) }
        description(R.string.playback_minimize).assertDoesNotExist()
        description(R.string.playback_close).clickTouchTarget()
        assertEquals(1, closed)
    }
}
