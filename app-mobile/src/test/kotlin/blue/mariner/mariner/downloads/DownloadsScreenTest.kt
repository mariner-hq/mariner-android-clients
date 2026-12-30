package blue.mariner.mariner.downloads

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.offline.DownloadLocalState
import blue.mariner.mariner.core.offline.DownloadServerStatus
import java.io.File
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w600dp-h1800dp")
internal class DownloadsScreenTest : DownloadsScreenFixture() {
    private val recorder = DownloadsScreenRecorder()

    private fun showDownloads(state: DownloadsUiState) {
        show { recorder.Screen(state, onBack = { recorder.backs++ }) }
    }

    private fun failedDownload(title: String, downloadId: String = "download-1") = mapper.map(
        sampleDownloadEntity(
            itemId = "item-2",
            title = title,
            downloadId = downloadId,
            localState = DownloadLocalState.FAILED,
            serverStatus = DownloadServerStatus.FAILED,
            error = "network"
        )
    )

    private fun heat() = loadedDownloads(mapper.map(sampleDownloadEntity(title = "Heat")))

    private fun assertSummary(item: DownloadItemUi) {
        val separator = context.getString(R.string.downloads_detailsSeparator)
        composeRule.onNodeWithText(item.summary.joinToString(separator)).assertIsDisplayed()
    }

    private fun assertMetadata(item: DownloadItemUi) {
        assertTrue(
            item.metadata.all { line ->
                composeRule.onAllNodesWithText(line).fetchSemanticsNodes().isNotEmpty()
            }
        )
    }

    @Test
    fun `first route start uses the completed initial sync exactly once`() {
        val gateway = FakeOfflineDownloadsGateway()
        val model = composeRule.runOnIdle { downloadsViewModel(gateway) }
        try {
            composeRule.runOnIdle { assertEquals(1, gateway.syncRequests.size) }
            show { DownloadsRoute(onPlayLocal = { _, _ -> }, viewModel = model) }
            composeRule.runOnIdle {
                assertEquals(1, gateway.restoreRequests.size)
                assertEquals(1, gateway.syncRequests.size)
            }
        } finally {
            model.viewModelScope.cancel()
        }
    }

    @Test
    fun `loading state shows title loading and accessible progress`() {
        showDownloads(DownloadsUiState(content = DownloadsContentState.Loading))

        text(R.string.downloads_title).assertIsDisplayed()
        text(R.string.downloads_loading).assertIsDisplayed()
        description(R.string.downloads_loadingAccessibility).assertIsDisplayed()
        description(R.string.common_back).clickTouchTarget()
        assertEquals(1, recorder.backs)
        text(R.string.downloads_refresh).assertDoesNotExist()
    }

    @Test
    fun `error state shows localized message and retry`() {
        val message = context.getString(R.string.downloads_errorFailed)
        showDownloads(DownloadsUiState(content = DownloadsContentState.Error(message)))

        text(R.string.downloads_couldNotLoad).assertIsDisplayed()
        composeRule.onNodeWithText(message).assertIsDisplayed()
        text(R.string.common_tryAgain).clickTouchTarget()
        assertEquals(1, recorder.retries)
    }

    @Test
    fun `empty state explains how to add downloads and refreshes`() {
        showDownloads(DownloadsUiState(content = DownloadsContentState.Empty))

        text(R.string.downloads_emptyTitle).assertIsDisplayed()
        text(R.string.downloads_emptyMessage).assertIsDisplayed()
        text(R.string.downloads_refresh).clickTouchTarget()
        assertEquals(1, recorder.refreshes)
    }

