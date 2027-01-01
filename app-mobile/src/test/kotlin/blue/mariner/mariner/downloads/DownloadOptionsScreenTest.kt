package blue.mariner.mariner.downloads

import android.accessibilityservice.AccessibilityServiceInfo
import android.view.View
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.offline.DownloadLocalState
import blue.mariner.mariner.core.offline.DownloadServerStatus
import blue.mariner.mariner.visual.captureContent
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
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
    private var host: View? = null

    private fun loaded(
        options: DownloadOptionsContent = optionsMapper.map(sampleDownloadOptions())
    ) = arrival.copy(state = DownloadOptionsState.Loaded(options))

    private fun showOptions(initial: DownloadOptionsUiState) {
        showOptions { initial }
    }

    private fun showOptions(state: () -> DownloadOptionsUiState) {
        show {
            host = LocalView.current
            Surface(color = MarinerPalette.Background) {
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
    }

    @Test
    @Config(qualifiers = "en-w360dp-h512dp")
    fun `one quality and format fit above the prepared action without scrolling`() {
        val sample = sampleDownloadOptions()
        val options = optionsMapper.map(
            sampleDownloadOptions(tiers = sample.tiers.take(1), codecs = sample.codecs.take(1))
        )
        showOptions(loaded(options))
        val codec = description(
            R.string.downloads_optionsSelectCodec,
            options.codecs.single().label
        )
            .assertIsDisplayed().assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode()
        val submit = text(R.string.downloads_optionsSubmit).assertIsDisplayed().fetchSemanticsNode()
        assertEquals(codec.size.height.toFloat(), codec.boundsInRoot.height, 1f)
        assertTrue(codec.boundsInRoot.bottom <= submit.boundsInRoot.top)
    }

    @Test
    @Config(qualifiers = "en-w360dp-h512dp")
    fun `prepared download stays fully visible while reviewing format on a small phone`() {
        showOptions(loaded())
        val submit = text(R.string.downloads_optionsSubmit)
        val initial = submit.assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        text(R.string.downloads_optionsCodecs).performScrollTo().assertIsDisplayed()
        assertEquals(initial, submit.fetchSemanticsNode().boundsInRoot)
        submit.clickTouchTarget()
        assertEquals(1, submits)
    }

    @Test
    @Config(qualifiers = "en-w390dp-h844dp")
    fun `mode labels expose the current choice on Android and in Compose`() {
        val manager = shadowOf(context.getSystemService(AccessibilityManager::class.java))
        manager.setEnabled(true)
        manager.setEnabledAccessibilityServiceList(listOf(AccessibilityServiceInfo()))
        try {
            val options = optionsMapper.map(sampleDownloadOptions())
            val mode = mutableStateOf(options.mode)
            showOptions { loaded(options.copy(mode = mode.value)) }
            text(R.string.downloads_prepared).assertIsDisplayed()
            composeRule.captureContent(File("build/outputs/downloads-previews/options.png"), 10)
            fun checkChoice(id: Int, selected: Boolean) {
                val row = text(id)
                if (selected) row.assertIsSelected() else row.assertIsNotSelected()
                val node = row.fetchSemanticsNode()
                val provider = requireNotNull(host?.accessibilityNodeProvider)
                val info = requireNotNull(provider.createAccessibilityNodeInfo(node.id))
                assertEquals(context.getString(id), info.text?.toString())
                assertEquals("android.widget.RadioButton", info.className)
                if (!selected) assertTrue(info.isClickable)
                assertTrue(info.isCheckable)
                val expected = if (selected) {
                    AccessibilityNodeInfo.CHECKED_STATE_TRUE
                } else {
                    AccessibilityNodeInfo.CHECKED_STATE_FALSE
                }
                assertEquals(expected, info.getChecked())
            }
            checkChoice(R.string.downloads_prepared, true)
            checkChoice(R.string.downloads_original, false)
            val original = text(R.string.downloads_original).fetchSemanticsNode()
            composeRule.runOnIdle {
                val provider = requireNotNull(host?.accessibilityNodeProvider)
                assertTrue(
                    provider.performAction(original.id, AccessibilityNodeInfo.ACTION_CLICK, null)
                )
            }
            composeRule.runOnIdle { mode.value = selectedModes.single() }
            checkChoice(R.string.downloads_original, true)
            checkChoice(R.string.downloads_prepared, false)
            text(R.string.downloads_saveOriginal).assertIsDisplayed()
            text(R.string.downloads_prepared).clickTouchTarget()
            composeRule.runOnIdle { mode.value = selectedModes.last() }
            checkChoice(R.string.downloads_prepared, true)
            checkChoice(R.string.downloads_original, false)
            text(R.string.downloads_optionsSubmit).assertIsDisplayed()
        } finally {
            manager.setEnabledAccessibilityServiceList(emptyList())
            manager.setEnabled(false)
        }
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w320dp-h640dp", fontScale = 2f)
    fun `double size Arabic mode choices and original save remain reachable`() {
        val options = optionsMapper.map(sampleDownloadOptions())
        val mode = mutableStateOf(options.mode)
        showOptions { loaded(options.copy(mode = mode.value)) }
        text(R.string.downloads_prepared).assertIsDisplayed().assertIsSelected()
        composeRule.captureContent(File("build/outputs/downloads-previews/optionsRTL.png"), 10)
        text(R.string.downloads_original).performScrollTo().clickTouchTarget()
        composeRule.runOnIdle { mode.value = selectedModes.single() }
        text(R.string.downloads_original).assertIsSelected()
        text(R.string.downloads_optionsSubmit).assertDoesNotExist()
        text(
            R.string.downloads_saveOriginal
        ).performScrollTo().assertIsDisplayed().clickTouchTarget()
        assertEquals(1, submits)
        composeRule.captureContent(File("build/outputs/downloads-previews/originalRTL.png"), 10)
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
    @Config(qualifiers = "en-w360dp-h512dp")
    fun `submit failure at top immediately shows error and retry`() {
        checkSubmitFailure()
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w320dp-h512dp", fontScale = 2f)
    fun `submit failure immediately shows error and retry with double size Arabic`() {
        checkSubmitFailure(scrollToSubmit = true)
    }

    private fun checkSubmitFailure(scrollToSubmit: Boolean = false) {
        val message = context.getString(R.string.downloads_errorFailed)
        val state = mutableStateOf(loaded())
        showOptions { state.value }
        val submit = text(R.string.downloads_optionsSubmit)
        if (scrollToSubmit) submit.performScrollTo()
        submit.assertIsDisplayed().performTouchInput { click() }
        composeRule.runOnIdle {
            assertEquals(1, submits)
            state.value = state.value.copy(isSubmitting = true)
        }
        text(R.string.downloads_optionsSubmit).assertIsNotEnabled()
        composeRule.runOnIdle {
            state.value = state.value.copy(isSubmitting = false, submitError = message)
        }
        val error = text(R.string.downloads_errorFailed).assertIsDisplayed().fetchSemanticsNode()
        assertEquals(error.size.height.toFloat(), error.boundsInRoot.height, 1f)
        assertEquals(LiveRegionMode.Polite, error.config[SemanticsProperties.LiveRegion])
        val retry = text(R.string.common_tryAgain).assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        val node = retry.fetchSemanticsNode()
        assertEquals(node.size.height.toFloat(), node.boundsInRoot.height, 1f)
        submit.assertDoesNotExist()
        retry.performTouchInput { click() }
        composeRule.runOnIdle { assertEquals(2, submits) }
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
