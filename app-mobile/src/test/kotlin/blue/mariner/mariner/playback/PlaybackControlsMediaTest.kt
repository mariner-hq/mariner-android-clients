package blue.mariner.mariner.playback

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.drawable.ColorDrawable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.design.MarinerThemeSnapshot
import blue.mariner.mariner.core.design.PlaybackMediaColors
import blue.mariner.mariner.core.design.playbackMediaColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp")
internal class PlaybackControlsMediaTest : PlaybackControlsFixture() {
    @Test
    fun `light and dark media chrome use dark scrims with accessible contrast`() {
        var media: PlaybackMediaColors? = null
        composeRule.setContent {
            MarinerTheme {
                val colors = playbackMediaColors()
                SideEffect { media = colors }
            }
        }
        val snapshots = listOf(
            MarinerThemeSnapshot.MarinerLight,
            MarinerThemeSnapshot.MarinerDark
        )
        for (snapshot in snapshots) {
            composeRule.runOnUiThread {
                MarinerThemeRuntime.apply(snapshot, cache = false)
            }
            composeRule.waitForIdle()
            val colors = checkNotNull(media)
            assertTrue(
                "media scrim must stay dark in ${snapshot.id}",
                colors.scrim.luminance() < 0.05f
            )
            if (snapshot.isLight) {
                assertNotEquals(MarinerPalette.SurfaceContainerLowest, colors.scrim)
            }
            val worstCaseVideo = Color.White
            val scrimOverVideo = composite(
                colors.scrim.copy(alpha = 0.78f),
                worstCaseVideo
            )
            assertTrue(contrastRatio(colors.content, scrimOverVideo) >= 4.5)
            val mutedOverScrim = composite(colors.mutedContent, scrimOverVideo)
            assertTrue(contrastRatio(mutedOverScrim, scrimOverVideo) >= 4.5)
        }
    }

    @Test
    fun `playback scopes system bars to dark media and restores the shell background`() {
        var activity: Activity? = null
        var showPlayback by mutableStateOf(false)
        val initialBackground = MarinerPalette.backgroundFor(MarinerThemeSnapshot.MarinerLight)
            .toArgb()
        setPlaybackContent {
            val currentContext = LocalContext.current
            SideEffect {
                activity = currentContext.findActivity()
            }
            if (showPlayback) {
                Player(
                    controls(),
                    state = pausedVideo
                )
            }
        }
        composeRule.waitForIdle()
        val host = checkNotNull(activity)
        val controller = WindowCompat.getInsetsController(host.window, host.window.decorView)
        composeRule.runOnUiThread {
            MarinerThemeRuntime.apply(MarinerThemeSnapshot.MarinerLight, cache = false)
            host.window.setBackgroundDrawable(ColorDrawable(initialBackground))
            controller.isAppearanceLightStatusBars = true
            controller.isAppearanceLightNavigationBars = true
            showPlayback = true
        }
        composeRule.waitForIdle()
        assertFalse(controller.isAppearanceLightStatusBars)
        assertFalse(controller.isAppearanceLightNavigationBars)
        val activeBackground = (host.window.decorView.background as? ColorDrawable)?.color
        assertTrue(activeBackground != null)
        assertTrue(Color(checkNotNull(activeBackground)).luminance() < 0.05f)

        composeRule.runOnUiThread { showPlayback = false }
        composeRule.waitForIdle()
        assertTrue(controller.isAppearanceLightStatusBars)
        assertTrue(controller.isAppearanceLightNavigationBars)
        assertEquals(
            initialBackground,
            (host.window.decorView.background as? ColorDrawable)?.color
        )
    }

    private fun Context.findActivity(): Activity? {
        var current: Context? = this
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return current as? Activity
    }

    private fun composite(foreground: Color, background: Color): Color {
        val alpha = foreground.alpha
        return Color(
            red = foreground.red * alpha + background.red * (1f - alpha),
            green = foreground.green * alpha + background.green * (1f - alpha),
            blue = foreground.blue * alpha + background.blue * (1f - alpha),
            alpha = 1f
        )
    }

    private fun contrastRatio(first: Color, second: Color): Float {
        val firstLuminance = first.luminance()
        val secondLuminance = second.luminance()
        val lighter = maxOf(firstLuminance, secondLuminance)
        val darker = minOf(firstLuminance, secondLuminance)
        return (lighter + 0.05f) / (darker + 0.05f)
    }
}
