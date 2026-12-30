package blue.mariner.mariner.home

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.design.MarinerThemeSnapshot
import blue.mariner.mariner.visual.awaitContentDraw
import blue.mariner.mariner.visual.contrastRatio
import blue.mariner.mariner.visual.productionThemes
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.After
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
class HomeContrastRegressionTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val density: Float = context.resources.displayMetrics.density
    private val recorded = LinkedHashMap<String, Map<String, Any>>()

    @After
    fun reset() {
        MarinerThemeRuntime.reset()
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp")
    fun `rendered home resume details and play icon meet contrast across production themes`() {
        val content = HomeContent(
            hasLibraries = true,
            continueWatching = listOf(
                resumeCard(
                    id = "resume-1",
                    title = "The Silent Orbit",
                    subtitle = "2024",
                    progress = 0.35f,
                    positionSeconds = 42.0,
                    durationSeconds = 120.0
                )
            ),
            upNext = listOf(
                HomeCard(
                    id = "next-1",
                    title = "The Last Lighthouse",
                    subtitle = "2023",
                    destination = HomeCardDestination.Item
                )
            )
        )
        setHome(content)

        for ((name, snapshot) in productionThemes()) {
            applyTheme(snapshot)
            val resume = measureCapsule(
                name = "$name resume",
                tag = "home-spotlight-play",
                label = context.getString(R.string.home_resume),
                brandContainer = true,
                requireIcon = true
            )
            assertTrue(
                "$name resume target height ${resume.capsule.height}",
                resume.capsule.height >= MarinerSpacing.minTouchTarget.value * density - 1f
            )
            measureCapsule(
                name = "$name details",
                tag = "home-spotlight-details",
                label = context.getString(R.string.detail_details),
                brandContainer = false,
                requireIcon = true
            )
        }
        writeMetrics("measurements-contrast-home.json")
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp")
    fun `rendered featured show primary details action meets contrast across production themes`() {
        val content = HomeContent(
            hasLibraries = true,
            featured = listOf(
                HomeCard(
                    id = "show-1",
                    title = "Harbor Chronicles",
                    subtitle = "2024",
                    destination = HomeCardDestination.Show
                )
            )
        )
        setHome(content)

        for ((name, snapshot) in productionThemes()) {
            applyTheme(snapshot)
            measureCapsule(
                name = "$name featured details",
                tag = "home-spotlight-details",
                label = context.getString(R.string.detail_details),
                brandContainer = true,
                requireIcon = true
            )
        }
        writeMetrics("measurements-contrast-featured-details.json")
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp")
    fun `rendered party action and loading state meet contrast across production themes`() {
        var busy by mutableStateOf(false)
        val invite = HomeTogetherInvite(
            itemId = "movie-1",
            title = "Arrival",
            subtitle = "2016",
            source = HomeTogetherSource.Featured
        )
        val content = HomeContent(
            hasLibraries = true,
            libraries = listOf(
                HomeLibraryUi(
                    id = "lib-1",
                    name = "Movies",
                    type = "movie",
                    typeLabel = context.getString(R.string.home_libraryTypeMovie),
                    itemCount = 12,
                    itemCountLabel = context.getString(R.string.common_itemCount, 12)
                )
            )
        )
        composeRule.setContent {
            MarinerTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MarinerPalette.Background)
                ) {
                    HomeScreen(
                        state = HomeUiState(
                            displayName = "Alex",
                            state = HomeState.Loaded(content),
                            partyInvite = invite,
                            partyInviteBusy = busy
                        ),
                        onRetry = {},
                        onRefresh = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        for ((name, snapshot) in productionThemes()) {
            applyTheme(snapshot)
            composeRule.runOnUiThread { busy = false }
            composeRule.waitForIdle()
            measureCapsule(
                name = "$name party start",
                tag = "home-party-invite-action",
                label = context.getString(R.string.party_startParty),
                brandContainer = true,
                requireIcon = true
            )
            composeRule.runOnUiThread { busy = true }
            composeRule.waitForIdle()
            measureCapsule(
                name = "$name party loading",
                tag = "home-party-invite-action",
                label = context.getString(R.string.party_startingParty),
                brandContainer = false,
                requireIcon = true,
                expectedContainer = MarinerPalette.SurfaceContainerHigh
            )
        }
        writeMetrics("measurements-contrast-party.json")
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp")
    fun `rendered disabled accent action meets contrast across themes`() {
        composeRule.setContent {
            MarinerTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MarinerPalette.Background)
                ) {
                    HomeAccentCapsule(
                        text = context.getString(R.string.home_resume),
                        onClick = {},
                        enabled = false,
                        modifier = Modifier
                            .testTag("disabled-accent-capsule")
                            .align(androidx.compose.ui.Alignment.Center),
                        leadingIcon = { tint -> HomePlayIcon(tint = tint) }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        for ((name, snapshot) in productionThemes()) {
            applyTheme(snapshot)
            measureCapsule(
                name = "$name disabled accent",
                tag = "disabled-accent-capsule",
                label = context.getString(R.string.home_resume),
                brandContainer = false,
                requireIcon = true,
                expectedContainer = MarinerPalette.SurfaceContainerHigh
            )
        }
        writeMetrics("measurements-contrast-disabled.json")
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w360dp-h640dp", fontScale = 2f)
    fun `rendered Arabic 200 percent resume and details meet contrast across production themes`() {
        val content = HomeContent(
            hasLibraries = true,
            continueWatching = listOf(
                resumeCard(
                    id = "resume-ar",
                    title = "المدار الصامت",
                    subtitle = "٢٠٢٤",
                    progress = 0.42f,
                    positionSeconds = 1512.0,
                    durationSeconds = 3600.0
                )
            )
        )
        composeRule.setContent {
            MarinerTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MarinerPalette.Background)
                ) {
                    CompositionLocalProvider(
                        LocalLayoutDirection provides LayoutDirection.Rtl
                    ) {
                        HomeScreen(
                            state = HomeUiState(
                                displayName = "أليكس",
                                state = HomeState.Loaded(content)
                            ),
                            onRetry = {},
                            onRefresh = {}
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot

        for ((name, snapshot) in productionThemes()) {
            applyTheme(snapshot)
            composeRule.onNodeWithTag("home-spotlight-play")
                .performScrollTo()
                .assertIsDisplayed()
                .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            val resume = measureCapsule(
                name = "$name Arabic resume",
                tag = "home-spotlight-play",
                label = context.getString(R.string.home_resume),
                brandContainer = true,
                requireIcon = true
            )
            assertTrue(
                "$name Arabic resume escapes root: ${resume.capsule} vs $root",
                resume.capsule.left >= root.left - 1f &&
                    resume.capsule.right <= root.right + 1f
            )
            composeRule.onNodeWithTag("home-spotlight-details")
                .performScrollTo()
                .assertIsDisplayed()
                .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            val details = measureCapsule(
                name = "$name Arabic details",
                tag = "home-spotlight-details",
                label = context.getString(R.string.detail_details),
                brandContainer = false,
                requireIcon = true
            )
            assertTrue(
                "$name Arabic details escapes root: ${details.capsule} vs $root",
                details.capsule.left >= root.left - 1f &&
                    details.capsule.right <= root.right + 1f
            )
        }
        writeMetrics("measurements-contrast-arabic.json")
    }

    private fun setHome(content: HomeContent) {
        composeRule.setContent {
            MarinerTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MarinerPalette.Background)
                ) {
                    HomeScreen(
                        state = HomeUiState(
                            displayName = "Alex",
                            state = HomeState.Loaded(content)
                        ),
                        onRetry = {},
                        onRefresh = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun resumeCard(
        id: String,
        title: String,
        subtitle: String,
        progress: Float,
        positionSeconds: Double,
        durationSeconds: Double
    ): HomeCard = HomeCard(
        id = id,
        title = title,
        subtitle = subtitle,
        progress = progress,
        hasArtwork = false,
        destination = HomeCardDestination.Item,
        canStartParty = true,
        durationSeconds = durationSeconds,
        positionSeconds = positionSeconds
    )

    private fun applyTheme(snapshot: MarinerThemeSnapshot) {
        composeRule.runOnUiThread {
            MarinerThemeRuntime.apply(snapshot, cache = false)
        }
        composeRule.waitForIdle()
    }

    private fun measureCapsule(
        name: String,
        tag: String,
        label: String,
        brandContainer: Boolean,
        requireIcon: Boolean,
        expectedContainer: Color? = null
    ): CapsuleMeasurement {
        composeRule.awaitContentDraw()
        val capsuleNode = composeRule.onNodeWithTag(tag).fetchSemanticsNode()
        val capsule = capsuleNode.boundsInRoot
        val textBounds = composeRule.onNodeWithText(label, useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        val bitmap = composeRule.onNodeWithTag(tag)
            .captureToImage()
            .asAndroidBitmap()
        val background = dominantOpaqueColor(bitmap)
        val expected = expectedContainer ?: if (brandContainer) {
            MarinerPalette.PortLightActionContainer
        } else {
            null
        }
        if (expected != null) {
            assertColorClose("$name capsule background", expected, background)
        }
        if (brandContainer) {
            val paletteContrast = contrastRatio(
                MarinerPalette.PortLightActionContent,
                MarinerPalette.PortLightActionContainer
            )
            assertTrue(
                "$name palette brand contrast $paletteContrast",
                paletteContrast >= MIN_TEXT_CONTRAST
            )
        }
        val scaleX = bitmap.width / capsule.width.coerceAtLeast(1f)
        val scaleY = bitmap.height / capsule.height.coerceAtLeast(1f)
        val textLeft = ((textBounds.left - capsule.left) * scaleX).roundToInt()
            .coerceIn(0, bitmap.width - 1)
        val textTop = ((textBounds.top - capsule.top) * scaleY).roundToInt()
            .coerceIn(0, bitmap.height - 1)
        val textRight = ((textBounds.right - capsule.left) * scaleX).roundToInt()
            .coerceIn(textLeft + 1, bitmap.width)
        val textBottom = ((textBounds.bottom - capsule.top) * scaleY).roundToInt()
            .coerceIn(textTop + 1, bitmap.height)
        val backgroundArgb = background.toArgbInt()
        val text = regionContrast(
            bitmap = bitmap,
            background = background,
            backgroundArgb = backgroundArgb,
            left = textLeft,
            top = textTop,
            right = textRight,
            bottom = textBottom,
            minimum = MIN_TEXT_CONTRAST
        )
        assertTrue(
            "$name label contrast max=${text.maxContrast} pixels=${text.legiblePixels}",
            text.maxContrast >= MIN_TEXT_CONTRAST
        )
        assertTrue(
            "$name label legible pixels=${text.legiblePixels}",
            text.legiblePixels >= 8
        )
        val bandTop = (bitmap.height * 0.25f).roundToInt()
            .coerceIn(0, bitmap.height - 1)
        val bandBottom = (bitmap.height * 0.75f).roundToInt()
            .coerceIn(bandTop + 1, bitmap.height)
        var iconMax = 0f
        var iconPixels = 0
        for (y in bandTop until bandBottom) {
            for (x in 0 until bitmap.width) {
                val inText = x >= textLeft - 1 &&
                    x <= textRight &&
                    y >= textTop - 1 &&
                    y <= textBottom
                if (inText) continue
                val pixel = bitmap.getPixel(x, y)
                if (android.graphics.Color.alpha(pixel) < 250) continue
                if (pixel == backgroundArgb) continue
                val ratio = contrastRatio(Color(pixel), background)
                if (ratio > iconMax) iconMax = ratio
                if (ratio >= MIN_ICON_CONTRAST) iconPixels += 1
            }
        }
        if (requireIcon) {
            assertTrue(
                "$name icon contrast max=$iconMax pixels=$iconPixels",
                iconMax >= MIN_ICON_CONTRAST
            )
            assertTrue(
                "$name icon legible pixels=$iconPixels",
                iconPixels >= 4
            )
        }
        recorded[name] = linkedMapOf(
            "background_rgb" to background.toRgbString(),
            "text_contrast" to text.maxContrast.toDouble(),
            "text_legible_pixels" to text.legiblePixels,
            "icon_contrast" to iconMax.toDouble(),
            "icon_legible_pixels" to iconPixels,
            "bounds_px" to listOf(
                capsule.left,
                capsule.top,
                capsule.right,
                capsule.bottom
            )
        )
        return CapsuleMeasurement(
            capsule = capsule,
            background = background,
            textContrast = text.maxContrast,
            textPixels = text.legiblePixels,
            iconContrast = iconMax,
            iconPixels = iconPixels
        )
    }

    private fun Color.toRgbString(): String {
        val red = (red * 255f).roundToInt().coerceIn(0, 255)
        val green = (green * 255f).roundToInt().coerceIn(0, 255)
        val blue = (blue * 255f).roundToInt().coerceIn(0, 255)
        return "[$red, $green, $blue]"
    }

    private fun writeMetrics(name: String) {
        val directory = File("build/outputs/home-previews").apply { mkdirs() }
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

    private fun dominantOpaqueColor(bitmap: Bitmap): Color {
        val counts = HashMap<Int, Int>()
        for (y in 0 until bitmap.height) {
            for (x in 0 until bitmap.width) {
                val pixel = bitmap.getPixel(x, y)
                if (android.graphics.Color.alpha(pixel) < 250) continue
                counts[pixel] = (counts[pixel] ?: 0) + 1
            }
        }
        val dominant = counts.maxByOrNull { it.value }?.key
            ?: error("Rendered capsule has no opaque pixels")
        return Color(dominant)
    }

    private fun regionContrast(
        bitmap: Bitmap,
        background: Color,
        backgroundArgb: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        minimum: Float
    ): RegionContrast {
        var maxContrast = 0f
        var legible = 0
        for (y in top until bottom) {
            for (x in left until right) {
                val pixel = bitmap.getPixel(x, y)
                if (android.graphics.Color.alpha(pixel) < 250) continue
                if (pixel == backgroundArgb) continue
                val ratio = contrastRatio(Color(pixel), background)
                if (ratio > maxContrast) maxContrast = ratio
                if (ratio >= minimum) legible += 1
            }
        }
        return RegionContrast(maxContrast = maxContrast, legiblePixels = legible)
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

    private data class CapsuleMeasurement(
        val capsule: androidx.compose.ui.geometry.Rect,
        val background: Color,
        val textContrast: Float,
        val textPixels: Int,
        val iconContrast: Float,
        val iconPixels: Int
    )

    private data class RegionContrast(val maxContrast: Float, val legiblePixels: Int)

    private companion object {
        const val MIN_TEXT_CONTRAST = 4.5f
        const val MIN_ICON_CONTRAST = 3f
    }
}
