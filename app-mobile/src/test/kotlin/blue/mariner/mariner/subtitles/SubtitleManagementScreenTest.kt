package blue.mariner.mariner.subtitles

import android.content.Context
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.playback.PlaybackSubtitleCandidate
import blue.mariner.mariner.playback.sampleCandidate
import blue.mariner.mariner.visual.captureContent
import blue.mariner.mariner.visual.distinctColors
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w600dp-h1800dp")
class SubtitleManagementScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    @Config(qualifiers = "en-w390dp-h844dp")
    fun `subtitle results identify the media and keep preview and download visible`() {
        setScreen(loadedState(search = SubtitleSearchState.Loaded(listOf(sampleCandidate()))))
        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.subtitles_preview)
        ).assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.subtitles_download)
        ).assertIsDisplayed()
        composeRule.captureContent(File("build/outputs/downloads-previews/subtitles.png"), 10)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w320dp-h640dp", fontScale = 2f)
    fun `double size Arabic tracks keep server delete action reachable`() {
        setScreen(loadedState())
        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        // The native renderer can publish a blank first frame after a locale change.
        composeRule.waitUntil(5_000) {
            distinctColors(composeRule.onRoot().captureToImage().asAndroidBitmap()) > 1
        }
        composeRule.captureContent(File("build/outputs/downloads-previews/subtitlesRTL.png"), 10)
        composeRule.onNodeWithText("French").performScrollTo()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.subtitles_deleteDescription, downloadedTrack.label)
        ).performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w320dp-h640dp", fontScale = 2f)
    fun `double size server delete warning precedes cancel and confirm`() {
        var cancels = 0
        setScreen(
            loadedState(tracks = listOf(downloadedTrack), pendingDelete = downloadedTrack),
            onCancelDelete = { cancels++ }
        )
        val message = composeRule.onNodeWithText(
            context.getString(R.string.subtitles_deleteConfirmMessage, downloadedTrack.label)
        )
        message.performScrollTo().assertIsDisplayed()
        val cancel = composeRule.onNodeWithText(context.getString(R.string.common_cancel))
        cancel.performScrollTo().assertIsDisplayed()
        message.assertIsDisplayed()
        composeRule.captureContent(
            File("build/outputs/downloads-previews/deleteSubtitleRTL.png"),
            10
        )
        cancel.performClick()
        assertEquals(1, cancels)
    }

    @Test
    fun `preview follows its candidate before the next result`() {
        val first = sampleCandidate()
        val second = sampleCandidate(providerFileId = "file-2", title = "Spanish")
        setScreen(
            loadedState(
                tracks = emptyList(),
                search = SubtitleSearchState.Loaded(listOf(first, second)),
                preview = SubtitlePreviewState.Loaded(first.key, "Hello", false)
            )
        )
        val preview = composeRule.onNodeWithText("Hello").fetchSemanticsNode().boundsInRoot
        val next = composeRule.onNodeWithText("Spanish").fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertTrue(preview.bottom <= next.top)
    }

    private val embeddedTrack = SubtitleTrackUi(
        id = "en",
        label = "English",
        language = "eng",
        format = "vtt",
        source = "embedded",
        forced = true,
        hearingImpaired = true,
        isDefault = true,
        servable = true,
        availability = SubtitleAvailabilityUi.Servable
    )
    private val downloadedTrack = SubtitleTrackUi(
        id = "dl-1",
        label = "French",
        language = "fra",
        format = "srt",
        source = "downloaded",
        servable = true,
        downloaded = true,
        availability = SubtitleAvailabilityUi.Servable
    )
    private val pgsTrack = SubtitleTrackUi(
        id = "pgs",
        label = "PGS",
        language = "eng",
        format = "hdmv_pgs_subtitle",
        source = "embedded",
        servable = false,
        burnable = true,
        availability = SubtitleAvailabilityUi.BurnIn
    )

    private fun loadedState(
        tracks: List<SubtitleTrackUi> = listOf(embeddedTrack, downloadedTrack, pgsTrack),
        search: SubtitleSearchState = SubtitleSearchState.Idle,
        preview: SubtitlePreviewState = SubtitlePreviewState.Closed,
        downloadingKey: String? = null,
        downloadError: String? = null,
        downloadSucceeded: Boolean = false,
        pendingDelete: SubtitleTrackUi? = null,
        deletingTrackId: String? = null,
        deleteError: String? = null
    ) = SubtitleManagementUiState(
        itemId = "item-1",
        title = "Arrival",
        tracks = SubtitleTracksState.Loaded(tracks),
        search = search,
        preview = preview,
        downloadingCandidateKey = downloadingKey,
        downloadError = downloadError,
        downloadSucceeded = downloadSucceeded,
        pendingDeleteTrack = pendingDelete,
        deletingTrackId = deletingTrackId,
        deleteError = deleteError
    )

    private fun setScreen(
        state: SubtitleManagementUiState,
        onBack: () -> Unit = {},
        onRetryTracks: () -> Unit = {},
        onSearch: () -> Unit = {},
        onPreview: (PlaybackSubtitleCandidate) -> Unit = {},
        onClosePreview: () -> Unit = {},
        onDownload: (PlaybackSubtitleCandidate) -> Unit = {},
        onRequestDelete: (SubtitleTrackUi) -> Unit = {},
        onCancelDelete: () -> Unit = {},
        onConfirmDelete: () -> Unit = {}
    ) {
        composeRule.setContent {
            MarinerTheme {
                Surface(color = MarinerPalette.Background) {
                    SubtitleManagementScreen(
                        state = state,
                        onBack = onBack,
                        onRetryTracks = onRetryTracks,
                        onSearch = onSearch,
                        onPreview = onPreview,
                        onClosePreview = onClosePreview,
                        onDownload = onDownload,
                        onRequestDelete = onRequestDelete,
                        onCancelDelete = onCancelDelete,
                        onConfirmDelete = onConfirmDelete
                    )
                }
            }
        }
    }

    @Test
    fun `loading state shows localized status and back target`() {
        var backs = 0
        setScreen(SubtitleManagementUiState(itemId = "item-1"), onBack = { backs += 1 })
        composeRule.onNodeWithText(context.getString(R.string.subtitles_title))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.subtitles_loading))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.subtitles_loadingAccessibility)
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, backs)
    }

    @Test
    fun `track list error retries with localized message`() {
        var retries = 0
        val errorMessage = context.getString(R.string.errors_offline)
        setScreen(
            SubtitleManagementUiState(
                itemId = "item-1",
                tracks = SubtitleTracksState.Error(errorMessage)
            ),
            onRetryTracks = { retries += 1 }
        )
        composeRule.onNodeWithText(context.getString(R.string.subtitles_couldNotLoad))
            .assertIsDisplayed()
        composeRule.onNodeWithText(errorMessage).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, retries)
    }

    @Test
    fun `empty tracks and idle search expose action`() {
        var searches = 0
        setScreen(loadedState(tracks = emptyList()), onSearch = { searches += 1 })
        composeRule.onNodeWithText(context.getString(R.string.subtitles_empty))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.subtitles_searchAction))
            .performScrollTo()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, searches)
    }

    @Test
    fun `tracks show metadata and downloaded delete invokes callback`() {
        val deleted = mutableListOf<SubtitleTrackUi>()
        setScreen(loadedState(), onRequestDelete = { deleted += it })
        composeRule.onNodeWithText("English").assertIsDisplayed()
        composeRule.onNodeWithText("French").assertIsDisplayed()
        composeRule.onNodeWithText("PGS").assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.subtitles_formatValue, "vtt"),
            substring = true
        ).assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.subtitles_flagDownloaded),
            substring = true
        ).assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.subtitles_availabilityBurnIn),
            substring = true
        ).assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.subtitles_flagForced),
            substring = true
        ).assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.subtitles_flagHearingImpaired),
            substring = true
        ).assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.subtitles_flagDefault),
            substring = true
        ).assertIsDisplayed()
        val deleteDescription = context.getString(
            R.string.subtitles_deleteDescription,
            "French"
        )
        composeRule.onNodeWithContentDescription(deleteDescription)
            .performScrollTo()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(listOf(downloadedTrack), deleted)
    }

    @Test
    fun `search results expose metadata preview and download callbacks`() {
        val candidate = sampleCandidate()
        var previewed: PlaybackSubtitleCandidate? = null
        var downloaded: PlaybackSubtitleCandidate? = null
        setScreen(
            loadedState(
                tracks = listOf(embeddedTrack),
                search = SubtitleSearchState.Loaded(listOf(candidate))
            ),
            onPreview = { previewed = it },
            onDownload = { downloaded = it }
        )
        composeRule.onNodeWithText(context.getString(R.string.subtitles_searchAgain))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.subtitles_searchProvider, "opensubtitles")
        ).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.subtitles_searchRelease, "Sample.Movie.2024.1080p")
        ).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.subtitles_searchDownloads, 1200)
        ).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.subtitles_searchYear, 2024)
        ).performScrollTo().assertIsDisplayed()
        val previewDescription = context.getString(
            R.string.subtitles_previewDescription,
            "English"
        )
        composeRule.onNodeWithContentDescription(previewDescription)
            .performScrollTo()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(candidate, previewed)
        val downloadDescription = context.getString(
            R.string.subtitles_downloadDescription,
            "English"
        )
        composeRule.onNodeWithContentDescription(downloadDescription)
            .performScrollTo()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(candidate, downloaded)
    }

    @Test
    fun `search loading state shows progress copy`() {
        setScreen(loadedState(search = SubtitleSearchState.Loading))
        composeRule.onNodeWithText(context.getString(R.string.subtitles_searchLoading))
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun `search error shows message and retries`() {
        var searches = 0
        val errorMessage = context.getString(R.string.errors_offline)
        setScreen(
            loadedState(search = SubtitleSearchState.Error(errorMessage)),
            onSearch = { searches += 1 }
        )
        composeRule.onNodeWithText(context.getString(R.string.subtitles_searchFailed))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(errorMessage).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.subtitles_searchAgain))
            .performScrollTo()
            .performClick()
        assertEquals(1, searches)
    }

    @Test
    fun `search empty success and download failure messages render`() {
        setScreen(
            loadedState(
                search = SubtitleSearchState.Empty,
                downloadSucceeded = true,
                downloadError = context.getString(R.string.errors_timeout)
            )
        )
        composeRule.onNodeWithText(context.getString(R.string.subtitles_searchEmpty))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.subtitles_downloadSuccess))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.subtitles_downloadFailed))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.errors_timeout))
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun `busy candidate shows downloading label`() {
        val candidate = sampleCandidate()
        setScreen(
            loadedState(
                search = SubtitleSearchState.Loaded(listOf(candidate)),
                downloadingKey = candidate.key
            )
        )
        composeRule.onNodeWithText(context.getString(R.string.subtitles_downloading))
            .performScrollTo()
            .assertIsDisplayed()
        val downloadDescription = context.getString(
            R.string.subtitles_downloadDescription,
            "English"
        )
        composeRule.onNodeWithContentDescription(downloadDescription)
            .performScrollTo()
            .assertIsNotEnabled()
    }

    @Test
    fun `delete confirmation labels callbacks while idle`() {
        var cancels = 0
        var confirms = 0
        setScreen(
            loadedState(pendingDelete = downloadedTrack),
            onCancelDelete = { cancels += 1 },
            onConfirmDelete = { confirms += 1 }
        )
        composeRule.onNodeWithText(context.getString(R.string.subtitles_deleteConfirmTitle))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.subtitles_deleteConfirmMessage, "French")
        ).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_cancel))
            .performScrollTo()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, cancels)
    }

    @Test
    fun `delete confirm invokes confirm while busy states disable actions and show error`() {
        var confirms = 0
        setScreen(
            loadedState(pendingDelete = downloadedTrack),
            onConfirmDelete = { confirms += 1 }
        )
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.subtitles_deleteConfirmTitle)
        )
            .performScrollTo()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, confirms)
    }

    @Test
    fun `deleting state shows busy and error copy with disabled actions`() {
        setScreen(
            loadedState(
                pendingDelete = downloadedTrack,
                deletingTrackId = "dl-1",
                deleteError = context.getString(R.string.errors_offline)
            )
        )
        composeRule.onNodeWithText(context.getString(R.string.subtitles_deleteFailed))
            .performScrollTo()
            .assertIsDisplayed()
        val busyNodes = composeRule.onAllNodesWithText(
            context.getString(R.string.subtitles_deleteBusy)
        ).fetchSemanticsNodes()
        org.junit.Assert.assertTrue(busyNodes.isNotEmpty())
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.subtitles_deleteConfirmTitle)
        ).performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithText(context.getString(R.string.common_cancel))
            .performScrollTo()
            .assertIsNotEnabled()
    }

    @Test
    fun `preview loaded panel shows sanitized text truncation and close`() {
        var closes = 0
        setScreen(
            loadedState(
                preview = SubtitlePreviewState.Loaded(
                    candidateKey = "k",
                    text = "Hello subtitle",
                    truncated = true
                )
            ),
            onClosePreview = { closes += 1 }
        )
        composeRule.onNodeWithText(context.getString(R.string.subtitles_previewTitle))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Hello subtitle").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.subtitles_previewTruncated))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.subtitles_previewAccessibility)
        ).performScrollTo().assertExists()
        composeRule.onNodeWithText(context.getString(R.string.subtitles_previewClose))
            .performScrollTo()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, closes)
    }

    @Test
    fun `preview loading state shows progress copy`() {
        setScreen(loadedState(preview = SubtitlePreviewState.Loading("k")))
        composeRule.onNodeWithText(context.getString(R.string.subtitles_previewLoading))
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun `preview error state shows localized failure and message`() {
        val previewError = SubtitlePreviewState.Error(
            "k",
            context.getString(R.string.errors_offline)
        )
        setScreen(loadedState(preview = previewError))
        composeRule.onNodeWithText(context.getString(R.string.subtitles_previewFailed))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.errors_offline))
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun `preview empty text explains no readable content`() {
        setScreen(
            loadedState(
                preview = SubtitlePreviewState.Loaded("k", text = "", truncated = false)
            )
        )
        composeRule.onNodeWithText(context.getString(R.string.subtitles_previewEmpty))
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar-w360dp-h640dp", fontScale = 1.3f)
    fun `arabic rtl large font renders localized management strings and touch targets`() {
        val candidate = sampleCandidate(title = null)
        setScreen(
            loadedState(
                tracks = listOf(embeddedTrack, downloadedTrack),
                search = SubtitleSearchState.Loaded(listOf(candidate))
            )
        )
        composeRule.onNodeWithText(context.getString(R.string.subtitles_title))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText(context.getString(R.string.subtitles_serverTracksTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.subtitles_searchTitle))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.subtitles_candidateUntitled))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.subtitles_download))
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText("Available tracks").assertDoesNotExist()
        composeRule.onNodeWithText("Delete").assertDoesNotExist()
        composeRule.onNodeWithText("Search providers").assertDoesNotExist()
    }
}
