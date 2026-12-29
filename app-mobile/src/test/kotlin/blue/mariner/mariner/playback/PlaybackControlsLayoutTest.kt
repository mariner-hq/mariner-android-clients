package blue.mariner.mariner.playback

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.playback.PlaybackMarkerKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp")
internal class PlaybackControlsLayoutTest : PlaybackControlsFixture() {
    @Test
    @Config(qualifiers = "w640dp-h360dp")
    fun `compact landscape keeps transport and seek visible ahead of extras`() {
        val controls = controls()
        setPlaybackContent {
            PlaybackScreenContent(
                state = pausedVideo.copy(
                    isPlaying = false,
                    extras = PlaybackExtrasUi(
                        available = true,
                        chapters = chapters(3),
                        currentChapterIndex = 0,
                        activeSkipMarker = PlaybackSkipUi(
                            kind = PlaybackMarkerKind.Intro,
                            title = "Opening",
                            endMs = 45_000L
                        )
                    )
                ),
                callbacks = playbackCallbacks,
                controls = controls,
                touchExplorationEnabled = false,
                playerSurface = { modifier -> Box(modifier.testTag("player-surface")) }
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("player-surface").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_seekDescription, "0:30", "2:00")
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_playDescription)
        )
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_chapterNext)
        ).assertIsDisplayed()
    }

    @Test
    fun `subtitle clearance follows measured controls height instead of a fixed gap`() {
        val controls = controls()
        var state by mutableStateOf(
            pausedVideo.copy(
                isPlaying = false,
                extras = PlaybackExtrasUi(
                    available = true,
                    subtitleOverlayText = "Hello caption"
                )
            )
        )
        setPlaybackContent {
            Player(
                controls,
                state = state
            )
        }
        composeRule.waitForIdle()
        val compactSubtitleBottom = composeRule.onNodeWithText("Hello caption")
            .fetchSemanticsNode().boundsInRoot.bottom
        composeRule.runOnUiThread {
            state = state.copy(
                extras = state.extras.copy(
                    chapters = chapters(),
                    currentChapterIndex = 0,
                    activeSkipMarker = PlaybackSkipUi(
                        kind = PlaybackMarkerKind.Intro,
                        title = "Opening",
                        endMs = 45_000L
                    )
                )
            )
        }
        composeRule.waitForIdle()
        val tallSubtitleBottom = composeRule.onNodeWithText("Hello caption")
            .fetchSemanticsNode().boundsInRoot.bottom
        val playTop = composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_playDescription)
        ).fetchSemanticsNode().boundsInRoot.top
        assertTrue(tallSubtitleBottom < compactSubtitleBottom)
        assertTrue(tallSubtitleBottom <= playTop)
    }

    @Test
    fun `idle keeps the full player surface while subtitles stay independent`() {
        val controls = controls()
        setPlaybackContent {
            PlaybackScreenContent(
                state = pausedVideo.copy(
                    isPlaying = true,
                    extras = PlaybackExtrasUi(
                        available = true,
                        subtitleOverlayText = "Hello caption"
                    )
                ),
                callbacks = playbackCallbacks,
                controls = controls,
                touchExplorationEnabled = false,
                playerSurface = { modifier -> Box(modifier.testTag("player-surface")) }
            )
        }
        composeRule.waitForIdle()
        val surfaceBounds = composeRule.onNodeWithTag("player-surface")
            .fetchSemanticsNode().boundsInRoot
        val rootBounds = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        assertEquals(rootBounds, surfaceBounds)
        composeRule.onNodeWithText("Hello caption").assertIsDisplayed()
        advance(controls, 3_000L)
        assertControlsHidden()
        composeRule.onNodeWithText("Hello caption").assertIsDisplayed()
        assertEquals(
            rootBounds,
            composeRule.onNodeWithTag("player-surface")
                .fetchSemanticsNode().boundsInRoot
        )
    }

    @Test
    @Config(qualifiers = "ar-w360dp-h640dp", fontScale = 2f)
    fun `centered overlays stay below top controls in rtl two hundred percent`() {
        val controls = controls()
        var state by mutableStateOf(pausedVideo)
        setPlaybackContent {
            Player(
                controls,
                state = state
            )
        }
        composeRule.waitForIdle()
        val close = composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_close)
        ).fetchSemanticsNode().boundsInRoot

        composeRule.runOnUiThread {
            state = state.copy(
                resumePrompt = PlaybackResumePromptUi(45_000L, 120_000L)
            )
        }
        composeRule.waitForIdle()
        val resume = composeRule.onNodeWithText(
            context.getString(R.string.playback_resumePromptResume)
        ).performScrollTo()
        assertTrue(resume.fetchSemanticsNode().boundsInRoot.top >= close.bottom)

        composeRule.runOnUiThread {
            state = state.copy(
                resumePrompt = null,
                phase = PlaybackUiPhase.Ended,
                extras = PlaybackExtrasUi(
                    available = true,
                    nextUp = PlaybackNextUpUi("item-2", "Next Episode")
                )
            )
        }
        composeRule.waitForIdle()
        val playNext = composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_nextUpPlayDescription, "Next Episode")
        ).performScrollTo()
        assertTrue(playNext.fetchSemanticsNode().boundsInRoot.top >= close.bottom)

        val message = context.getString(R.string.errors_timeout)
        composeRule.runOnUiThread {
            state = state.copy(
                phase = PlaybackUiPhase.Failed(message),
                extras = PlaybackExtrasUi()
            )
        }
        composeRule.waitForIdle()
        val retry = composeRule.onNodeWithText(
            context.getString(R.string.playback_retry)
        ).performScrollTo()
        assertTrue(retry.fetchSemanticsNode().boundsInRoot.top >= close.bottom)
    }

    @Test
    fun `portrait transport comes before optional extras`() {
        val controls = controls()
        setPlaybackContent {
            Player(
                controls,
                state = playingVideo.copy(
                    isPlaying = false,
                    extras = PlaybackExtrasUi(
                        available = true,
                        chapters = chapters(3),
                        currentChapterIndex = 0,
                        activeSkipMarker = PlaybackSkipUi(
                            kind = PlaybackMarkerKind.Intro,
                            title = "Opening",
                            endMs = 45_000L
                        ),
                        trickplayAvailable = true,
                        trickplayPreview = PlaybackTrickplayPreviewUi.Failed(30_000L)
                    )
                )
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_playDescription)
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_seekDescription, "0:30", "2:00")
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_chapterNext)
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_skipDescription, "Opening")
        ).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `idle subtitles anchor near the rendered video lower edge`() {
        val controls = controls()
        setPlaybackContent {
            Player(
                controls,
                state = playingVideo.copy(
                    extras = PlaybackExtrasUi(
                        available = true,
                        subtitleOverlayText = "Hello caption"
                    )
                ),
                videoBounds = Rect(0f, 180f, 360f, 400f)
            )
        }
        composeRule.waitForIdle()
        advance(controls, 3_000L)
        assertControlsHidden()
        val subtitle = composeRule.onNodeWithText("Hello caption")
            .fetchSemanticsNode().boundsInRoot
        assertTrue("subtitle $subtitle must stay above the video edge", subtitle.bottom <= 400f)
        assertTrue("subtitle $subtitle must sit near the video edge", subtitle.bottom >= 352f)
    }

    @Test
    fun `video bounds do not override measured control clearance`() {
        val controls = controls()
        setPlaybackContent {
            Player(
                controls,
                state = playingVideo.copy(
                    isPlaying = false,
                    extras = PlaybackExtrasUi(
                        available = true,
                        subtitleOverlayText = "Hello caption"
                    )
                ),
                videoBounds = Rect(0f, 0f, 360f, 640f)
            )
        }
        composeRule.waitForIdle()
        val subtitle = composeRule.onNodeWithText("Hello caption")
            .fetchSemanticsNode().boundsInRoot
        val play = composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_playDescription)
        ).fetchSemanticsNode().boundsInRoot
        assertTrue("subtitle $subtitle overlaps play $play", subtitle.bottom <= play.top)
    }

    @Test
    @Config(qualifiers = "ar-w640dp-h360dp", fontScale = 2f)
    fun `compact rtl two hundred percent keeps buffering subtitle and controls separated`() {
        val controls = controls()
        setPlaybackContent {
            Player(
                controls,
                state = playingVideo.copy(
                    isPlaying = false,
                    phase = PlaybackUiPhase.Buffering,
                    extras = PlaybackExtrasUi(
                        available = true,
                        subtitleOverlayText = "Hello caption",
                        chapters = chapters(2),
                        currentChapterIndex = 0,
                        activeSkipMarker = PlaybackSkipUi(
                            kind = PlaybackMarkerKind.Intro,
                            title = "Opening",
                            endMs = 45_000L
                        )
                    )
                )
            )
        }
        composeRule.waitForIdle()
        val subtitle = composeRule.onNodeWithText("Hello caption")
            .fetchSemanticsNode().boundsInRoot
        val scrolledBuffering = composeRule.onNodeWithText(
            context.getString(R.string.playback_buffering)
        ).performScrollTo().assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val play = composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_playDescription)
        ).fetchSemanticsNode().boundsInRoot
        val topControl = composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_close)
        ).fetchSemanticsNode().boundsInRoot
        assertTrue(
            "buffering $scrolledBuffering overlaps play $play",
            scrolledBuffering.bottom <= play.top
        )
        assertTrue(
            "buffering $scrolledBuffering overlaps top controls $topControl",
            scrolledBuffering.top >= topControl.bottom
        )
        assertTrue(
            "subtitle $subtitle overlaps play $play",
            subtitle.bottom <= play.top
        )
        assertTrue(
            "subtitle $subtitle overlaps top controls $topControl",
            subtitle.top >= topControl.bottom
        )
    }

    @Test
    @Config(qualifiers = "ar-w640dp-h360dp", fontScale = 2f)
    fun `compact rtl two hundred percent keeps essential controls in viewport without scrolling`() {
        val controls = controls()
        setPlaybackContent {
            Player(
                controls,
                state = playingVideo.copy(
                    isPlaying = false,
                    extras = PlaybackExtrasUi(
                        available = true,
                        subtitleOverlayText = "Hello caption",
                        chapters = chapters(3),
                        currentChapterIndex = 1,
                        activeSkipMarker = PlaybackSkipUi(
                            kind = PlaybackMarkerKind.Intro,
                            title = "Opening",
                            endMs = 45_000L
                        )
                    )
                )
            )
        }
        composeRule.waitForIdle()
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val close = composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_close)
        )
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .assertWidthIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        val title = composeRule.onNodeWithText("Arrival")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val settings = composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_settingsOpenDescription)
        )
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .assertWidthIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        val play = composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_playDescription)
        )
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .assertWidthIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        val previous = composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_chapterPrevious)
        )
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .assertWidthIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        val next = composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_chapterNext)
        )
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .assertWidthIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        val seek = composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_seekDescription, "0:30", "2:00")
        )
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        val time = composeRule.onNodeWithText("0:30")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val total = composeRule.onNodeWithText("2:00")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot

        listOf(
            "close" to close,
            "title" to title,
            "settings" to settings,
            "play" to play,
            "previous" to previous,
            "next" to next,
            "seek" to seek,
            "time" to time,
            "duration" to total
        ).forEach { (name, bounds) ->
            assertTrue(
                "$name $bounds must stay fully inside the root $root without scrolling",
                bounds.left >= root.left - 0.5f &&
                    bounds.top >= root.top - 0.5f &&
                    bounds.right <= root.right + 0.5f &&
                    bounds.bottom <= root.bottom + 0.5f
            )
        }
        assertTrue(
            "title $title must stay on one line at 200% inside row height ${close.height}",
            title.height <= close.height + 1f
        )
        assertTrue(
            "RTL transport starts at the right and ends with chapter controls",
            play.left >= root.center.x && next.right <= root.center.x
        )
        assertTrue(
            "RTL elapsed and duration clocks must flank the timeline",
            time.left >= root.center.x &&
                total.right <= root.center.x &&
                total.top >= seek.bottom - 0.5f
        )
        assertTrue(
            "previous $previous and play $play must not overlap",
            previous.right <= play.left + 0.5f || previous.left >= play.right - 0.5f
        )
        assertTrue(
            "next $next and play $play must not overlap",
            next.right <= play.left + 0.5f || next.left >= play.right - 0.5f
        )
        assertTrue(
            "seek $seek and time $time must not overlap",
            seek.bottom <= time.top + 0.5f
        )
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp", fontScale = 2f)
    fun `two hundred percent long title ellipsizes on one line with full semantics`() {
        val controls = controls()
        val longTitle = "The Extraordinary Arrival of a Very Long Named Vessel"
        setPlaybackContent {
            Player(
                controls,
                state = pausedVideo.copy(title = longTitle)
            )
        }
        composeRule.waitForIdle()
        val titleNode = composeRule.onNodeWithText(longTitle).assertIsDisplayed()
        val titleSemantics = titleNode.fetchSemanticsNode()
        val title = titleSemantics.boundsInRoot
        val close = composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_close)
        ).fetchSemanticsNode().boundsInRoot
        val settings = composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_settingsOpenDescription)
        ).fetchSemanticsNode().boundsInRoot
        val fullText = titleSemantics.config[SemanticsProperties.Text]
            .joinToString(separator = "") { it.text }
        assertEquals(longTitle, fullText)
        assertTrue(
            "title $title must stay single line inside ${close.height}",
            title.height <= close.height + 1f
        )
        assertTrue(
            "title $title must not overlap close $close",
            title.left >= close.right - 0.5f
        )
        assertTrue(
            "title $title must not overlap settings $settings",
            title.right <= settings.left + 0.5f
        )
    }
}
