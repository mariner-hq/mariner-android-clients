package blue.mariner.mariner.downloads

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.visual.assertRegionPopulated
import blue.mariner.mariner.visual.captureContent
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
internal class DownloadsPreviewTest : DownloadsShellFixture() {
    private val harborActions = listOf(
        playDescription(harborTitle),
        detailsDescription(harborTitle)
    )

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders populated phone downloads full shell preview`() {
        setDownloadsPreview({ previewDownloadsPopulatedState() })
        val image = capturePreview("downloads_phone_populated.png", minDistinctColors = 10)
        assertPopulatedRowsAndActions(
            image = image,
            label = "populated phone",
            minimumCards = 4,
            actionDescriptions = harborActions
        )
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders mixed progress phone downloads full shell preview`() {
        setDownloadsPreview({ previewDownloadsMixedState() })
        val image = capturePreview("downloads_phone_mixed_progress.png", minDistinctColors = 10)
        assertPopulatedRowsAndActions(
            image = image,
            label = "mixed phone",
            minimumCards = 2,
            actionDescriptions = listOf(
                cancelSaveDescription(ferryTitle)
            )
        )
        assertNodePopulated(image, "downloads-summary", "mixed phone summary")
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders phone details expandable preview`() {
        setDownloadsPreview(
            stateFactory = { previewDownloadsPopulatedState() },
            initialDetailsItemId = "ready-0"
        )
        val image = capturePreview("downloads_phone_details.png", minDistinctColors = 10)
        assertPopulatedRowsAndActions(
            image = image,
            label = "details phone",
            minimumCards = 1,
            actionDescriptions = listOf(playDescription(harborTitle))
        )
        assertNodePopulated(image, "download-details-panel", "details panel")
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders empty phone downloads full shell preview`() {
        setDownloadsPreview({ DownloadsUiState(content = DownloadsContentState.Empty) })
        val image = capturePreview("downloads_phone_empty.png", minDistinctColors = 6)
        assertNodePopulated(image, "downloads-empty-state", "empty state")
        assertVisibleTextPopulated(
            image,
            context.getString(R.string.downloads_emptyTitle),
            "empty state title"
        )
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders error phone downloads full shell preview`() {
        setDownloadsPreview({ previewDownloadsErrorState() })
        val image = capturePreview("downloads_phone_error.png", minDistinctColors = 6)
        assertNodePopulated(image, "downloads-error-state", "error state")
        assertVisibleTextPopulated(
            image,
            context.getString(R.string.errors_offline),
            "error state message"
        )
        assertRetryAction(image, "error state")
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders pending deletion phone downloads full shell preview`() {
        setDownloadsPreview({ previewDownloadsPendingDeletionState() })
        val image = capturePreview("downloads_phone_pending_deletion.png", minDistinctColors = 6)
        assertNodePopulated(image, "downloads-pending-deletion-state", "pending deletion state")
        assertRetryAction(image, "pending deletion state")
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `renders compact landscape downloads full shell with insets preview`() {
        setDownloadsPreview({ previewDownloadsMixedState() })
        val image = capturePreview("downloads_compact_landscape_insets.png", minDistinctColors = 8)
        assertPopulatedRowsAndActions(
            image = image,
            label = "compact landscape",
            minimumCards = 1,
            actionDescriptions = emptyList()
        )
        assertNodePopulated(image, "downloads-summary", "compact landscape summary")
    }

    @Test
    @Config(qualifiers = "en-w600dp-h960dp")
    fun `renders tablet portrait downloads full shell preview`() {
        setDownloadsPreview({ previewDownloadsPopulatedState() })
        val image = capturePreview(
            "downloads_tablet_portrait_populated.png",
            minDistinctColors = 10
        )
        assertPopulatedRowsAndActions(
            image = image,
            label = "tablet portrait",
            minimumCards = 4,
            actionDescriptions = harborActions
        )
    }

    @Test
    @Config(qualifiers = "en-w960dp-h600dp")
    fun `renders wide tablet downloads full shell preview`() {
        setDownloadsPreview({ previewDownloadsPopulatedState() })
        val image = capturePreview("downloads_wide_tablet_populated.png", minDistinctColors = 8)
        assertPopulatedRowsAndActions(
            image = image,
            label = "wide tablet",
            minimumCards = 4,
            actionDescriptions = harborActions
        )
        assertNodePopulated(image, "downloads-summary", "wide tablet summary")
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp", fontScale = 2f)
    fun `renders Arabic RTL phone preview at 200 percent text`() {
        setDownloadsPreview(
            stateFactory = { previewDownloadsMixedState(arabic = true) },
            rtl = true,
            fontScale = 2f
        )
        val image = capturePreview(
            "downloads_phone_rtl_arabic_text_200.png",
            minDistinctColors = 8
        )
        assertPopulatedRowsAndActions(
            image = image,
            label = "Arabic RTL 200",
            minimumCards = 1,
            actionDescriptions = emptyList()
        )
    }

    private fun setDownloadsPreview(
        stateFactory: @Composable () -> DownloadsUiState,
        rtl: Boolean = false,
        fontScale: Float = 1f,
        initialDetailsItemId: String? = null
    ) {
        setShell {
            val state = stateFactory()
            WithFontScale(fontScale) {
                DownloadsPreviewShell(
                    state = state,
                    rtl = rtl,
                    initialDetailsItemId = initialDetailsItemId
                )
            }
        }
    }

    private fun capturePreview(name: String, minDistinctColors: Int): Bitmap =
        composeRule.captureContent(
            File("build/outputs/downloads-previews", name),
            minDistinctColors
        )

    private fun assertPopulatedRowsAndActions(
        image: Bitmap,
        label: String,
        minimumCards: Int,
        actionDescriptions: List<String>
    ) {
        val cards = composeRule.onAllNodesWithTag("download-item-card")
            .fetchSemanticsNodes()
        assertTrue(
            "$label must render at least $minimumCards populated rows: ${cards.size}",
            cards.size >= minimumCards
        )
        cards.take(minimumCards).forEachIndexed { index, node ->
            val bounds = node.boundsInRoot
            val rowLabel = "$label row $index"
            assertFullyVisible(bounds, image, rowLabel)
            assertRegionPopulated(image, bounds, rowLabel)
        }
        actionDescriptions.forEach { description ->
            val action = composeRule.onNodeWithContentDescription(description)
            assertAction(image, action, "$label action $description")
        }
    }

    private fun assertNodePopulated(image: Bitmap, tag: String, label: String) {
        val bounds = composeRule.onNodeWithTag(tag)
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertFullyVisible(bounds, image, label)
        assertRegionPopulated(image, bounds, label)
    }

    private fun assertVisibleTextPopulated(image: Bitmap, text: String, label: String) {
        val bounds = composeRule.onNodeWithText(text)
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertFullyVisible(bounds, image, label)
        assertRegionPopulated(image, bounds, label)
    }

    private fun assertRetryAction(image: Bitmap, label: String) {
        val retry = composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
        assertAction(image, retry, "$label retry")
    }

    private fun assertAction(image: Bitmap, action: SemanticsNodeInteraction, label: String) {
        val bounds = action
            .assertIsDisplayed()
            .assertHasClickAction()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .assertWidthIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        val minimumTargetPx = MarinerSpacing.minTouchTarget.value * density
        assertTrue(
            "$label actual ${bounds.width}x${bounds.height}px " +
                "must be at least ${minimumTargetPx}px",
            bounds.width >= minimumTargetPx - 0.5f &&
                bounds.height >= minimumTargetPx - 0.5f
        )
        assertFullyVisible(bounds, image, label)
        assertRegionPopulated(image, bounds, label)
    }

    private fun assertFullyVisible(bounds: Rect, image: Bitmap, label: String) {
        assertTrue(
            "$label must be fully visible inside capture: $bounds",
            bounds.left >= -0.5f &&
                bounds.top >= -0.5f &&
                bounds.right <= image.width + 0.5f &&
                bounds.bottom <= image.height + 0.5f
        )
    }
}
