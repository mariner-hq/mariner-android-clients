package blue.mariner.mariner.visual

import android.graphics.Insets
import android.view.WindowInsets
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.core.view.WindowCompat

/** Drive the real edge-to-edge window. An omitted keyboard leaves IME visibility unspecified. */
internal fun AndroidComposeTestRule<*, *>.applyInsets(
    statusDp: Int = 24,
    navigationDp: Int = 24,
    imeDp: Int? = null
) {
    val window = activity.window
    WindowCompat.setDecorFitsSystemWindows(window, false)
    val density = activity.resources.displayMetrics.density
    val status = (statusDp * density).toInt()
    val navigation = (navigationDp * density).toInt()
    val insets = WindowInsets.Builder()
        .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, status, 0, 0))
        .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, navigation))
        .setInsets(WindowInsets.Type.systemBars(), Insets.of(0, status, 0, navigation))
        .setVisible(WindowInsets.Type.statusBars(), true)
        .setVisible(WindowInsets.Type.navigationBars(), navigationDp > 0)
    if (imeDp != null) {
        insets.setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, (imeDp * density).toInt()))
            .setVisible(WindowInsets.Type.ime(), imeDp > 0)
    }
    window.decorView.dispatchApplyWindowInsets(insets.build())
    waitForIdle()
}
