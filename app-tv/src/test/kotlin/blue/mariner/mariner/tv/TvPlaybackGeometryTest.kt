package blue.mariner.mariner.tv

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.tv.playback.TvPlaybackScreen
import blue.mariner.mariner.tv.playback.TvPlaybackUiPhase
import blue.mariner.mariner.tv.playback.TvPlaybackUiState
import java.io.File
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
@Config(qualifiers = "w960dp-h540dp")
class TvPlaybackGeometryTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `transport and close stay inside the safe frame`() = verifyFrame(LayoutDirection.Ltr, 1f)

    @Test
    @Config(qualifiers = "ar-w960dp-h540dp")
    fun `large RTL controls keep remote focus and safe margins`() =
        verifyFrame(LayoutDirection.Rtl, 2f)

    @Test
    @Config(qualifiers = "w960dp-h540dp", fontScale = 2f)
    fun `failure on bright frame keeps retry focused and close available`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val message = context.getString(R.string.tvPlayback_errorPlaylistTimeout)
        var retries = 0
        rule.setContent {
            MarinerTheme {
                TvPlaybackScreen(
                    TvPlaybackUiState(
                        title = "The Last Crossing",
                        phase = TvPlaybackUiPhase.Failed(message)
                    ),
                    onClose = {},
                    onRetry = { retries++ },
                    onReplay = {},
                    onTogglePlayPause = {},
                    onSeek = {},
                    playerSurface = { Box(it.background(Color.White)) }
                )
            }
        }
        rule.onNodeWithText(message).assertIsDisplayed()
        rule.onNodeWithText(context.getString(R.string.tvCommon_close)).assertIsDisplayed()
        val retry = rule.onNodeWithText(context.getString(R.string.tvCommon_retry))
            .assertIsDisplayed().assertIsFocused()
        rule.onRoot().captureToImage().asAndroidBitmap()
            .writeTvPreview(File(tvPreviewDirectory("tv-playback-previews"), "failure.png"))
        retry.performClick()
        assertEquals(1, retries)
    }

    private fun verifyFrame(direction: LayoutDirection, scale: Float) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val state = TvPlaybackUiState(
            title = if (direction == LayoutDirection.Ltr) "The Last Crossing" else "الرحلة الأخيرة",
            phase = TvPlaybackUiPhase.Ready,
            positionMs = 2_753_000L,
            durationMs = 6_551_000L,
            mode = PlaybackMode.Direct
        )
        val photo = tvReferencePhotos().firstOrNull()
            ?.let { BitmapFactory.decodeFile(it.path)?.asImageBitmap() }
        rule.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(LocalDensity.current.density, scale),
                LocalLayoutDirection provides direction
            ) {
                MarinerTheme {
                    TvPlaybackScreen(
                        state,
                        onClose = {},
                        onRetry = {},
                        onReplay = {},
                        onTogglePlayPause = {},
                        onSeek = {},
                        playerSurface = {
                            if (photo == null) {
                                Box(it.background(Color.White))
                            } else {
                                Image(photo, null, it, contentScale = ContentScale.Crop)
                            }
                        }
                    )
                }
            }
        }
        val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
        val x = root.width * MarinerSpacing.TV_OVERSCAN_INSET_FRACTION
        val y = root.height * MarinerSpacing.TV_OVERSCAN_INSET_FRACTION
        fun bounds(id: Int) = rule.onNodeWithContentDescription(context.getString(id))
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val play = bounds(R.string.tvPlayback_playDescription)
        val close = bounds(R.string.tvPlayback_closePlayer)
        val back = bounds(R.string.tvPlayback_seekBackward)
        val forward = bounds(R.string.tvPlayback_seekForward)
        rule.onNodeWithText(context.getString(R.string.tvPlayback_playDescription))
            .assertIsDisplayed().assertIsFocused()
        rule.onNodeWithText(context.getString(R.string.tvCommon_close)).assertIsDisplayed()
        for (box in listOf(play, close, back, forward)) {
            assertTrue("horizontal $box", box.left >= x - 1 && box.right <= root.width - x + 1)
            assertTrue("vertical $box", box.top >= y - 1 && box.bottom <= root.height - y + 1)
        }
        assertTrue(close.bottom < play.top)
        assertTrue(!play.overlaps(back) && !play.overlaps(forward))
        rule.onNodeWithContentDescription(context.getString(R.string.tvPlayback_playDescription))
            .assertIsFocused()
        val image = rule.onRoot().captureToImage().asAndroidBitmap()
        val folder = tvPreviewDirectory("tv-playback-previews")
        image.writeTvPreview(File(folder, "$direction.png"))
    }
}
