package blue.mariner.mariner.playback

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import org.junit.Assert.assertTrue
import org.junit.Rule

internal val nextEpisode = PlaybackNextUpUi("item-2", "Next Episode")

internal abstract class PlaybackScreenFixture {
    @get:Rule
    val composeRule = createComposeRule()

    protected val context: Context = ApplicationProvider.getApplicationContext()
    protected val timeoutState = PlaybackUiState(
        title = "Arrival",
        phase = PlaybackUiPhase.Failed(context.getString(R.string.errors_timeout))
    )
    private var state by mutableStateOf(PlaybackUiState())

    protected enum class Action {
        Close,
        Retry,
        Toggle,
        Replay,
        Resume,
        Restart,
        DismissNextUp,
        ReloadSubtitles,
        ManageSubtitles,
        Skip,
        PreviousChapter,
        NextChapter
    }

    private val actions = mutableListOf<Action>()
    protected val seeks = mutableListOf<Long>()
    protected val selections = mutableListOf<String?>()
    protected val chapterSeeks = mutableListOf<Int>()
    protected val plays = mutableListOf<Pair<String, String>>()
    protected val episodeActions = mutableListOf<EpisodeIntent>()

    protected fun calls(action: Action) = actions.count { it == action }

    protected fun showScreen(initial: PlaybackUiState) {
        state = initial
        composeRule.setContent { MarinerTheme { Screen(state) } }
    }

    @Composable
    protected fun Screen(state: PlaybackUiState) {
        PlaybackScreen(
            state = state,
            onEpisode = { episodeActions += it },
            onClose = { actions += Action.Close },
            onRetry = { actions += Action.Retry },
            onTogglePlayPause = { actions += Action.Toggle },
            onSeek = { seeks += it },
            onReplay = { actions += Action.Replay },
            onResumeFromPrompt = { actions += Action.Resume },
            onRestartFromPrompt = { actions += Action.Restart },
            onDismissNextUp = { actions += Action.DismissNextUp },
            onSelectSubtitle = { selections += it },
            onReloadSubtitles = { actions += Action.ReloadSubtitles },
            onManageSubtitles = { actions += Action.ManageSubtitles },
            onSkipMarker = { actions += Action.Skip },
            onPreviousChapter = { actions += Action.PreviousChapter },
            onNextChapter = { actions += Action.NextChapter },
            onSeekChapter = { chapterSeeks += it },
            onPlayNext = { id, title -> plays += id to title }
        )
    }

    protected fun updateScreen(change: PlaybackUiState.() -> PlaybackUiState) {
        composeRule.runOnUiThread { state = state.change() }
        composeRule.waitForIdle()
    }

    protected fun text(@StringRes id: Int, vararg args: Any) =
        composeRule.onNodeWithText(context.getString(id, *args))

    protected fun description(@StringRes id: Int, vararg args: Any) =
        composeRule.onNodeWithContentDescription(context.getString(id, *args))

    protected fun openSettings() {
        description(R.string.playback_settingsOpenDescription).performClick()
    }

    protected fun SemanticsNodeInteraction.clickTouchTarget() {
        assertHeightIsAtLeast(MarinerSpacing.minTouchTarget).performClick()
    }

    protected fun SemanticsNodeInteraction.setProgress(fraction: Float) {
        performSemanticsAction(SemanticsActions.SetProgress) { it(fraction) }
        composeRule.waitForIdle()
    }

    protected fun assertLiveRegionExists() {
        val nodes = composeRule.onAllNodes(
            SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)
        ).fetchSemanticsNodes()
        assertTrue(nodes.isNotEmpty())
    }
}
