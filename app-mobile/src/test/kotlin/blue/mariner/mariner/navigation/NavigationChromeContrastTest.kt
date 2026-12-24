package blue.mariner.mariner.navigation

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.design.MarinerThemeSnapshot
import blue.mariner.mariner.visual.contrastRatio
import blue.mariner.mariner.visual.productionThemes
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NavigationChromeContrastTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val density: Float = context.resources.displayMetrics.density

    @After
    fun reset() {
        MarinerThemeRuntime.reset()
    }

    @Before
    fun setUp() {
        MarinerThemeRuntime.reset()
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `rendered full label navigation meets contrast across production themes`() {
        setShell()
        for ((name, snapshot) in productionThemes()) {
            applyTheme(snapshot)
            val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
            val bitmap = captureRootBitmap()
            PrimaryDestination.entries.forEach { destination ->
                val item = composeRule.onNodeWithTag("nav-tab-${destination.name}")
                    .fetchSemanticsNode().boundsInRoot
                val expectedBackground = if (destination == PrimaryDestination.Home) {
                    MarinerPalette.SurfaceContainerHighest
                } else {
                    MarinerPalette.SurfaceContainer
                }
                val background = dominantColorInTopBand(bitmap, root, item)
                assertColorClose(
                    "$name ${destination.name} background",
                    expectedBackground,
                    background
                )
                val label = composeRule.onNodeWithText(
                    labelFor(destination),
                    useUnmergedTree = true
                ).fetchSemanticsNode().boundsInRoot
                val text = regionContrast(bitmap, root, label, background, MIN_TEXT_CONTRAST)
                assertTrue(
                    "$name ${destination.name} label contrast max=${text.maxContrast} " +
                        "pixels=${text.legiblePixels}",
                    text.maxContrast >= MIN_TEXT_CONTRAST && text.legiblePixels >= 4
                )
                val icon = regionContrast(
                    bitmap = bitmap,
                    root = root,
                    region = item,
                    background = background,
                    minimum = MIN_ICON_CONTRAST,
                    exclude = label
                )
                assertTrue(
                    "$name ${destination.name} icon contrast max=${icon.maxContrast} " +
                        "pixels=${icon.legiblePixels}",
                    icon.maxContrast >= MIN_ICON_CONTRAST && icon.legiblePixels >= 4
                )
            }
        }
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w360dp-h640dp", fontScale = 2f)
    fun `rendered RTL icon only title and icons meet contrast across production themes`() {
        setShell(rtl = true, fontScale = 2f)
        for ((name, snapshot) in productionThemes()) {
            applyTheme(snapshot)
            val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
            val bitmap = captureRootBitmap()
            val title = composeRule.onNodeWithTag("primary-navigation-selected-title")
                .fetchSemanticsNode().boundsInRoot
            val titleContrast = regionContrast(
                bitmap = bitmap,
                root = root,
                region = title,
                background = MarinerPalette.Background,
                minimum = MIN_TEXT_CONTRAST
            )
            assertTrue(
                "$name selected title contrast max=${titleContrast.maxContrast} " +
                    "pixels=${titleContrast.legiblePixels}",
                titleContrast.maxContrast >= MIN_TEXT_CONTRAST &&
                    titleContrast.legiblePixels >= 4
            )
            PrimaryDestination.entries.forEach { destination ->
                val item = composeRule.onNodeWithTag("nav-tab-${destination.name}")
                    .fetchSemanticsNode().boundsInRoot
                val expectedBackground = if (destination == PrimaryDestination.Home) {
                    MarinerPalette.SurfaceContainerHighest
                } else {
                    MarinerPalette.SurfaceContainer
                }
                val background = dominantColorInTopBand(bitmap, root, item)
                assertColorClose(
                    "$name ${destination.name} background",
                    expectedBackground,
                    background
                )
                val icon = regionContrast(
                    bitmap = bitmap,
                    root = root,
                    region = item,
                    background = background,
                    minimum = MIN_ICON_CONTRAST
                )
                assertTrue(
                    "$name ${destination.name} icon contrast max=${icon.maxContrast} " +
                        "pixels=${icon.legiblePixels}",
                    icon.maxContrast >= MIN_ICON_CONTRAST && icon.legiblePixels >= 4
                )
            }
        }
    }

    private fun setShell(rtl: Boolean = false, fontScale: Float = 1f) {
        composeRule.setContent {
            val currentDensity = LocalDensity.current
            val content: @Composable () -> Unit = {
                MarinerTheme {
                    DiscoveryShell(
                        state = DiscoveryNavigationState(selected = PrimaryDestination.Home),
                        onSelectTab = {}
                    ) {
                        Box(
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Text("destination content")
                        }
                    }
                }
            }
            CompositionLocalProvider(
                LocalDensity provides Density(currentDensity.density, fontScale)
            ) {
                if (rtl) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                        content()
                    }
                } else {
                    content()
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.runOnUiThread {
            composeRule.activity.window.decorView.requestLayout()
            composeRule.activity.window.decorView.invalidate()
        }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
    }

    private fun labelFor(destination: PrimaryDestination): String = context.getString(
        when (destination) {
            PrimaryDestination.Home -> R.string.home_title
            PrimaryDestination.Search -> R.string.search_title
            PrimaryDestination.Library -> R.string.navigation_library
            PrimaryDestination.Downloads -> R.string.downloads_title
            PrimaryDestination.Account -> R.string.account_title
        }
    )

    private fun applyTheme(snapshot: MarinerThemeSnapshot) {
        composeRule.runOnUiThread {
            MarinerThemeRuntime.apply(snapshot, cache = false)
        }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
    }

    private fun captureRootBitmap(): Bitmap {
        composeRule.waitForIdle()
        return composeRule.onRoot().captureToImage().asAndroidBitmap()
    }

    private fun dominantColorInTopBand(bitmap: Bitmap, root: Rect, bounds: Rect): Color {
        val scaleX = bitmap.width / root.width
        val scaleY = bitmap.height / root.height
        val inset = MarinerSpacing.lg.value * density
        val bandTop = 5f * density
        val bandBottom = 7f * density
        val left = ((bounds.left + inset - root.left) * scaleX).roundToInt()
            .coerceIn(0, bitmap.width - 1)
        val right = ((bounds.right - inset - root.left) * scaleX).roundToInt()
            .coerceIn(left + 1, bitmap.width)
        val top = ((bounds.top + bandTop - root.top) * scaleY).roundToInt()
            .coerceIn(0, bitmap.height - 1)
        val bottom = ((bounds.top + bandBottom - root.top) * scaleY).roundToInt()
            .coerceIn(top + 1, bitmap.height)
        val counts = HashMap<Int, Int>()
        for (y in top until bottom) {
            for (x in left until right) {
                val pixel = bitmap.getPixel(x, y)
                counts[pixel] = (counts[pixel] ?: 0) + 1
            }
        }
        val dominant = counts.maxByOrNull { it.value }?.key
            ?: error("navigation item has no rendered pixels")
        return Color(dominant)
    }

    private fun regionContrast(
        bitmap: Bitmap,
        root: Rect,
        region: Rect,
        background: Color,
        minimum: Float,
        exclude: Rect? = null
    ): ContrastResult {
        val scaleX = bitmap.width / root.width
        val scaleY = bitmap.height / root.height
        val left = ((region.left - root.left) * scaleX).roundToInt().coerceIn(0, bitmap.width - 1)
        val right = ((region.right - root.left) * scaleX).roundToInt()
            .coerceIn(left + 1, bitmap.width)
        val top = ((region.top - root.top) * scaleY).roundToInt().coerceIn(0, bitmap.height - 1)
        val bottom = ((region.bottom - root.top) * scaleY).roundToInt()
            .coerceIn(top + 1, bitmap.height)
        val backgroundArgb = background.toArgb()
        val excludeRect = exclude?.let { bounds ->
            PixelRect(
                left = ((bounds.left - root.left) * scaleX).roundToInt() - 1,
                right = ((bounds.right - root.left) * scaleX).roundToInt() + 1,
                top = ((bounds.top - root.top) * scaleY).roundToInt() - 1,
                bottom = ((bounds.bottom - root.top) * scaleY).roundToInt() + 1
            )
        }
        var maxContrast = 0f
        var legible = 0
        for (y in top until bottom) {
            for (x in left until right) {
                if (excludeRect != null &&
                    x in excludeRect.left..excludeRect.right &&
                    y in excludeRect.top..excludeRect.bottom
                ) {
                    continue
                }
                val pixel = bitmap.getPixel(x, y)
                if (android.graphics.Color.alpha(pixel) < 250) continue
                if (pixel == backgroundArgb) continue
                val ratio = contrastRatio(Color(pixel), background)
                if (ratio > maxContrast) maxContrast = ratio
                if (ratio >= minimum) legible += 1
            }
        }
        return ContrastResult(maxContrast, legible)
    }

    private fun assertColorClose(name: String, expected: Color, actual: Color) {
        val expectedArgb = expected.toArgb()
        val actualArgb = actual.toArgb()
        val redDelta = abs(((expectedArgb shr 16) and 0xFF) - ((actualArgb shr 16) and 0xFF))
        val greenDelta = abs(((expectedArgb shr 8) and 0xFF) - ((actualArgb shr 8) and 0xFF))
        val blueDelta = abs((expectedArgb and 0xFF) - (actualArgb and 0xFF))
        assertTrue(
            "$name color mismatch: expected=$expected actual=$actual " +
                "deltas=$redDelta/$greenDelta/$blueDelta",
            redDelta <= 3 && greenDelta <= 3 && blueDelta <= 3
        )
    }

    private data class PixelRect(val left: Int, val right: Int, val top: Int, val bottom: Int)

    private data class ContrastResult(val maxContrast: Float, val legiblePixels: Int)

    private companion object {
        const val MIN_TEXT_CONTRAST = 4.5f
        const val MIN_ICON_CONTRAST = 3f
    }
}
