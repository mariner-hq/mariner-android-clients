package blue.mariner.mariner.accessibility

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.design.MarinerThemeSnapshot
import blue.mariner.mariner.core.playback.PlaybackSubtitleTrack
import blue.mariner.mariner.core.playback.party.PartyState
import blue.mariner.mariner.downloads.DownloadActionButton
import blue.mariner.mariner.downloads.DownloadActionTone
import blue.mariner.mariner.downloads.DownloadItemCard
import blue.mariner.mariner.downloads.DownloadItemUi
import blue.mariner.mariner.downloads.DownloadOptionRow
import blue.mariner.mariner.downloads.DownloadStatus
import blue.mariner.mariner.party.PartyBadge
import blue.mariner.mariner.party.PartyChatUiState
import blue.mariner.mariner.party.PartyLivePhase
import blue.mariner.mariner.party.PartyLiveScreen
import blue.mariner.mariner.party.PartyLiveUiState
import blue.mariner.mariner.party.PartySharedSubtitleUiState
import blue.mariner.mariner.party.PartySubtitleDiscoveryPhase
import blue.mariner.mariner.party.samplePartyDetail
import blue.mariner.mariner.visual.contrastRatio
import blue.mariner.mariner.visual.productionThemes
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Rendered contrast and measurement coverage for the Downloads actions and
 * party accent surfaces that share the resolved Port Light semantic tokens.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-w411dp-h891dp-320dpi")
class MobileActionContrastTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val density: Float = context.resources.displayMetrics.density
    private val recorded = LinkedHashMap<String, Map<String, Any>>()

    @Before
    fun setUp() {
        recorded.clear()
        MarinerThemeRuntime.reset()
    }

    @After
    fun reset() {
        MarinerThemeRuntime.reset()
    }

    @Test
    fun `downloads actions and accent states meet contrast across production themes`() {
        composeRule.setContent {
            MarinerTheme {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MarinerPalette.Background)
                        .padding(MarinerSpacing.lg),
                    verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
                ) {
                    Tagged("downloads-primary") {
                        DownloadActionButton(
                            text = "Play",
                            icon = MarinerIcon.Play,
                            onClick = {},
                            tone = DownloadActionTone.Primary
                        )
                    }
                    Tagged("downloads-disabled") {
                        DownloadActionButton(
                            text = "Play",
                            icon = MarinerIcon.Play,
                            onClick = {},
                            tone = DownloadActionTone.Primary,
                            enabled = false
                        )
                    }
                    Tagged("downloads-busy-card", background = MarinerPalette.Background) {
                        DownloadItemCard(
                            item = busyItem(),
                            busy = true,
                            compactHeight = false,
                            accessible = false,
                            expanded = false,
                            onCancel = {},
                            onRetry = {},
                            onDelete = {},
                            onDetails = {},
                            onPlayLocal = {}
                        )
                    }
                    Tagged("downloads-ready-card", background = MarinerPalette.Background) {
                        DownloadItemCard(
                            item = readyItem(),
                            busy = false,
                            compactHeight = false,
                            accessible = false,
                            expanded = false,
                            onCancel = {},
                            onRetry = {},
                            onDelete = {},
                            onDetails = {},
                            onPlayLocal = {}
                        )
                    }
                    Tagged("downloads-selected-option") {
                        DownloadOptionRow(
                            label = "1080p",
                            details = "1080p H.264",
                            selected = true,
                            enabled = true,
                            selectDescription = "Select 1080p",
                            onClick = {}
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        val busyLabel = context.getString(R.string.downloads_busy)
        val readyLabel = context.getString(R.string.downloads_statusReady)

        for ((name, snapshot) in productionThemes()) {
            applyTheme(snapshot)
            measureText(
                name = "$name downloads primary",
                tag = "downloads-primary",
                label = "Play",
                expectedBackground = MarinerPalette.PortLightActionContainer
            )
            measureIcon(
                name = "$name downloads primary icon",
                tag = "downloads-primary",
                label = "Play",
                expectedBackground = MarinerPalette.PortLightActionContainer
            )
            measureText(
                name = "$name downloads disabled",
                tag = "downloads-disabled",
                label = "Play",
                expectedBackground = MarinerPalette.SurfaceContainerLow
            )
            measureIcon(
                name = "$name downloads disabled icon",
                tag = "downloads-disabled",
                label = "Play",
                expectedBackground = MarinerPalette.SurfaceContainerLow
            )
            measureText(
                name = "$name downloads busy",
                tag = "downloads-busy-card",
                label = busyLabel,
                expectedBackground = MarinerPalette.Background
            )
            measureIconLeftOfLabel(
                name = "$name downloads busy spinner",
                tag = "downloads-busy-card",
                label = busyLabel,
                expectedBackground = MarinerPalette.Background,
                leadingWindowDp = 28f
            )
            measureText(
                name = "$name downloads ready",
                tag = "downloads-ready-card",
                label = readyLabel,
                expectedBackground = MarinerPalette.Background
            )
            measureIconLeftOfLabel(
                name = "$name downloads ready icon",
                tag = "downloads-ready-card",
                label = readyLabel,
                expectedBackground = MarinerPalette.Background,
                leadingWindowDp = 24f
            )
            measureBackground(
                name = "$name downloads selected option",
                tag = "downloads-selected-option",
                expectedBackground = MarinerPalette.SurfaceContainerHigh
            )
            measureIconLeftOfLabel(
                name = "$name downloads selected radio",
                tag = "downloads-selected-option",
                label = "1080p",
                expectedBackground = MarinerPalette.SurfaceContainerHigh,
                leadingWindowDp = 64f
            )
            captureProof(
                directory = "build/outputs/action-contrast-previews",
                name = "downloads_states_$name.png",
                tag = "downloads-primary"
            )
        }
        writeMetrics("measurements-mobile-downloads.json")
    }

    @Test
    fun `party live badge meets contrast across production themes`() {
        composeRule.setContent {
            MarinerTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MarinerPalette.Background)
                        .padding(MarinerSpacing.lg)
                ) {
                    Tagged("party-live-badge") {
                        PartyBadge(live = true)
                    }
                }
            }
        }
        composeRule.waitForIdle()
        val liveLabel = context.getString(R.string.party_live)
        for ((name, snapshot) in productionThemes()) {
            applyTheme(snapshot)
            measureText(
                name = "$name party live badge",
                tag = "party-live-badge",
                label = liveLabel,
                expectedBackground = MarinerPalette.PortLightActionContainer
            )
            captureProof(
                directory = "build/outputs/action-contrast-previews",
                name = "party_badge_$name.png",
                tag = "party-live-badge"
            )
        }
        writeMetrics("measurements-mobile-party-badge.json")
    }

    @Test
    fun `party selected subtitle row meets contrast across production themes`() {
        val track = PlaybackSubtitleTrack(
            id = "pgs-1",
            mediaItemId = "item-1",
            format = "hdmv_pgs_subtitle",
            servable = false,
            burnable = true,
            language = "en",
            title = "English"
        )
        val state = liveState(
            subtitles = PartySharedSubtitleUiState(
                phase = PartySubtitleDiscoveryPhase.Loaded,
                burnableTracks = listOf(track),
                sharedTrackId = "pgs-1",
                effectiveTrackId = "pgs-1"
            )
        )
        composeRule.setContent {
            MarinerTheme {
                PartyLiveScreen(
                    state = state,
                    onRequestLeave = {},
                    onCloseAfterEnd = {},
                    onTogglePlayPause = {},
                    onSeek = {},
                    onSkip = {},
                    onChatDraftChange = {},
                    onSendChat = {},
                    onReaction = {},
                    onChatOpenChange = {},
                    onDismissToast = {},
                    onRetrySubtitles = {},
                    onSelectSubtitle = {},
                    onClearSubtitle = {}
                )
            }
        }
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_settingsTitle)
        ).performClick()
        composeRule.waitForIdle()
        val selectedLabel = context.getString(R.string.playback_subtitlesSelected)
        for ((name, snapshot) in productionThemes()) {
            applyTheme(snapshot)
            measureText(
                name = "$name party selected track",
                tag = null,
                label = "English",
                expectedBackground = MarinerPalette.PortLightActionContainer
            )
            measureText(
                name = "$name party selected label",
                tag = null,
                label = selectedLabel,
                expectedBackground = MarinerPalette.PortLightActionContainer
            )
            captureProof(
                directory = "build/outputs/action-contrast-previews",
                name = "party_selected_$name.png",
                text = selectedLabel
            )
        }
        writeMetrics("measurements-mobile-party-selected.json")
    }

    @Test
    fun `party unread badge meets contrast across production themes`() {
        val state = liveState(chat = PartyChatUiState(unreadCount = 7))
        composeRule.setContent {
            MarinerTheme {
                PartyLiveScreen(
                    state = state,
                    onRequestLeave = {},
                    onCloseAfterEnd = {},
                    onTogglePlayPause = {},
                    onSeek = {},
                    onSkip = {},
                    onChatDraftChange = {},
                    onSendChat = {},
                    onReaction = {},
                    onChatOpenChange = {},
                    onDismissToast = {},
                    onRetrySubtitles = {},
                    onSelectSubtitle = {},
                    onClearSubtitle = {}
                )
            }
        }
        composeRule.waitForIdle()
        for ((name, snapshot) in productionThemes()) {
            applyTheme(snapshot)
            measureText(
                name = "$name party unread badge",
                tag = null,
                label = "7",
                expectedBackground = MarinerPalette.PortLightActionContainer
            )
            captureProof(
                directory = "build/outputs/action-contrast-previews",
                name = "party_unread_$name.png",
                text = "7"
            )
        }
        writeMetrics("measurements-mobile-party-unread.json")
    }

    @Composable
    private fun Tagged(tag: String, background: Color? = null, content: @Composable () -> Unit) {
        val base = Modifier.testTag(tag)
        Box(
            modifier = if (background != null) base.background(background) else base
        ) {
            content()
        }
    }

    private fun busyItem() = DownloadItemUi(
        itemId = "busy",
        downloadId = "download-busy",
        title = "Arrival",
        status = DownloadStatus.Downloading,
        statusLabel = context.getString(R.string.downloads_statusDownloading),
        summary = listOf("1080p"),
        progress = 0.5f,
        canPlayLocal = true
    )

    private fun readyItem() = DownloadItemUi(
        itemId = "ready",
        downloadId = "download-ready",
        title = "Heat",
        status = DownloadStatus.Ready,
        statusLabel = context.getString(R.string.downloads_statusReady),
        summary = listOf("1080p"),
        canPlayLocal = true
    )

    private fun liveState(
        chat: PartyChatUiState = PartyChatUiState(),
        subtitles: PartySharedSubtitleUiState = PartySharedSubtitleUiState()
    ) = PartyLiveUiState(
        partyId = "party-1",
        itemId = "item-1",
        title = "Arrival",
        phase = PartyLivePhase.Ready,
        detail = samplePartyDetail(state = PartyState.Live),
        viewerId = "user-1",
        isPlaying = true,
        isSynced = true,
        watchingCount = 1,
        chat = chat,
        subtitles = subtitles
    )

    private fun measureText(name: String, tag: String?, label: String, expectedBackground: Color) {
        val interaction = if (tag == null) {
            composeRule.onNodeWithText(label, useUnmergedTree = true)
        } else {
            composeRule.onNode(
                hasText(label) and hasAnyAncestor(hasTestTag(tag)),
                useUnmergedTree = true
            )
        }
        val bitmap = interaction.captureToImage().asAndroidBitmap()
        val background = dominantOpaqueColor(bitmap, "$name text")
        assertColorClose("$name background", expectedBackground, background)
        val contrast = regionContrast(
            bitmap = bitmap,
            background = background,
            left = 0,
            top = 0,
            right = bitmap.width,
            bottom = bitmap.height
        )
        assertTrue(
            "$name contrast max=${contrast.maxContrast} pixels=${contrast.legiblePixels}",
            contrast.maxContrast >= MIN_TEXT_CONTRAST
        )
        assertTrue("$name legible pixels=${contrast.legiblePixels}", contrast.legiblePixels >= 4)
        recorded[name] = mapOf(
            "background_rgb" to background.toRgbString(),
            "text_contrast" to contrast.maxContrast.toDouble(),
            "text_legible_pixels" to contrast.legiblePixels
        )
    }

    private fun measureBackground(name: String, tag: String, expectedBackground: Color) {
        val bitmap = composeRule.onNodeWithTag(tag).captureToImage().asAndroidBitmap()
        val background = dominantOpaqueColor(bitmap, "$name background")
        assertColorClose("$name background", expectedBackground, background)
        recorded[name] = mapOf("background_rgb" to background.toRgbString())
    }

    private fun measureIcon(name: String, tag: String, label: String, expectedBackground: Color) {
        val node = composeRule.onNodeWithTag(tag)
        val bounds = node.fetchSemanticsNode().boundsInRoot
        val bitmap = node.captureToImage().asAndroidBitmap()
        val labelBounds = composeRule.onNode(
            hasText(label) and hasAnyAncestor(hasTestTag(tag)),
            useUnmergedTree = true
        ).fetchSemanticsNode().boundsInRoot
        val scaleX = bitmap.width / bounds.width.coerceAtLeast(1f)
        val scaleY = bitmap.height / bounds.height.coerceAtLeast(1f)
        val textLeft = ((labelBounds.left - bounds.left) * scaleX).roundToInt()
        val textTop = ((labelBounds.top - bounds.top) * scaleY).roundToInt()
        val textRight = ((labelBounds.right - bounds.left) * scaleX).roundToInt()
        val textBottom = ((labelBounds.bottom - bounds.top) * scaleY).roundToInt()
        val background = dominantOpaqueColor(bitmap, "$name icon")
        assertColorClose("$name icon background", expectedBackground, background)
        val bandTop = (bitmap.height * 0.2f).roundToInt().coerceIn(0, bitmap.height - 1)
        val bandBottom = (bitmap.height * 0.8f).roundToInt()
            .coerceIn(bandTop + 1, bitmap.height)
        val icon = regionContrastExcluding(
            bitmap = bitmap,
            background = background,
            left = 0,
            top = bandTop,
            right = bitmap.width,
            bottom = bandBottom,
            excludedLeft = textLeft - 1,
            excludedTop = textTop - 1,
            excludedRight = textRight + 1,
            excludedBottom = textBottom + 1
        )
        assertTrue(
            "$name icon contrast max=${icon.maxContrast} pixels=${icon.legiblePixels}",
            icon.maxContrast >= MIN_ICON_CONTRAST
        )
        assertTrue("$name icon legible pixels=${icon.legiblePixels}", icon.legiblePixels >= 4)
        recorded["$name icon"] = mapOf(
            "background_rgb" to background.toRgbString(),
            "icon_contrast" to icon.maxContrast.toDouble(),
            "icon_legible_pixels" to icon.legiblePixels
        )
    }

    private fun measureIconLeftOfLabel(
        name: String,
        tag: String,
        label: String,
        expectedBackground: Color,
        leadingWindowDp: Float
    ) {
        val node = composeRule.onNodeWithTag(tag)
        val bounds = node.fetchSemanticsNode().boundsInRoot
        val bitmap = node.captureToImage().asAndroidBitmap()
        val labelBounds = composeRule.onNode(
            hasText(label) and hasAnyAncestor(hasTestTag(tag)),
            useUnmergedTree = true
        ).fetchSemanticsNode().boundsInRoot
        val scaleX = bitmap.width / bounds.width.coerceAtLeast(1f)
        val scaleY = bitmap.height / bounds.height.coerceAtLeast(1f)
        val textLeft = ((labelBounds.left - bounds.left) * scaleX).roundToInt()
            .coerceIn(0, bitmap.width - 1)
        val textTop = ((labelBounds.top - bounds.top) * scaleY).roundToInt()
            .coerceIn(0, bitmap.height - 1)
        val textBottom = ((labelBounds.bottom - bounds.top) * scaleY).roundToInt()
            .coerceIn(textTop + 1, bitmap.height)
        val left = (textLeft - leadingWindowDp * density * scaleX).roundToInt()
            .coerceIn(0, textLeft)
        val top = (textTop - 6f * density * scaleY).roundToInt()
            .coerceIn(0, bitmap.height - 1)
        val bottom = (textBottom + 6f * density * scaleY).roundToInt()
            .coerceIn(top + 1, bitmap.height)
        val background = dominantOpaqueColor(bitmap, "$name icon")
        assertColorClose("$name icon background", expectedBackground, background)
        val icon = regionContrast(
            bitmap = bitmap,
            background = background,
            left = left,
            top = top,
            right = (textLeft - 1).coerceAtLeast(left + 1),
            bottom = bottom
        )
        assertTrue(
            "$name icon contrast max=${icon.maxContrast} pixels=${icon.legiblePixels}",
            icon.maxContrast >= MIN_ICON_CONTRAST
        )
        assertTrue("$name icon legible pixels=${icon.legiblePixels}", icon.legiblePixels >= 4)
        recorded["$name icon"] = mapOf(
            "background_rgb" to background.toRgbString(),
            "icon_contrast" to icon.maxContrast.toDouble(),
            "icon_legible_pixels" to icon.legiblePixels
        )
    }

    private fun captureProof(
        directory: String,
        name: String,
        tag: String? = null,
        text: String? = null
    ) {
        val node = when {
            tag != null -> composeRule.onNodeWithTag(tag)
            text != null -> composeRule.onNodeWithText(text, useUnmergedTree = true)
            else -> error("Proof needs a tag or text")
        }
        val image = node.captureToImage().asAndroidBitmap()
        writePng(directory, name, image)
    }

    private fun applyTheme(snapshot: MarinerThemeSnapshot) {
        composeRule.runOnUiThread {
            MarinerThemeRuntime.apply(snapshot, cache = false)
        }
        composeRule.waitForIdle()
    }

    private fun regionContrast(
        bitmap: Bitmap,
        background: Color,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int
    ): RegionContrast {
        var maxContrast = 0f
        var legible = 0
        val backgroundArgb = background.toArgbInt()
        for (y in top until bottom) {
            for (x in left until right) {
                val pixel = bitmap.getPixel(x, y)
                if (android.graphics.Color.alpha(pixel) < 250) continue
                if (pixel == backgroundArgb) continue
                val ratio = contrastRatio(Color(pixel), background)
                if (ratio > maxContrast) maxContrast = ratio
                if (ratio >= MIN_TEXT_CONTRAST) legible += 1
            }
        }
        return RegionContrast(maxContrast = maxContrast, legiblePixels = legible)
    }

    private fun regionContrastExcluding(
        bitmap: Bitmap,
        background: Color,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        excludedLeft: Int,
        excludedTop: Int,
        excludedRight: Int,
        excludedBottom: Int
    ): RegionContrast {
        var maxContrast = 0f
        var legible = 0
        val backgroundArgb = background.toArgbInt()
        for (y in top until bottom) {
            for (x in left until right) {
                if (
                    x >= excludedLeft &&
                    x <= excludedRight &&
                    y >= excludedTop &&
                    y <= excludedBottom
                ) {
                    continue
                }
                val pixel = bitmap.getPixel(x, y)
                if (android.graphics.Color.alpha(pixel) < 250) continue
                if (pixel == backgroundArgb) continue
                val ratio = contrastRatio(Color(pixel), background)
                if (ratio > maxContrast) maxContrast = ratio
                if (ratio >= MIN_ICON_CONTRAST) legible += 1
            }
        }
        return RegionContrast(maxContrast = maxContrast, legiblePixels = legible)
    }

    private fun dominantOpaqueColor(bitmap: Bitmap, label: String): Color {
        val counts = HashMap<Int, Int>()
        for (y in 0 until bitmap.height) {
            for (x in 0 until bitmap.width) {
                val pixel = bitmap.getPixel(x, y)
                if (android.graphics.Color.alpha(pixel) < 250) continue
                counts[pixel] = (counts[pixel] ?: 0) + 1
            }
        }
        val dominant = counts.maxByOrNull { it.value }?.key
            ?: error("$label rendered no opaque pixels")
        return Color(dominant)
    }

    private fun assertColorClose(name: String, expected: Color, actual: Color) {
        val expectedArgb = expected.toArgbInt()
        val actualArgb = actual.toArgbInt()
        val redDelta = abs(((expectedArgb shr 16) and 0xFF) - ((actualArgb shr 16) and 0xFF))
        val greenDelta = abs(((expectedArgb shr 8) and 0xFF) - ((actualArgb shr 8) and 0xFF))
        val blueDelta = abs((expectedArgb and 0xFF) - (actualArgb and 0xFF))
        assertEquals("$name red", 0, redDelta)
        assertEquals("$name green", 0, greenDelta)
        assertEquals("$name blue", 0, blueDelta)
    }

    private fun Color.toArgbInt(): Int {
        val red = (red * 255f).roundToInt().coerceIn(0, 255)
        val green = (green * 255f).roundToInt().coerceIn(0, 255)
        val blue = (blue * 255f).roundToInt().coerceIn(0, 255)
        val alpha = (alpha * 255f).roundToInt().coerceIn(0, 255)
        return (alpha shl 24) or (red shl 16) or (green shl 8) or blue
    }

    private fun Color.toRgbString(): String {
        val red = (red * 255f).roundToInt().coerceIn(0, 255)
        val green = (green * 255f).roundToInt().coerceIn(0, 255)
        val blue = (blue * 255f).roundToInt().coerceIn(0, 255)
        return "[$red, $green, $blue]"
    }

    private fun writePng(directory: String, name: String, image: Bitmap) {
        val folder = File(directory).apply { mkdirs() }
        val file = File(folder, name)
        FileOutputStream(file).use { output ->
            assertTrue(
                "proof $name must encode",
                image.compress(Bitmap.CompressFormat.PNG, 100, output)
            )
        }
        assertTrue("proof $name must exist", file.length() > 0L)
    }

    private fun writeMetrics(name: String) {
        val directory = File("build/outputs/action-contrast-previews").apply { mkdirs() }
        val body = recorded.entries.joinToString(",\n") { (key, values) ->
            val fields = values.entries.joinToString(", ") { (field, value) ->
                val encoded = when (value) {
                    is String -> "\"$value\""
                    else -> value.toString()
                }
                "\"$field\": $encoded"
            }
            "  \"${key.replace("\"", "\\\"")}\": {$fields}"
        }
        File(directory, name).writeText("{\n$body\n}\n")
    }

    private data class RegionContrast(val maxContrast: Float, val legiblePixels: Int)

    private companion object {
        const val MIN_TEXT_CONTRAST = 4.5f
        const val MIN_ICON_CONTRAST = 3f
    }
}
