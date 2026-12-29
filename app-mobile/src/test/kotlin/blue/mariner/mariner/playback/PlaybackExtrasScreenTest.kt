package blue.mariner.mariner.playback

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.playback.PlaybackMarkerAnalysisState
import blue.mariner.mariner.core.playback.PlaybackMarkerKind
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h920dp")
internal class PlaybackExtrasScreenTest : PlaybackScreenFixture() {
    private val english = PlaybackSubtitleOptionUi(
        id = "en",
        label = "English",
        language = "en",
        format = "vtt",
        source = "embedded",
        isDefault = true,
        servable = true,
        selected = true
    )
    private val pgs = PlaybackSubtitleOptionUi(
        id = "pgs",
        label = "PGS",
        format = "hdmv_pgs_subtitle",
        burnable = true
    )
    private val opening = PlaybackSkipUi(PlaybackMarkerKind.Intro, "Opening", 45_000L)
    private val firstChapter = PlaybackChapterUi("c1", "One", 10_000L)
    private val completed = PlaybackChaptersUi.Loaded(
        chapters = listOf(firstChapter, PlaybackChapterUi("c2", "Two", 60_000L)),
        analysis = PlaybackMarkerAnalysisState.Completed,
        analysisPending = false
    )
    private val defaults = PlaybackExtrasUi(
        available = true,
        subtitles = PlaybackSubtitlesUi.Loaded(
            listOf(
                english,
                pgs.copy(
                    language = "en",
                    source = "embedded",
                    selectable = false,
                    unavailableReason = PlaybackSubtitleUnavailableReason.BurnInRequiresHls
                )
            )
        ),
        selectedSubtitleId = "en",
        offSubtitleSelected = false,
        chapters = completed,
        currentChapterIndex = 0
    )
    private val player = playingVideo.copy(
        positionMs = 35_000L,
        durationMs = 100_000L,
        mode = PlaybackMode.Hls,
        reason = PlaybackReason.ProbePending,
        extras = defaults
    )

    private fun showExtras(extras: PlaybackExtrasUi = defaults) =
        showScreen(player.copy(extras = extras))

    private fun showNextUp(episode: PlaybackNextUpUi) {
        val extras = defaults.copy(nextUp = episode)
        showScreen(player.copy(phase = PlaybackUiPhase.Ended, extras = extras))
    }

    @Test
    fun `caption shortcut opens only tracks and sends selection`() {
        showExtras()
        description(R.string.playback_subtitlesSection).clickTouchTarget()
        text(R.string.playback_chaptersTitle).assertDoesNotExist()
        text(R.string.playback_subtitlesOff).performClick()
        assertEquals(listOf<String?>(null), selections)
        description(R.string.playback_settingsClose).assertDoesNotExist()
    }