    @Test
    fun `loaded state renders concise rows and wires actions`() {
        val active = mapper.map(
            sampleDownloadEntity(
                itemId = "item-1",
                title = "Arrival",
                downloadId = "download-1",
                localState = DownloadLocalState.QUEUED,
                serverStatus = DownloadServerStatus.PREPARING,
                progressDone = 5,
                progressTotal = 10,
                progressPercent = 50.0,
                tierName = "1080p",
                container = "mkv",
                videoCodec = "hevc",
                audioCodec = "opus"
            )
        )
        val failed = failedDownload("Dune", downloadId = "download-2")
        val ready = mapper.map(
            sampleDownloadEntity(
                itemId = "item-3",
                title = "Heat",
                downloadId = "download-3",
                finalSizeBytes = 3_000_000_000L,
                expectedSizeBytes = 3_000_000_000L
            )
        )
        showDownloads(loadedDownloads(active, failed, ready))

        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        text(R.string.downloads_statusPreparing).assertIsDisplayed()
        assertSummary(active)
        description(R.string.downloads_progressAccessibility, 50)
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
        text(R.string.downloads_progressPercent, 50).assertIsDisplayed()

        composeRule.onNodeWithText("Dune").assertIsDisplayed()
        text(R.string.errors_offline).assertIsDisplayed()
        composeRule.onNodeWithText("Heat").assertIsDisplayed()
        text(R.string.downloads_statusReady).assertIsDisplayed()
        assertSummary(ready)
        text(R.string.downloads_metaNeverExpires).assertDoesNotExist()

        description(R.string.downloads_actionCancelDescription, "Arrival").clickTouchTarget()
        description(R.string.downloads_actionRetryDescription, "Dune").clickTouchTarget()
        description(R.string.downloads_actionPlayDescription, "Heat").clickTouchTarget()
        text(R.string.downloads_refresh).clickTouchTarget()
        assertEquals(listOf("item-1"), recorder.cancelled)
        assertEquals(listOf("item-2"), recorder.retried)
        assertEquals(listOf("item-3"), recorder.played)
        assertEquals(1, recorder.refreshes)
        assertEquals(0, recorder.deleted.size)

        description(R.string.downloads_actionDeleteDescription, "Heat").assertDoesNotExist()
        description(R.string.downloads_actionDetailsDescription, "Heat").clickTouchTarget()
        composeRule.onNodeWithTag("download-details-panel").assertIsDisplayed()
        assertMetadata(ready)
        description(R.string.downloads_actionDeleteDescription, "Heat").clickTouchTarget()
        assertEquals(listOf("item-3"), recorder.deleted)
    }

