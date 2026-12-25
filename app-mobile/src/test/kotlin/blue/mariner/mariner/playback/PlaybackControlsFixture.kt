package blue.mariner.mariner.playback

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.AccessibilityManager as ComposeAccessibilityManager
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import org.junit.After
import org.junit.Rule

internal class RecordingAccessibilityManager : ComposeAccessibilityManager {
    var recommendedTimeout: (Long) -> Long = { it }
    val requestedTimeouts = mutableListOf<Long>()
    var lastContainsIcons = false
    var lastContainsText = false
    var lastContainsControls = false

    override fun calculateRecommendedTimeoutMillis(
        originalTimeoutMillis: Long,
        containsIcons: Boolean,
        containsText: Boolean,
        containsControls: Boolean
    ): Long {
        requestedTimeouts += originalTimeoutMillis
        lastContainsIcons = containsIcons
        lastContainsText = containsText
        lastContainsControls = containsControls
        return recommendedTimeout(originalTimeoutMillis)
    }
}

internal abstract class PlaybackControlsFixture {
    @get:Rule
    val composeRule = createComposeRule()

    protected val context: Context = ApplicationProvider.getApplicationContext()
    protected val accessibilityManager = RecordingAccessibilityManager()
    private var virtualNowMs = 0L

    @After
    fun tearDownTheme() {
        MarinerThemeRuntime.reset()
    }

    protected fun controls(): PlaybackControlsVisibility =
        PlaybackControlsVisibility(clockMs = { virtualNowMs })

    protected fun setPlaybackContent(
        lifecycleOwner: LifecycleOwner? = null,
        accessibility: ComposeAccessibilityManager = accessibilityManager,
        content: @Composable () -> Unit
    ) {
        composeRule.setContent {
            CompositionLocalProvider(
                LocalLifecycleOwner provides (lifecycleOwner ?: LocalLifecycleOwner.current),
                LocalAccessibilityManager provides accessibility
            ) {
                MarinerTheme { content() }
            }
        }
    }

    @Composable
    protected fun Player(
        controls: PlaybackControlsVisibility,
        state: PlaybackUiState = playingVideo,
        callbacks: PlaybackScreenCallbacks = playbackCallbacks,
        videoBounds: Rect? = null
    ) {
        PlaybackScreenContent(
            state = state,
            callbacks = callbacks,
            controls = controls,
            touchExplorationEnabled = false,
            videoBounds = videoBounds
        )
    }

    protected fun advance(controls: PlaybackControlsVisibility, deltaMs: Long) {
        virtualNowMs += deltaMs
        composeRule.runOnIdle { controls.onIdleTimeout() }
        composeRule.waitForIdle()
    }

    protected fun assertControlsHidden() {
        composeRule.onNodeWithText("Arrival").assertDoesNotExist()
        composeRule.onNodeWithContentDescription(context.getString(R.string.playback_close))
            .assertDoesNotExist()
    }

    protected fun assertControlsVisible() {
        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.playback_close))
            .assertIsDisplayed()
    }

    protected fun assertTransportVisible() {
        assertControlsVisible()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_pauseDescription)
        ).assertIsDisplayed()
    }

    protected fun assertTransportHidden() {
        assertControlsHidden()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_pauseDescription)
        ).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_playDescription)
        ).assertDoesNotExist()
    }
}
