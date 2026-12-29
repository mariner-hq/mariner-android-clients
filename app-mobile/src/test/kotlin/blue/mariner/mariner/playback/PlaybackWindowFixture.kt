package blue.mariner.mariner.playback

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.robolectric.annotation.Config

internal fun assertSystemBarsHidden(activity: ComponentActivity) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val controller = requireNotNull(activity.window.decorView.windowInsetsController)
        assertEquals(
            WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE,
            controller.systemBarsBehavior
        )
        assertEquals(
            "Status and navigation bars must be hidden",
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
        assertTrue(flags and View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY != 0)
    }
}

internal fun assertSystemBarsRestored(activity: ComponentActivity) {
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
        assertEquals(0, flags and View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY)
    }
}

private fun requestedVisibleTypes(controller: WindowInsetsController): Int =
    controller.javaClass.getMethod("getRequestedVisibleTypes").invoke(controller) as Int

internal fun assertWindowBackground(
    activity: ComponentActivity,
    expected: Int,
    checkRendered: Boolean = true
) {
    val decor = activity.window.decorView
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
    if (!checkRendered) return
    val rendered = Bitmap.createBitmap(
        decor.width,
        decor.height,
        Bitmap.Config.ARGB_8888
    )
    decor.draw(Canvas(rendered))
    assertEquals(
        "Rendered window background",
        expected,
        rendered.getPixel(decor.width / 2, decor.height / 2)
    )
}

internal fun assertIconAppearance(activity: ComponentActivity, expectDarkIcons: Boolean) {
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
