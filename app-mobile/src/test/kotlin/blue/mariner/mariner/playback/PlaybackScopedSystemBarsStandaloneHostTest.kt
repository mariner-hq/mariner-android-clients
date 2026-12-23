package blue.mariner.mariner.playback

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.os.Looper
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.design.MarinerThemeSnapshot
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-w360dp-h640dp")
class PlaybackScopedSystemBarsStandaloneHostTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var showPlayback by mutableStateOf(false)

    @After
    fun tearDown() {
        MarinerThemeRuntime.reset()
    }

    @Test
    fun `standalone host scopes bars while mounted and restores latest theme on exit`() {
        MarinerThemeRuntime.apply(MarinerThemeSnapshot.MarinerLight, cache = false)
        composeRule.setContent {
            MarinerTheme {
                if (showPlayback) {
                    PlaybackScopedSystemBars(backdrop = Color(0xFF131314))
                }
            }
        }
        composeRule.runOnUiThread { showPlayback = true }
        awaitUi()
        assertSystemBarsHidden()
        assertWindowBackground(Color(0xFF131314).toArgb())
        assertIconAppearance(expectDarkIcons = false)

        composeRule.runOnUiThread {
            MarinerThemeRuntime.apply(MarinerThemeSnapshot.MarinerDark, cache = false)
        }
        awaitUi()
        assertSystemBarsHidden()

        composeRule.runOnUiThread { showPlayback = false }
        awaitUi()
        assertSystemBarsRestored()
        assertWindowBackground(
            MarinerPalette.backgroundFor(MarinerThemeSnapshot.MarinerDark).toArgb()
        )
        assertIconAppearance(expectDarkIcons = false)
    }

    private fun assertSystemBarsHidden() {
        val activity = composeRule.activity
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val controller = requireNotNull(activity.window.decorView.windowInsetsController)
            assertEquals(
                WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE,
                controller.systemBarsBehavior
            )
            assertEquals(
                0,
                requestedVisibleTypes(controller) and WindowInsetsCompat.Type.systemBars()
            )
        } else {
            val controller = WindowCompat.getInsetsController(
                activity.window,
                activity.window.decorView
            )
            assertEquals(
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE,
                controller.systemBarsBehavior
            )
            val flags = activity.window.decorView.systemUiVisibility
            assertTrue(flags and View.SYSTEM_UI_FLAG_FULLSCREEN != 0)
            assertTrue(flags and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION != 0)
        }
    }

    private fun assertSystemBarsRestored() {
        val activity = composeRule.activity
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val controller = requireNotNull(activity.window.decorView.windowInsetsController)
            assertEquals(
                WindowInsetsController.BEHAVIOR_DEFAULT,
                controller.systemBarsBehavior
            )
            val requested = requestedVisibleTypes(controller)
            assertTrue(requested and WindowInsets.Type.statusBars() != 0)
            assertTrue(requested and WindowInsets.Type.navigationBars() != 0)
        } else {
            val controller = WindowCompat.getInsetsController(
                activity.window,
                activity.window.decorView
            )
            assertEquals(
                WindowInsetsControllerCompat.BEHAVIOR_DEFAULT,
                controller.systemBarsBehavior
            )
            val flags = activity.window.decorView.systemUiVisibility
            assertEquals(0, flags and View.SYSTEM_UI_FLAG_FULLSCREEN)
            assertEquals(0, flags and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION)
        }
    }

    private fun requestedVisibleTypes(controller: WindowInsetsController): Int =
        controller.javaClass.getMethod("getRequestedVisibleTypes").invoke(controller) as Int

    private fun assertWindowBackground(expected: Int) {
        val decor = composeRule.activity.window.decorView
        assertTrue("Decor view must be laid out", decor.width > 0 && decor.height > 0)
        val background = requireNotNull(decor.background) { "Window background missing" }
        val previousBounds = android.graphics.Rect(background.bounds)
        val backgroundBitmap = Bitmap.createBitmap(
            decor.width,
            decor.height,
            Bitmap.Config.ARGB_8888
        )
        background.setBounds(0, 0, decor.width, decor.height)
        background.draw(Canvas(backgroundBitmap))
        background.bounds = previousBounds
        assertEquals(
            "Window background drawable",
            expected,
            backgroundBitmap.getPixel(decor.width / 2, decor.height / 2)
        )
    }

    private fun assertIconAppearance(expectDarkIcons: Boolean) {
        val activity = composeRule.activity
        val controller = WindowCompat.getInsetsController(
            activity.window,
            activity.window.decorView
        )
        assertEquals(expectDarkIcons, controller.isAppearanceLightStatusBars)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            assertEquals(expectDarkIcons, controller.isAppearanceLightNavigationBars)
        } else {
            assertFalse(controller.isAppearanceLightNavigationBars)
        }
    }

    private fun awaitUi() {
        composeRule.waitForIdle()
        repeat(4) { shadowOf(Looper.getMainLooper()).idle() }
        composeRule.waitForIdle()
    }
}