    @Test
    fun `details panel exposes full mapped metadata including subtitle and device`() {
        val rich = mapper.map(
            sampleDownloadEntity(
                itemId = "item-1",
                title = "Arrival",
                localState = DownloadLocalState.DOWNLOADING,
                serverStatus = DownloadServerStatus.READY,
                progressPercent = 62.0,
                tierName = "1080p",
                container = "mkv",
                videoCodec = "hevc",
                audioCodec = "opus",
                hdr = true,
                deliveredMode = "sdr_tone_mapped",
                subtitleTrackId = "track-1",
                deviceLabel = "Pixel 9",
                expiresAt = 4_102_444_800_000L
            )
        )
        showDownloads(loadedDownloads(rich))

        assertSummary(rich)
        composeRule.onNodeWithTag("download-details-panel").assertDoesNotExist()
        description(R.string.downloads_actionDetailsDescription, "Arrival").clickTouchTarget()
        composeRule.onNodeWithTag("download-details-panel").assertIsDisplayed()
        text(R.string.downloads_detailsTitle).assertIsDisplayed()
        assertMetadata(rich)
        text(R.string.downloads_metaSubtitle, "track-1").assertIsDisplayed()
        text(R.string.downloads_metaDevice, "Pixel 9").assertIsDisplayed()
        text(R.string.downloads_metaHdr).assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(
                R.string.downloads_metaDeliveredMode,
                context.getString(R.string.downloads_deliveredSdrToneMapped)
            )
        ).assertIsDisplayed()
        description(R.string.downloads_actionHideDetailsDescription, "Arrival").clickTouchTarget()
        composeRule.onNodeWithTag("download-details-panel").assertDoesNotExist()
    }

    @Test
    fun `waiting and failed rows keep essential information visible`() {
        val waiting = mapper.map(
            sampleDownloadEntity(
                itemId = "item-1",
                title = "Paper Moon",
                localState = DownloadLocalState.QUEUED,
                serverStatus = DownloadServerStatus.WAITING,
                waitingReason = "playback_active"
            )
        )
        val failed = failedDownload("Desert Crossing")
        showDownloads(loadedDownloads(waiting, failed))

        text(R.string.downloads_statusWaiting).assertIsDisplayed()
        text(R.string.downloads_waitingPlayback).assertIsDisplayed()
        text(R.string.downloads_statusFailed).assertIsDisplayed()
        text(R.string.errors_offline).assertIsDisplayed()
    }

    @Test
    fun `loaded state summarises saved count and keeps status labels alongside artwork`() {
        val ready = mapper.map(sampleDownloadEntity())
        val failed = failedDownload("Dune")
        showDownloads(loadedDownloads(ready, failed))

        text(R.string.downloads_summaryFormat, 1, 2).assertIsDisplayed()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        composeRule.onAllNodesWithTag("download-artwork-tile")
            .fetchSemanticsNodes()
            .let { assertEquals(2, it.size) }
        composeRule.onAllNodesWithContentDescription(
            context.getString(R.string.home_noPosterDescription)
        ).fetchSemanticsNodes().let { assertEquals(2, it.size) }
        text(R.string.downloads_statusReady).assertIsDisplayed()
        text(R.string.downloads_statusFailed).assertIsDisplayed()
    }

    @Test
    fun `local save rows use honest retry save and cancel save labels`() {
        val failed = mapper.map(
            sampleDownloadEntity(
                itemId = "item-1",
                title = "Local Failure",
                localState = DownloadLocalState.FAILED,
                serverStatus = DownloadServerStatus.READY,
                error = "network"
            )
        )
        val downloading = mapper.map(
            sampleDownloadEntity(
                itemId = "item-2",
                title = "Local Save",
                localState = DownloadLocalState.DOWNLOADING,
                serverStatus = DownloadServerStatus.READY
            )
        )
        showDownloads(loadedDownloads(failed, downloading))

        description(R.string.downloads_actionRetrySaveDescription, "Local Failure")
            .assertIsDisplayed()
        text(R.string.downloads_actionRetrySave).assertIsDisplayed()
        description(R.string.downloads_actionCancelSaveDescription, "Local Save")
            .assertIsDisplayed()
        text(R.string.downloads_actionCancelSave).assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.downloads_metaNeverExpires),
            substring = true
        ).assertDoesNotExist()
    }

    @Test
    fun `pending deletion state explains cleanup and retries`() {
        showDownloads(DownloadsUiState(content = DownloadsContentState.PendingDeletion))

        text(R.string.downloads_pendingDeletionTitle).assertIsDisplayed()
        text(R.string.downloads_pendingDeletionMessage).assertIsDisplayed()
        text(R.string.common_tryAgain).clickTouchTarget()
        assertEquals(1, recorder.retries)
    }

    @Test
    fun `busy item disables actions and shows updating copy`() {
        showDownloads(heat().copy(busyItemIds = setOf("item-1")))

        text(R.string.downloads_busy).assertIsDisplayed()
        description(R.string.downloads_actionPlayDescription, "Heat").assertIsNotEnabled()
        description(R.string.downloads_actionDetailsDescription, "Heat")
            .assertIsDisplayed()
            .performClick()
        description(R.string.downloads_actionDeleteDescription, "Heat").assertIsNotEnabled()
    }

    @Test
    fun `original confirmation describes removal only from this device`() {
        val pending = DownloadDeleteConfirmation("item-1", "Heat", isOriginal = true)
        showDownloads(heat().copy(pendingDelete = pending))
        text(R.string.downloads_deleteOriginalMessage, "Heat").assertIsDisplayed()
        text(R.string.downloads_deleteMessage, "Heat").assertDoesNotExist()
        captureDialog("original")
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w320dp-h640dp", fontScale = 2f)
    fun `prepared removal explains server scope and keeps cancel reachable at double size`() {
        val pending = DownloadDeleteConfirmation("item-1", "Heat")
        showDownloads(heat().copy(pendingDelete = pending))
        text(R.string.downloads_deleteMessage, "Heat").performScrollTo().assertIsDisplayed()
        text(R.string.downloads_deleteOriginalMessage, "Heat").assertDoesNotExist()
        description(R.string.downloads_deleteConfirm).assertIsDisplayed()
        captureDialog("preparedRTL")
        text(R.string.common_cancel).assertIsDisplayed().clickTouchTarget()
        assertEquals(1, recorder.dismisses)
        assertEquals(0, recorder.confirms)
    }

    private fun captureDialog(name: String) {
        val bitmap = composeRule.onNode(isDialog()).captureToImage().asAndroidBitmap()
        val file = File("build/outputs/downloads-previews/delete-$name.png")
        file.parentFile?.mkdirs()
        file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }

    @Test
    fun `delete shows confirmation dialog and cancel and confirm callbacks`() {
        showDownloads(heat().copy(pendingDelete = DownloadDeleteConfirmation("item-1", "Heat")))

        text(R.string.downloads_deleteTitle).assertIsDisplayed()
        text(R.string.downloads_deleteMessage, "Heat").assertIsDisplayed()
        text(R.string.common_cancel).clickTouchTarget()
        assertEquals(1, recorder.dismisses)
        description(R.string.downloads_deleteConfirm).clickTouchTarget()
        assertEquals(1, recorder.confirms)
    }

    @Test
    fun `details delete requests confirmation before removing`() {
        var state by mutableStateOf(heat())
        show {
            recorder.Screen(
                state = state,
                onBack = { recorder.backs++ },
                onDelete = { itemId ->
                    state = state.copy(pendingDelete = DownloadDeleteConfirmation(itemId, "Heat"))
                },
                onDismissDelete = { state = state.copy(pendingDelete = null) }
            )
        }

        description(R.string.downloads_actionDetailsDescription, "Heat").performClick()
        description(R.string.downloads_actionDeleteDescription, "Heat").clickTouchTarget()
        composeRule.onNodeWithTag("download-details-panel").assertDoesNotExist()
        text(R.string.downloads_deleteTitle).assertIsDisplayed()
        assertEquals(0, recorder.confirms)
        description(R.string.downloads_deleteConfirm).clickTouchTarget()
        assertEquals(1, recorder.confirms)
    }

    @Test
    fun `refresh error and action error render inline with retry and dismiss`() {
        val refreshError = context.getString(R.string.errors_offline)
        val actionError = context.getString(R.string.downloads_errorNotFound)
        showDownloads(heat().copy(refreshError = refreshError, actionError = actionError))

        composeRule.onNodeWithText(refreshError).assertIsDisplayed()
        composeRule.onNodeWithText(actionError).assertIsDisplayed()
        text(R.string.common_dismiss).clickTouchTarget()
        assertEquals(1, recorder.dismissedErrors)
        text(R.string.common_tryAgain).assertIsDisplayed()
            .performClick()
        assertEquals(1, recorder.refreshes)
    }

    @Test
    fun `expired and deleting statuses show honest labels and no fake controls`() {
        val expired = mapper.map(
            sampleDownloadEntity(
                itemId = "item-1",
                title = "Expired Film",
                expiresAt = 1L,
                localState = DownloadLocalState.READY
            )
        )
        val deleting = mapper.map(
            sampleDownloadEntity(
                itemId = "item-2",
                title = "Removing Film",
                localState = DownloadLocalState.DELETING,
                deletionRequestedAt = 2L
            )
        )
        showDownloads(loadedDownloads(expired, deleting))

        text(R.string.downloads_statusExpired).assertIsDisplayed()
        text(R.string.downloads_errorExpired).assertIsDisplayed()
        text(R.string.downloads_statusDeleting).assertIsDisplayed()
        text(R.string.downloads_errorDeletePending).assertIsDisplayed()
        description(R.string.downloads_actionPlayDescription, "Expired Film").assertDoesNotExist()
        description(R.string.downloads_actionDeleteDescription, "Removing Film")
            .assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h1800dp", fontScale = 1.3f)
    fun `arabic rtl large font renders localized downloads strings and details`() {
        val ready = mapper.map(sampleDownloadEntity())
        showDownloads(loadedDownloads(ready))

        text(R.string.downloads_title).assertIsDisplayed()
        text(R.string.downloads_statusReady).assertIsDisplayed()
        text(R.string.downloads_actionPlay).assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        description(R.string.downloads_actionDetailsDescription, "Arrival").clickTouchTarget()
        text(R.string.downloads_detailsTitle).assertIsDisplayed()
        text(R.string.downloads_metaDevice, "Pixel 9").assertIsDisplayed()
        text(R.string.downloads_actionPlay).assertIsDisplayed()
        composeRule.onNodeWithText("Downloads").assertDoesNotExist()
    }
}