    @Test
    fun `settings sheet lists tracks disables unavailable burn in and invokes selection`() {
        showExtras()
        description(R.string.playback_settingsOpenDescription).clickTouchTarget()
        text(R.string.playback_settingsTitle).assertIsDisplayed()
        composeRule.onNodeWithText("English", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("French", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText(
            context.getString(R.string.playback_trackBurnInRequiresHls),
            substring = true
        ).performScrollTo().assertIsDisplayed()
        text(R.string.playback_subtitlesSelected).assertIsDisplayed()
        composeRule.onNodeWithText("PGS").performScrollTo().assertIsDisplayed()
        assertTrue(selections.isEmpty())
        text(R.string.playback_subtitlesOff)
            .performScrollTo()
            .performClick()
        assertEquals(listOf(null), selections)
        text(R.string.playback_subtitlesManage)
            .performScrollTo().clickTouchTarget()
        assertEquals(1, calls(Action.ManageSubtitles))
        description(R.string.playback_settingsClose).assertIsDisplayed()
            .performClick()
        description(R.string.playback_settingsClose).assertDoesNotExist()
        description(R.string.playback_settingsOpenDescription).assertIsDisplayed()
    }

    @Test
    fun `selectable hls burn in track calls selection and off selection is clickable`() {
        val hlsExtras = defaults.copy(
            subtitles = PlaybackSubtitlesUi.Loaded(listOf(pgs)),
            selectedSubtitleId = null,
            offSubtitleSelected = true
        )
        showExtras(hlsExtras)
        openSettings()
        composeRule.onNodeWithText("PGS").performScrollTo().performClick()
        composeRule.onNodeWithText(
            context.getString(R.string.playback_trackBurnInOnly),
            substring = true
        ).performScrollTo().assertIsDisplayed()
        assertEquals(listOf("pgs"), selections)
    }

    @Test
    fun `settings sheet shows subtitle loading error retry and empty states`() {
        showExtras(
            defaults.copy(
                subtitles = PlaybackSubtitlesUi.Error("Offline"),
                chapters = PlaybackChaptersUi.Unavailable
            )
        )
        openSettings()
        text(R.string.playback_subtitlesFailed).assertIsDisplayed()
        composeRule.onNodeWithText("Offline").assertIsDisplayed()
        text(R.string.common_tryAgain).performClick()
        assertEquals(1, calls(Action.ReloadSubtitles))
    }

    @Test
    fun `settings sheet shows loading and empty subtitles`() {
        showExtras(
            defaults.copy(
                subtitles = PlaybackSubtitlesUi.Loading,
                chapters = PlaybackChaptersUi.Loading
            )
        )
        openSettings()
        description(R.string.playback_subtitlesLoadingAccessibility).assertExists()
        text(R.string.playback_subtitlesLoading).assertIsDisplayed()
        text(R.string.playback_chaptersLoading).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `settings sheet shows empty subtitles and empty or pending chapter status`() {
        showExtras(
            defaults.copy(
                subtitles = PlaybackSubtitlesUi.Loaded(emptyList()),
                chapters = PlaybackChaptersUi.Loaded(
                    emptyList(),
                    PlaybackMarkerAnalysisState.Pending,
                    analysisPending = true
                )
            )
        )
        openSettings()
        text(R.string.playback_subtitlesEmpty).assertIsDisplayed()
        text(R.string.playback_chaptersPending).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `chapter controls skip prompt and chapter list seek callbacks`() {
        showExtras(defaults.copy(activeSkipMarker = opening))
        text(R.string.playback_chapterCurrent, "One").assertDoesNotExist()
        description(R.string.playback_chapterPrevious).assertIsNotEnabled()
        description(R.string.playback_chapterNext).clickTouchTarget()
        assertEquals(1, calls(Action.NextChapter))
        assertEquals(0, calls(Action.PreviousChapter))
        composeRule.onNodeWithText("Opening").assertIsDisplayed()
        description(R.string.playback_skipDescription, "Opening").clickTouchTarget()
        assertEquals(1, calls(Action.Skip))

        openSettings()
        text(R.string.playback_chaptersTitle).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Two").performScrollTo().performClick()
        assertEquals(listOf(1), chapterSeeks)
        text(R.string.playback_settingsTitle).assertDoesNotExist()
    }

    @Test
    fun `no chapters hides chapter controls and failed analysis is honest in settings`() {
        showExtras(defaults.copy(chapters = PlaybackChaptersUi.Failed("Offline")))
        description(R.string.playback_chapterPrevious).assertDoesNotExist()
        description(R.string.playback_chapterNext).assertDoesNotExist()
        openSettings()
        text(R.string.playback_chaptersFailed).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Offline").assertIsDisplayed()
    }

    @Test
    fun `completed empty chapters hide chapter controls and explain empty list in settings`() {
        showExtras(defaults.copy(chapters = completed.copy(chapters = emptyList())))
        description(R.string.playback_chapterPrevious).assertDoesNotExist()
        openSettings()
        text(R.string.playback_chaptersEmpty).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `trickplay preview renders loading ready and failure fallbacks near seek bar`() {
        showExtras(
            defaults.copy(
                trickplayAvailable = true,
                trickplayPreview = PlaybackTrickplayPreviewUi.Loading(25_000L)
            )
        )
        text(R.string.playback_trickplayLoading).assertIsDisplayed()
        composeRule.onNodeWithText("0:25").assertIsDisplayed()

        updateScreen {
            copy(
                extras = extras.copy(
                    trickplayPreview = PlaybackTrickplayPreviewUi.Ready(
                        timestampMs = 30_000L,
                        image = testImageBitmap()
                    )
                )
            )
        }
        description(R.string.playback_trickplayPreviewDescription, "0:30").assertIsDisplayed()
        composeRule.onNodeWithText("0:30").assertIsDisplayed()

        updateScreen {
            copy(
                extras = extras.copy(
                    trickplayPreview = PlaybackTrickplayPreviewUi.Failed(40_000L)
                )
            )
        }
        text(R.string.playback_trickplayUnavailable).assertIsDisplayed()
        composeRule.onNodeWithText("0:40").assertIsDisplayed()
    }

    @Test
    fun `seek progress clears preview and emits seek`() {
        showExtras(
            defaults.copy(
                trickplayAvailable = true,
                trickplayPreview = PlaybackTrickplayPreviewUi.Failed(30_000L)
            )
        )
        description(R.string.playback_seekDescription, "0:35", "1:40")
            .setProgress(0.5f)
        assertEquals(listOf(50_000L), seeks)
    }

    @Test
    fun `next up card shows title metadata and play next replay close actions`() {
        showNextUp(nextEpisode)
        text(R.string.playback_nextUpTitle).assertIsDisplayed()
        composeRule.onNodeWithText("Next Episode").assertIsDisplayed()
        text(R.string.playback_nextUpMetadata).assertIsDisplayed()
        description(R.string.playback_nextUpPlayDescription, "Next Episode").clickTouchTarget()
        assertEquals("item-2" to "Next Episode", plays.single())
        text(R.string.playback_replay).clickTouchTarget()
        assertEquals(1, calls(Action.Replay))
        text(R.string.playback_close).clickTouchTarget()
        assertEquals(1, calls(Action.Close))
        assertLiveRegionExists()
    }

    @Test
    fun `next up with untitled item shows localized fallback`() {
        showNextUp(PlaybackNextUpUi("item-2", null))
        text(R.string.playback_nextUpUntitled).assertIsDisplayed()
        text(R.string.playback_endedMessage).assertDoesNotExist()
    }

    @Test
    fun `local offline playback hides extras controls preview and next up`() {
        val populated = defaults.copy(
            available = false,
            chapters = completed.copy(chapters = listOf(firstChapter)),
            activeSkipMarker = opening,
            trickplayAvailable = true,
            trickplayPreview = PlaybackTrickplayPreviewUi.Failed(30_000L),
            nextUp = nextEpisode
        )
        showScreen(player.copy(phase = PlaybackUiPhase.Ended, extras = populated, isLocal = true))
        description(R.string.playback_settingsOpenDescription).assertDoesNotExist()
        description(R.string.playback_chapterNext).assertDoesNotExist()
        composeRule.onNodeWithText("Opening").assertDoesNotExist()
        text(R.string.playback_nextUpTitle).assertDoesNotExist()
        text(R.string.playback_endedMessage).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar-w360dp-h640dp", fontScale = 1.3f)
    fun `arabic rtl large font renders localized extras and touch targets`() {
        showExtras(
            defaults.copy(
                activeSkipMarker = PlaybackSkipUi(
                    PlaybackMarkerKind.Credits,
                    title = null,
                    endMs = 45_000L
                )
            )
        )
        description(R.string.playback_chapterPrevious).assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        text(R.string.playback_skipCredits).performScrollTo().assertIsDisplayed()
        text(R.string.playback_skipAction)
            .performScrollTo()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        description(R.string.playback_settingsOpenDescription).performScrollTo().clickTouchTarget()
        text(R.string.playback_settingsTitle).assertIsDisplayed()
        composeRule.onNodeWithText("Player settings").assertDoesNotExist()
        composeRule.onNodeWithText("Off").assertDoesNotExist()
        composeRule.onNodeWithText("Chapters").assertDoesNotExist()
    }

    @Test
    fun `subtitle overlay renders cue text over the player`() {
        showExtras(defaults.copy(subtitleOverlayText = "Hello caption"))
        composeRule.onNodeWithText("Hello caption").assertIsDisplayed()
    }

    @Test
    fun `settings shows off selected with forced note and no misleading forced selection`() {
        val forced = english.copy(
            id = "forced",
            label = "Forced English",
            forced = true,
            isDefault = false,
            selected = false
        )
        showExtras(
            defaults.copy(
                subtitles = PlaybackSubtitlesUi.Loaded(listOf(forced)),
                selectedSubtitleId = null,
                offSubtitleSelected = true,
                forcedSubtitleLabel = forced.label
            )
        )
        openSettings()
        text(R.string.playback_subtitlesOff)
            .performScrollTo().assertIsDisplayed()
        text(R.string.playback_subtitlesForcedWhileOff, "Forced English")
            .performScrollTo().assertIsDisplayed()
        text(R.string.playback_subtitlesSelected).assertIsDisplayed()
        composeRule.onNodeWithText("Forced English").performScrollTo().assertIsDisplayed()
        val selectedNodes = composeRule.onAllNodes(
            androidx.compose.ui.test.hasText(context.getString(R.string.playback_subtitlesSelected))
        ).fetchSemanticsNodes()
        assertEquals(1, selectedNodes.size)
    }

    @Test
    fun `settings controls are honest and disabled during loading ended or failed`() {
        showExtras()
        openSettings()
        updateScreen { copy(phase = PlaybackUiPhase.Ended, isPlaying = false) }
        text(R.string.playback_settingsUnavailable)
            .performScrollTo().assertIsDisplayed()
        text(R.string.playback_subtitlesOff)
            .performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithText("Two").performScrollTo().assertIsNotEnabled()
        assertEquals(0, selections.size)
        assertEquals(0, chapterSeeks.size)

        updateScreen {
            copy(
                phase = PlaybackUiPhase.Loading,
                extras = extras.copy(
                    forcedSubtitleLabel = "Forced English",
                    pendingSubtitleSelection = true,
                    subtitleFileError = context.getString(R.string.playback_subtitlesFileFailed)
                )
            )
        }
        text(R.string.playback_subtitlesQueued)
            .performScrollTo().assertIsDisplayed()
        text(R.string.playback_subtitlesFileFailed).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("English").performScrollTo().assertIsNotEnabled()
        assertEquals(0, selections.size)
    }

    @Test
    fun `manage subtitles description includes item title`() {
        showExtras()
        openSettings()
        description(R.string.playback_subtitlesManageDescription, "Arrival")
            .performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `next up card shows artwork runtime and episode context when present`() {
        showNextUp(nextEpisode.copy(hasArtwork = true, runtimeMinutes = 45L, episodeNumber = 2L))
        composeRule.onNodeWithText(
            listOf(
                context.getString(R.string.detail_episodeNumber, 2),
                context.getString(R.string.detail_runtimeMinutes, 45)
            ).joinToString(context.getString(R.string.common_listSeparator))
        ).performScrollTo().assertIsDisplayed()
        description(R.string.playback_nextUpArtworkDescription, "Next Episode").assertExists()
    }
}
