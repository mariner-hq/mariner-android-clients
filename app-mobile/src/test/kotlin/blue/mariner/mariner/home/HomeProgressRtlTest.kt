package blue.mariner.mariner.home

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerMotion
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerTheme
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-w411dp-h891dp-mdpi")
class HomeProgressRtlTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `rtl progress fills from the right while ltr fills from the left`() {
        composeRule.setContent {
            MarinerTheme {
                Column {
                    ProgressFixture("ltr-progress", rtl = false)
                    ProgressFixture("rtl-progress", rtl = true)
                }
            }
        }
        val accent = MarinerPalette.PortLight.toArgb()
        val ltr = capture("ltr-progress")
        val rtl = capture("rtl-progress")
        assertFill(ltr, ratio = 0.1f, expected = accent, filled = true)
        assertFill(ltr, ratio = 0.9f, expected = accent, filled = false)
        assertFill(rtl, ratio = 0.1f, expected = accent, filled = false)
        assertFill(rtl, ratio = 0.9f, expected = accent, filled = true)
    }

    @Test
    fun `rtl card progress line fills from the right`() {
        composeRule.setContent {
            MarinerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MarinerPalette.Background)
                    ) {
                        HomePosterCard(
                            card = HomeCard(
                                id = "card-1",
                                title = "Card",
                                progress = 0.25f,
                                hasArtwork = false
                            ),
                            width = 160.dp,
                            onOpenItem = {},
                            onOpenShow = {}
                        )
                    }
                }
            }
        }
        val label = context.getString(R.string.home_progressPercentage, 25)
        val bounds = composeRule.onNodeWithContentDescription(label, useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        val image = composeRule.onRoot().captureToImage().asAndroidBitmap()
        val accent = MarinerPalette.PortLight.toArgb()
        val y = ((bounds.top + bounds.bottom) / 2f).toInt()
        val left = (bounds.left + bounds.width * 0.1f).toInt()
        val right = (bounds.left + bounds.width * 0.9f).toInt()
        assertPixel(image.getPixel(left, y), accent, filled = false, trace = "card-left")
        assertPixel(image.getPixel(right, y), accent, filled = true, trace = "card-right")
    }

    @Test
    fun `rtl refresh travel mirrors the ltr start edge`() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            MarinerTheme {
                CompositionLocalProvider(MarinerMotion.LocalReducedMotion provides false) {
                    Column {
                        RefreshFixture("ltr-refresh", rtl = false)
                        RefreshFixture("rtl-refresh", rtl = true)
                    }
                }
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
        val accent = MarinerPalette.PortLight.toArgb()
        val ltr = capture("ltr-refresh")
        val rtl = capture("rtl-refresh")
        assertFill(ltr, ratio = 0.1f, expected = accent, filled = true)
        assertFill(ltr, ratio = 0.9f, expected = accent, filled = false)
        assertFill(rtl, ratio = 0.1f, expected = accent, filled = false)
        assertFill(rtl, ratio = 0.9f, expected = accent, filled = true)
    }

    @Composable
    private fun ProgressFixture(tag: String, rtl: Boolean) {
        val direction = if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
        CompositionLocalProvider(LocalLayoutDirection provides direction) {
            Box(
                modifier = Modifier
                    .width(200.dp)
                    .height(HomeProgressHeight)
                    .background(MarinerPalette.Background)
                    .testTag(tag)
            ) {
                HomeProgressLine(
                    progress = 0.25f,
                    contentDescription = tag,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }

    @Composable
    private fun RefreshFixture(tag: String, rtl: Boolean) {
        val direction = if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
        CompositionLocalProvider(LocalLayoutDirection provides direction) {
            Box(
                modifier = Modifier
                    .width(200.dp)
                    .height(HomeProgressHeight)
                    .background(MarinerPalette.Background)
                    .testTag(tag)
            ) {
                HomeRefreshProgress(modifier = Modifier.fillMaxWidth())
            }
        }
    }

    private fun capture(tag: String): Bitmap =
        composeRule.onNodeWithTag(tag).captureToImage().asAndroidBitmap()

    private fun assertFill(image: Bitmap, ratio: Float, expected: Int, filled: Boolean) {
        val x = (ratio * (image.width - 1)).toInt().coerceIn(0, image.width - 1)
        val y = (image.height / 2).coerceIn(0, image.height - 1)
        assertPixel(image.getPixel(x, y), expected, filled, "ratio=$ratio")
    }

    private fun assertPixel(pixel: Int, expected: Int, filled: Boolean, trace: String) {
        val near = isNear(pixel, expected)
        assertTrue(
            "$trace expected filled=$filled pixel=${Integer.toHexString(pixel)} " +
                "accent=${Integer.toHexString(expected)}",
            if (filled) near else !near
        )
    }

    private fun isNear(pixel: Int, expected: Int): Boolean {
        val red = abs((pixel shr 16 and 0xFF) - (expected shr 16 and 0xFF))
        val green = abs((pixel shr 8 and 0xFF) - (expected shr 8 and 0xFF))
        val blue = abs((pixel and 0xFF) - (expected and 0xFF))
        return red <= 12 && green <= 12 && blue <= 12
    }
}
