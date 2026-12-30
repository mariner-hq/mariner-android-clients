package blue.mariner.mariner.downloads

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import blue.mariner.mariner.R
import blue.mariner.mariner.core.offline.DownloadLocalState
import blue.mariner.mariner.core.offline.DownloadServerStatus
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w600dp-h2400dp")
internal class DownloadOptionsScreenTest : DownloadsScreenFixture() {
    private val optionsMapper = DownloadOptionsMapper(context)
    private val arrival = DownloadOptionsUiState(itemId = "item-1", title = "Arrival")
    private var retries = 0
    private var opens = 0
    private var submits = 0
    private val selectedModes = mutableListOf<DownloadMode>()
    private val selectedTiers = mutableListOf<String>()
    private val selectedCodecs = mutableListOf<String>()

    private fun loaded(
        options: DownloadOptionsContent = optionsMapper.map(sampleDownloadOptions())
    ) = arrival.copy(state = DownloadOptionsState.Loaded(options))

    private fun showOptions(initial: DownloadOptionsUiState) {
        showOptions { initial }
    }

    private fun showOptions(state: () -> DownloadOptionsUiState) {
        show {
            DownloadOptionsScreen(
                state = state(),
                onBack = {},
                onRetry = { retries++ },
                onOpenDownloads = { opens++ },
                onSelectMode = { selectedModes += it },
                onSelectTier = { selectedTiers += it },
                onSelectCodec = { selectedCodecs += it },
                onSubmit = { submits++ }
            )
        }
    }

    @Test
    fun `loaded options keep showing progress until the catalogue is known`() {
        val state = mutableStateOf(loaded().copy(checkingCatalogue = true))
        showOptions { state.value }
        text(R.string.downloads_optionsLoading).assertIsDisplayed()
        val submit = description(R.string.downloads_optionsSubmitDescription, "Arrival")
        submit.assertDoesNotExist()
        composeRule.runOnIdle { state.value = state.value.copy(checkingCatalogue = false) }
        submit.clickTouchTarget()
        assertEquals(1, submits)
    }

    @Test
    fun `pending purge offers Downloads instead of a new request`() {
        showOptions(loaded().copy(pendingPurge = true))
        text(R.string.downloads_errorCleanupPending).assertIsDisplayed()
        description(R.string.downloads_optionsSubmitDescription, "Arrival").assertDoesNotExist()
        description(R.string.downloads_optionsOpenDownloadsDescription).clickTouchTarget()
        assertEquals(1, opens)
    }

    @Test
    fun `loading state exposes localized text and progress`() {
        showOptions(arrival.copy(state = DownloadOptionsState.Loading))
        text(R.string.downloads_optionsTitle).assertIsDisplayed()
        text(R.string.downloads_optionsLoading).assertIsDisplayed()
        description(R.string.downloads_optionsLoadingAccessibility).assertIsDisplayed()
    }

    @Test
    fun `error state exposes localized text and retry`() {
        val message = context.getString(R.string.downloads_errorFailed)
        showOptions(arrival.copy(state = DownloadOptionsState.Error(message)))
        text(R.string.downloads_optionsCouldNotLoad).assertIsDisplayed()
        text(R.string.common_tryAgain).clickTouchTarget()
        assertEquals(1, retries)
    }

    @Test
    fun `loaded options default to prepared and expose both download modes`() {
        showOptions(loaded())

        text(R.string.downloads_prepared).assertIsSelected()
        text(R.string.downloads_original).clickTouchTarget()
        assertEquals(DownloadMode.Original, selectedModes.single())
        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        text(R.string.downloads_optionsTiers).assertIsDisplayed()
        composeRule.onNodeWithText("1080p").assertIsDisplayed()
        composeRule.onNodeWithText("720p").assertIsDisplayed()
        text(R.string.downloads_optionsCodecs).assertIsDisplayed()
        composeRule.onNodeWithText("H.264").assertIsDisplayed()
        composeRule.onNodeWithText("HEVC").assertIsDisplayed()

        description(R.string.downloads_optionsSelectTier, "1080p").clickTouchTarget()
        description(R.string.downloads_optionsSelectCodec, "HEVC").clickTouchTarget()
        description(R.string.downloads_optionsSubmitDescription, "Arrival").clickTouchTarget()
        assertEquals("1080p", selectedTiers.single())
        assertEquals("hevc", selectedCodecs.single())
        assertEquals(1, submits)
    }

    @Test
    fun `submitting state disables controls and shows progress label`() {
        showOptions(loaded().copy(isSubmitting = true))

        text(R.string.downloads_optionsSubmit).assertIsNotEnabled()
        description(R.string.downloads_optionsSelectTier, "1080p").assertIsNotEnabled()
    }

    @Test
    fun `submit error shows inline retry`() {
        val message = context.getString(R.string.downloads_errorFailed)
        showOptions(loaded().copy(submitError = message))
        text(R.string.downloads_errorFailed).assertIsDisplayed()
        text(R.string.common_tryAgain).performClick()
        assertEquals(1, submits)
    }

