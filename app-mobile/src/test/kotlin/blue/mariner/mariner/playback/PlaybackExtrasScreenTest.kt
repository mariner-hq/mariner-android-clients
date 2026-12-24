package blue.mariner.mariner.playback

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.playback.PlaybackMarkerAnalysisState
import blue.mariner.mariner.core.playback.PlaybackMarkerKind
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h920dp")
class PlaybackExtrasScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun extras(
        available: Boolean = true,
        subtitles: PlaybackSubtitlesUi = PlaybackSubtitlesUi.Loaded(
            listOf(
                PlaybackSubtitleOptionUi(
                    id = "en",
                    label = "English",
                    language = "en",
                    format = "vtt",
                    source = "embedded",
                    isDefault = true,
                    servable = true,
                    selectable = true,
                    selected = true
                ),
                PlaybackSubtitleOptionUi(
                    id = "pgs",
                    label = "PGS",
                    language = "en",
                    format = "hdmv_pgs_subtitle",
                    source = "embedded",
                    burnable = true,
                    selectable = false,
                    unavailableReason = PlaybackSubtitleUnavailableReason.BurnInRequiresHls
                )
            )
        ),
        selectedSubtitleId: String? = "en",
        offSelected: Boolean = false,
        forcedSubtitleLabel: String? = null,
        subtitleOverlayText: String? = null,
        subtitleFileError: String? = null,
        pendingSubtitleSelection: Boolean = false,
        chapters: PlaybackChaptersUi = PlaybackChaptersUi.Loaded(
            chapters = listOf(
                PlaybackChapterUi("c1", "One", 10_000L),
                PlaybackChapterUi("c2", "Two", 60_000L)
            ),
            analysis = PlaybackMarkerAnalysisState.Completed,
            analysisPending = false
        ),
        currentChapterIndex: Int = 0,
        activeSkipMarker: PlaybackSkipUi? = null,
        trickplayAvailable: Boolean = false,
        trickplayPreview: PlaybackTrickplayPreviewUi? = null,
        nextUp: PlaybackNextUpUi? = null
    ) = PlaybackExtrasUi(
        available = available,
        subtitles = subtitles,
        selectedSubtitleId = selectedSubtitleId,
        offSubtitleSelected = offSelected,
        forcedSubtitleLabel = forcedSubtitleLabel,
        subtitleOverlayText = subtitleOverlayText,
        subtitleFileError = subtitleFileError,
        pendingSubtitleSelection = pendingSubtitleSelection,
        chapters = chapters,
        currentChapterIndex = currentChapterIndex,
        activeSkipMarker = activeSkipMarker,
        trickplayAvailable = trickplayAvailable,
        trickplayPreview = trickplayPreview,
        nextUp = nextUp
    )

    private fun baseState(
        phase: PlaybackUiPhase = PlaybackUiPhase.Ready,
        extras: PlaybackExtrasUi = extras(),
        isLocal: Boolean = false
    ) = PlaybackUiState(
        itemId = "item-1",
        title = "Arrival",
        phase = phase,
        positionMs = 35_000L,
        durationMs = 100_000L,
        isPlaying = true,
        mode = PlaybackMode.Hls,
        reason = PlaybackReason.ProbePending,
        isLocal = isLocal,
        extras = extras
    )

    private fun setScreen(
        state: PlaybackUiState,
        onClose: () -> Unit = {},
        onRetry: () -> Unit = {},
        onTogglePlayPause: () -> Unit = {},
        onSeek: (Long) -> Unit = {},
        onReplay: () -> Unit = {},
        onSelectSubtitle: (String?) -> Unit = {},
        onReloadSubtitles: () -> Unit = {},
        onSkipMarker: () -> Unit = {},
        onPreviousChapter: () -> Unit = {},
        onNextChapter: () -> Unit = {},
        onSeekChapter: (Int) -> Unit = {},
        onPreviewTrickplay: (Long) -> Unit = {},
        onClearTrickplayPreview: () -> Unit = {},
        onManageSubtitles: () -> Unit = {},
        onPlayNext: (String, String) -> Unit = { _, _ -> }
    ) {
        composeRule.setContent {
            MarinerTheme {
                PlaybackScreen(
                    state = state,
                    onClose = onClose,
                    onRetry = onRetry,
                    onTogglePlayPause = onTogglePlayPause,
                    onSeek = onSeek,
                    onReplay = onReplay,
                    onSelectSubtitle = onSelectSubtitle,
                    onReloadSubtitles = onReloadSubtitles,
                    onSkipMarker = onSkipMarker,
                    onPreviousChapter = onPreviousChapter,
                    onNextChapter = onNextChapter,
                    onSeekChapter = onSeekChapter,
                    onPreviewTrickplay = onPreviewTrickplay,
                    onClearTrickplayPreview = onClearTrickplayPreview,
                    onManageSubtitles = onManageSubtitles,
                    onPlayNext = onPlayNext,
                    playerSurface = { modifier -> androidx.compose.foundation.layout.Box(modifier) }
                )
            }
        }
    }

    @Test
    fun `caption shortcut opens only tracks and sends selection`() {
        val selections = mutableListOf<String?>()
        setScreen(baseState(), onSelectSubtitle = { selections += it })
        val shortcut = context.getString(R.string.playback_subtitlesSection)
        composeRule.onNodeWithContentDescription(shortcut)
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget).performClick()
        composeRule.onNodeWithText(context.getString(R.string.playback_chaptersTitle))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.playback_subtitlesOff)).performClick()
        assertEquals(listOf<String?>(null), selections)
        composeRule.onNodeWithContentDescription(context.getString(R.string.playback_settingsClose))
            .assertDoesNotExist()
    }

    @Test
    fun `settings sheet lists tracks disables unavailable burn in and invokes selection`() {
        val selected = mutableListOf<String?>()
        var manages = 0
        setScreen(
            baseState(),
            onSelectSubtitle = { selected += it },
            onManageSubtitles = { manages += 1 }
        )
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_settingsOpenDescription)
        ).assertHeightIsAtLeast(MarinerSpacing.minTouchTarget).performClick()
        composeRule.onNodeWithText(context.getString(R.string.playback_settingsTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText("English", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("French", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText(
            context.getString(R.string.playback_trackBurnInRequiresHls),
            substring = true
        ).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_subtitlesSelected))
            .assertIsDisplayed()
        composeRule.onNodeWithText("PGS").performScrollTo().assertIsDisplayed()
        assertTrue(selected.isEmpty())
        composeRule.onNodeWithText(context.getString(R.string.playback_subtitlesOff))
            .performScrollTo()
            .performClick()
        assertEquals(listOf(null), selected)
        composeRule.onNodeWithText(context.getString(R.string.playback_subtitlesManage))
            .performScrollTo()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, manages)
        composeRule.onNodeWithContentDescription(context.getString(R.string.playback_settingsClose))
            .assertIsDisplayed()
            .performClick()
        composeRule.onNodeWithContentDescription(context.getString(R.string.playback_settingsClose))
            .assertDoesNotExist()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_settingsOpenDescription)
        ).assertIsDisplayed()
    }

    @Test
    fun `selectable hls burn in track calls selection and off selection is clickable`() {
        val selected = mutableListOf<String?>()
        val hlsExtras = extras(
            subtitles = PlaybackSubtitlesUi.Loaded(
                listOf(
                    PlaybackSubtitleOptionUi(
                        id = "pgs",
                        label = "PGS",
                        format = "hdmv_pgs_subtitle",
                        burnable = true,
                        servable = false,
                        selectable = true,
                        selected = false
                    )
                )
            ),
            selectedSubtitleId = null,
            offSelected = true
        )
        setScreen(baseState(extras = hlsExtras), onSelectSubtitle = { selected += it })
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_settingsOpenDescription)
        ).performClick()
        composeRule.onNodeWithText("PGS").performScrollTo().performClick()
        composeRule.onNodeWithText(
            context.getString(R.string.playback_trackBurnInOnly),
            substring = true
        ).performScrollTo().assertIsDisplayed()
        assertEquals(listOf("pgs"), selected)
    }

    @Test
    fun `settings sheet shows subtitle loading error retry and empty states`() {
        var retries = 0
        setScreen(
            baseState(
                extras = extras(
                    subtitles = PlaybackSubtitlesUi.Error("Offline"),
                    chapters = PlaybackChaptersUi.Unavailable
                )
            ),
            onReloadSubtitles = { retries += 1 }
        )
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_settingsOpenDescription)
        ).performClick()
        composeRule.onNodeWithText(context.getString(R.string.playback_subtitlesFailed))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Offline").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .performClick()
        assertEquals(1, retries)
    }

    @Test
    fun `settings sheet shows loading and empty subtitles`() {
        setScreen(
            baseState(
                extras = extras(
                    subtitles = PlaybackSubtitlesUi.Loading,
                    chapters = PlaybackChaptersUi.Loading
                )
            )
        )
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_settingsOpenDescription)
        ).performClick()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_subtitlesLoadingAccessibility)
        ).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.playback_subtitlesLoading))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_chaptersLoading))
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun `settings sheet shows empty subtitles and empty or pending chapter status`() {
        setScreen(
            baseState(
                extras = extras(
                    subtitles = PlaybackSubtitlesUi.Loaded(emptyList()),
                    chapters = PlaybackChaptersUi.Loaded(
                        emptyList(),
                        PlaybackMarkerAnalysisState.Pending,
                        analysisPending = true
                    )
                )
            )
        )
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_settingsOpenDescription)
        ).performClick()
        composeRule.onNodeWithText(context.getString(R.string.playback_subtitlesEmpty))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_chaptersPending))
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun `chapter controls skip prompt and chapter list seek callbacks`() {
        var previous = 0
        var next = 0
        var skipped = 0
        val seekChapters = mutableListOf<Int>()
        setScreen(
            baseState(
                extras = extras(
                    currentChapterIndex = 0,
                    activeSkipMarker = PlaybackSkipUi(
                        kind = PlaybackMarkerKind.Intro,
                        title = "Opening",
                        endMs = 45_000L
                    )
                )
            ),
            onPreviousChapter = { previous += 1 },
            onNextChapter = { next += 1 },
            onSkipMarker = { skipped += 1 },
            onSeekChapter = { seekChapters += it }
        )
        composeRule.onNodeWithText(
            context.getString(R.string.playback_chapterCurrent, "One")
        ).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_chapterPrevious)
        ).assertIsNotEnabled()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_chapterNext)
        )
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, next)
        assertEquals(0, previous)
        composeRule.onNodeWithText("Opening").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_skipDescription, "Opening")
        ).assertHeightIsAtLeast(MarinerSpacing.minTouchTarget).performClick()
        assertEquals(1, skipped)

        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_settingsOpenDescription)
        ).performClick()
        composeRule.onNodeWithText(context.getString(R.string.playback_chaptersTitle))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Two").performScrollTo().performClick()
        assertEquals(listOf(1), seekChapters)
        composeRule.onNodeWithText(context.getString(R.string.playback_settingsTitle))
            .assertDoesNotExist()
    }

    @Test
    fun `no chapters hides chapter controls and failed analysis is honest in settings`() {
        setScreen(
            baseState(
                extras = extras(
                    chapters = PlaybackChaptersUi.Failed("Offline")
                )
            )
        )
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_chapterPrevious)
        ).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_chapterNext)
        ).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_settingsOpenDescription)
        ).performClick()
        composeRule.onNodeWithText(context.getString(R.string.playback_chaptersFailed))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Offline").assertIsDisplayed()
    }

    @Test
    fun `completed empty chapters hide chapter controls and explain empty list in settings`() {
        setScreen(
            baseState(
                extras = extras(
                    chapters = PlaybackChaptersUi.Loaded(
                        chapters = emptyList(),
                        analysis = PlaybackMarkerAnalysisState.Completed,
                        analysisPending = false
                    )
                )
            )
        )
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_chapterPrevious)
        ).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_settingsOpenDescription)
        ).performClick()
        composeRule.onNodeWithText(context.getString(R.string.playback_chaptersEmpty))
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun `trickplay preview renders loading ready and failure fallbacks near seek bar`() {
        var state by mutableStateOf(
            baseState(
                extras = extras(
                    trickplayAvailable = true,
                    trickplayPreview = PlaybackTrickplayPreviewUi.Loading(25_000L)
                )
            )
        )
        composeRule.setContent {
            MarinerTheme {
                PlaybackScreen(
                    state = state,
                    onClose = {},
                    onRetry = {},
                    onTogglePlayPause = {},
                    onSeek = {},
                    onReplay = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.playback_trickplayLoading))
            .assertIsDisplayed()
        composeRule.onNodeWithText("0:25").assertIsDisplayed()

        composeRule.runOnUiThread {
            state = state.copy(
                extras = state.extras.copy(
                    trickplayPreview = PlaybackTrickplayPreviewUi.Ready(
                        timestampMs = 30_000L,
                        image = testImageBitmap()
                    )
                )
            )
        }
        composeRule.waitForIdle()
        val description = context.getString(
            R.string.playback_trickplayPreviewDescription,
            "0:30"
        )
        composeRule.onNodeWithContentDescription(description).assertIsDisplayed()
        composeRule.onNodeWithText("0:30").assertIsDisplayed()

        composeRule.runOnUiThread {
            state = state.copy(
                extras = state.extras.copy(
                    trickplayPreview = PlaybackTrickplayPreviewUi.Failed(40_000L)
                )
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.playback_trickplayUnavailable))
            .assertIsDisplayed()
        composeRule.onNodeWithText("0:40").assertIsDisplayed()
    }

    @Test
    fun `seek progress clears preview and emits seek`() {
        val seeks = mutableListOf<Long>()
        setScreen(
            baseState(
                extras = extras(
                    trickplayAvailable = true,
                    trickplayPreview = PlaybackTrickplayPreviewUi.Failed(30_000L)
                )
            ),
            onSeek = { seeks += it }
        )
        val seekDescription = context.getString(
            R.string.playback_seekDescription,
            "0:35",
            "1:40"
        )
        composeRule.onNodeWithContentDescription(seekDescription)
            .performSemanticsAction(SemanticsActions.SetProgress) { setProgress ->
                setProgress(0.5f)
            }
        composeRule.waitForIdle()
        assertEquals(listOf(50_000L), seeks)
    }

    @Test
    fun `next up card shows title metadata and play next replay close actions`() {
        var playNext: Pair<String, String>? = null
        var replays = 0
        var closes = 0
        setScreen(
            baseState(
                phase = PlaybackUiPhase.Ended,
                extras = extras(nextUp = PlaybackNextUpUi("item-2", "Next Episode"))
            ),
            onPlayNext = { id, title -> playNext = id to title },
            onReplay = { replays += 1 },
            onClose = { closes += 1 }
        )
        composeRule.onNodeWithText(context.getString(R.string.playback_nextUpTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Next Episode").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_nextUpMetadata))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_nextUpPlayDescription, "Next Episode")
        ).assertHeightIsAtLeast(MarinerSpacing.minTouchTarget).performClick()
        assertEquals("item-2" to "Next Episode", playNext)
        composeRule.onNodeWithText(context.getString(R.string.playback_replay))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, replays)
        composeRule.onNodeWithText(context.getString(R.string.playback_close))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, closes)
        val liveRegions = composeRule.onAllNodes(
            SemanticsMatcher.expectValue(
                SemanticsProperties.LiveRegion,
                LiveRegionMode.Polite
            )
        ).fetchSemanticsNodes()
        assertTrue(liveRegions.isNotEmpty())
    }

    @Test
    fun `next up with untitled item shows localized fallback`() {
        setScreen(
            baseState(
                phase = PlaybackUiPhase.Ended,
                extras = extras(nextUp = PlaybackNextUpUi("item-2", null))
            )
        )
        composeRule.onNodeWithText(context.getString(R.string.playback_nextUpUntitled))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_endedMessage))
            .assertDoesNotExist()
    }

    @Test
    fun `local offline playback hides extras controls preview and next up`() {
        val populated = extras(
            available = false,
            chapters = PlaybackChaptersUi.Loaded(
                listOf(PlaybackChapterUi("c1", "One", 10_000L)),
                PlaybackMarkerAnalysisState.Completed,
                analysisPending = false
            ),
            activeSkipMarker = PlaybackSkipUi(PlaybackMarkerKind.Intro, "Opening", 45_000L),
            trickplayAvailable = true,
            trickplayPreview = PlaybackTrickplayPreviewUi.Failed(30_000L),
            nextUp = PlaybackNextUpUi("item-2", "Next Episode")
        )
        setScreen(
            baseState(
                phase = PlaybackUiPhase.Ended,
                extras = populated,
                isLocal = true
            ),
            onClose = {}
        )
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_settingsOpenDescription)
        ).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_chapterNext)
        ).assertDoesNotExist()
        composeRule.onNodeWithText("Opening").assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.playback_nextUpTitle))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.playback_endedMessage))
            .assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar-w360dp-h640dp", fontScale = 1.3f)
    fun `arabic rtl large font renders localized extras and touch targets`() {
        setScreen(
            baseState(
                extras = extras(
                    activeSkipMarker = PlaybackSkipUi(
                        PlaybackMarkerKind.Credits,
                        title = null,
                        endMs = 45_000L
                    )
                )
            )
        )
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_chapterPrevious)
        )
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText(context.getString(R.string.playback_skipCredits))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_skipAction))
            .performScrollTo()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_settingsOpenDescription)
        ).performScrollTo()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.playback_settingsTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Player settings").assertDoesNotExist()
        composeRule.onNodeWithText("Off").assertDoesNotExist()
        composeRule.onNodeWithText("Chapters").assertDoesNotExist()
    }

    @Test
    fun `subtitle overlay renders cue text over the player`() {
        setScreen(
            baseState(
                extras = extras(subtitleOverlayText = "Hello caption")
            )
        )
        composeRule.onNodeWithText("Hello caption").assertIsDisplayed()
    }

    @Test
    fun `settings shows off selected with forced note and no misleading forced selection`() {
        setScreen(
            baseState(
                extras = extras(
                    subtitles = PlaybackSubtitlesUi.Loaded(
                        listOf(
                            PlaybackSubtitleOptionUi(
                                id = "forced",
                                label = "Forced English",
                                language = "en",
                                format = "vtt",
                                source = "embedded",
                                forced = true,
                                servable = true,
                                selectable = true,
                                selected = false
                            )
                        )
                    ),
                    selectedSubtitleId = null,
                    offSelected = true,
                    forcedSubtitleLabel = "Forced English"
                )
            )
        )
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_settingsOpenDescription)
        ).performClick()
        composeRule.onNodeWithText(context.getString(R.string.playback_subtitlesOff))
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.playback_subtitlesForcedWhileOff, "Forced English")
        ).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_subtitlesSelected))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Forced English").performScrollTo().assertIsDisplayed()
        val selectedNodes = composeRule.onAllNodes(
            androidx.compose.ui.test.hasText(context.getString(R.string.playback_subtitlesSelected))
        ).fetchSemanticsNodes()
        assertEquals(1, selectedNodes.size)
    }

    @Test
    fun `settings controls are honest and disabled during loading ended or failed`() {
        var selected = 0
        var chapterSeeks = 0
        var state by mutableStateOf(baseState())
        composeRule.setContent {
            MarinerTheme {
                PlaybackScreen(
                    state = state,
                    onClose = {},
                    onRetry = {},
                    onTogglePlayPause = {},
                    onSeek = {},
                    onReplay = {},
                    onSelectSubtitle = { selected += 1 },
                    onSeekChapter = { chapterSeeks += 1 },
                    playerSurface = { modifier -> androidx.compose.foundation.layout.Box(modifier) }
                )
            }
        }
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_settingsOpenDescription)
        ).performClick()
        composeRule.runOnUiThread {
            state = state.copy(phase = PlaybackUiPhase.Ended, isPlaying = false)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.playback_settingsUnavailable))
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_subtitlesOff))
            .performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithText("Two").performScrollTo().assertIsNotEnabled()
        assertEquals(0, selected)
        assertEquals(0, chapterSeeks)

        composeRule.runOnUiThread {
            state = state.copy(
                phase = PlaybackUiPhase.Loading,
                extras = state.extras.copy(
                    forcedSubtitleLabel = "Forced English",
                    pendingSubtitleSelection = true,
                    subtitleFileError = context.getString(R.string.playback_subtitlesFileFailed)
                )
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.playback_subtitlesQueued))
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.playback_subtitlesFileFailed)
        ).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("English").performScrollTo().assertIsNotEnabled()
        assertEquals(0, selected)
    }

    @Test
    fun `manage subtitles description includes item title`() {
        setScreen(baseState())
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_settingsOpenDescription)
        ).performClick()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_subtitlesManageDescription, "Arrival")
        ).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `next up card shows artwork runtime and episode context when present`() {
        setScreen(
            baseState(
                phase = PlaybackUiPhase.Ended,
                extras = extras(
                    nextUp = PlaybackNextUpUi(
                        itemId = "item-2",
                        title = "Next Episode",
                        hasArtwork = true,
                        runtimeMinutes = 45L,
                        episodeNumber = 2L
                    )
                )
            )
        )
        composeRule.onNodeWithText(
            listOf(
                context.getString(R.string.detail_episodeNumber, 2),
                context.getString(R.string.detail_runtimeMinutes, 45)
            ).joinToString(context.getString(R.string.common_listSeparator))
        ).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_nextUpArtworkDescription, "Next Episode")
        ).assertExists()
    }
}