    @Test
    fun `queued state offers open downloads and hides form`() {
        val queued = mapper.map(
            sampleDownloadEntity(
                itemId = "item-1",
                localState = DownloadLocalState.QUEUED,
                serverStatus = DownloadServerStatus.QUEUED
            )
        )
        showOptions(loaded().copy(queued = queued, existing = queued))
        text(R.string.downloads_optionsQueuedTitle).assertIsDisplayed()
        text(R.string.downloads_optionsQueuedMessage, "Arrival").assertIsDisplayed()
        description(R.string.downloads_optionsOpenDownloadsDescription).clickTouchTarget()
        assertEquals(1, opens)
        description(R.string.downloads_optionsSubmitDescription, "Arrival").assertDoesNotExist()
    }

    @Test
    fun `queued card reflects live downloading and ready statuses`() {
        val downloading = mapper.map(
            sampleDownloadEntity(
                itemId = "item-1",
                localState = DownloadLocalState.DOWNLOADING,
                serverStatus = DownloadServerStatus.READY
            )
        )
        val state = mutableStateOf(loaded().copy(queued = downloading, existing = downloading))
        showOptions { state.value }

        text(R.string.downloads_optionsInProgressTitle).assertIsDisplayed()
        text(R.string.downloads_statusDownloading).assertIsDisplayed()
        text(R.string.downloads_optionsQueuedTitle).assertDoesNotExist()

        val ready = mapper.map(sampleDownloadEntity())
        composeRule.runOnUiThread {
            state.value = state.value.copy(queued = ready, existing = ready)
        }
        composeRule.waitForIdle()
        text(R.string.downloads_optionsReadyTitle).assertIsDisplayed()
        text(R.string.downloads_optionsReadyMessage, "Arrival").assertIsDisplayed()
        text(R.string.downloads_statusReady).assertIsDisplayed()
    }

    @Test
    fun `existing active download shows status and offers open downloads`() {
        val existing = mapper.map(sampleDownloadEntity())
        showOptions(loaded().copy(existing = existing))

        text(R.string.downloads_optionsExistingTitle).assertIsDisplayed()
        text(R.string.downloads_optionsExistingActive).assertIsDisplayed()
        text(R.string.downloads_statusReady).assertIsDisplayed()
        text(R.string.downloads_optionsOpenDownloads).clickTouchTarget()
        assertEquals(1, opens)
        text(R.string.downloads_optionsSubmit).assertDoesNotExist()
    }

    @Test
    fun `failed original explains removal and hides all replacement controls`() {
        val failed = sampleDownloadEntity(localState = DownloadLocalState.FAILED)
            .copy(isOriginal = true)
        showOptions(loaded().copy(existing = mapper.map(failed)))
        text(R.string.downloads_originalExisting).assertIsDisplayed()
        text(R.string.downloads_optionsExistingActive).assertDoesNotExist()
        text(R.string.downloads_optionsSubmit).assertDoesNotExist()
        text(R.string.downloads_saveOriginal).assertDoesNotExist()
        text(R.string.downloads_optionsOpenDownloads).clickTouchTarget()
        assertEquals(1, opens)
    }

    @Test
    fun `no options hides submit and explains unavailable without fake controls`() {
        val options = optionsMapper.map(
            sampleDownloadOptions(tiers = emptyList(), codecs = emptyList(), original = null)
        )
        showOptions(loaded(options))

        text(R.string.downloads_optionsNoOptions).assertIsDisplayed()
        text(R.string.downloads_optionsSubmit).assertDoesNotExist()
        text(R.string.downloads_optionsTiers).assertDoesNotExist()
        text(R.string.downloads_optionsCodecs).assertDoesNotExist()
        text(R.string.downloads_optionsUnavailableTitle).assertIsDisplayed()
    }

    @Test
    fun `original only offers private save with size format and compatibility guidance`() {
        val options = optionsMapper.map(
            sampleDownloadOptions(tiers = emptyList(), codecs = emptyList())
        )
        showOptions(loaded(options))

        text(R.string.downloads_original).assertIsSelected()
        text(R.string.downloads_originalNote).assertIsDisplayed()
        val size = android.text.format.Formatter.formatFileSize(context, 4_000_000L)
        composeRule.onNodeWithText("mkv · h264 · aac · $size").assertIsDisplayed()
        text(R.string.downloads_prepared).assertDoesNotExist()
        text(R.string.downloads_optionsSubmit).assertDoesNotExist()
        description(R.string.downloads_saveOriginalDescription, "Arrival").clickTouchTarget()
        assertEquals(1, submits)
    }

    @Test
    fun `inactive copy blocks original with a route to downloads but keeps prepared`() {
        val failed = mapper.map(sampleDownloadEntity(localState = DownloadLocalState.FAILED))
        showOptions(loaded().copy(existing = failed))
        text(R.string.downloads_original).assertIsNotEnabled()
        text(R.string.downloads_originalBlocked).assertIsDisplayed()
        text(R.string.downloads_optionsOpenDownloads).clickTouchTarget()
        assertEquals(1, opens)
        text(R.string.downloads_optionsSubmit).clickTouchTarget()
        assertEquals(1, submits)
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h2400dp", fontScale = 1.3f)
    fun `arabic rtl large font renders localized options strings`() {
        showOptions(loaded())

        text(R.string.downloads_optionsTitle).assertIsDisplayed()
        text(R.string.downloads_optionsTiers).assertIsDisplayed()
        text(R.string.downloads_optionsSubmit).assertIsDisplayed()
        composeRule.onNodeWithText("Download options").assertDoesNotExist()
    }
}
