package blue.mariner.mariner

import android.content.Context
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.design.MarinerThemeSnapshot
import blue.mariner.mariner.language.AppLocaleRuntime
import blue.mariner.mariner.language.LocaleRuntimeEntryPoint
import blue.mariner.mariner.theme.ThemeRuntimeEntryPoint
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocaleRuntime.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = marinerStatusBarStyle(),
            navigationBarStyle = marinerNavigationBarStyle()
        )
        applySystemBarAppearance(MarinerThemeRuntime.current)
        lifecycleScope.launch {
            MarinerThemeRuntime.snapshots.collect { snapshot ->
                applySystemBarAppearance(snapshot)
            }
        }
        val localeController = EntryPointAccessors.fromApplication(
            applicationContext,
            LocaleRuntimeEntryPoint::class.java
        ).appLocaleController()
        val themeStore = EntryPointAccessors.fromApplication(
            applicationContext,
            ThemeRuntimeEntryPoint::class.java
        ).themeStore()
        localeController.start()
        themeStore.start()
        lifecycleScope.launch {
            localeController.awaitReady()
            themeStore.awaitReady()
            if (localeController.activityNeedsRecreate(this@MainActivity)) {
                recreate()
                return@launch
            }
            localeController.attachActivity(this@MainActivity)
            setContent {
                MarinerTheme {
                    MarinerRoot()
                }
            }
        }
    }

    private fun applySystemBarAppearance(snapshot: MarinerThemeSnapshot) {
        val background = MarinerPalette.backgroundFor(snapshot)
        val useDarkIcons = shouldUseDarkSystemBarIcons(background)
        // Window background paints system bar insets when the window does not
        // extend Compose edge-to-edge (for example after an Activity recreation
        // or under legacy insets), so it must follow the resolved theme too.
        window.setBackgroundDrawable(background.toArgb().toDrawable())
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = useDarkIcons
        controller.isAppearanceLightNavigationBars =
            useDarkIcons &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
    }
}

/**
 * Picks dark system bar icons when black has at least as much WCAG 2.x contrast
 * against [background] as white. The crossover is around 0.179 relative
 * luminance, not 0.5.
 */
internal fun shouldUseDarkSystemBarIcons(background: Color): Boolean {
    val luminance = background.luminance()
    val darkContrast = contrastRatio(luminance, BLACK_LUMINANCE)
    val lightContrast = contrastRatio(luminance, WHITE_LUMINANCE)
    return darkContrast >= lightContrast
}

private fun contrastRatio(luminance: Float, otherLuminance: Float): Float {
    val lighter = maxOf(luminance, otherLuminance)
    val darker = minOf(luminance, otherLuminance)
    return (lighter + LUMINANCE_OFFSET) / (darker + LUMINANCE_OFFSET)
}

/** True when the active app theme is dark, as [SystemBarStyle.auto] expects. */
private fun currentSystemBarIsDark(): Boolean =
    !shouldUseDarkSystemBarIcons(MarinerPalette.Background)

private fun marinerStatusBarStyle(): SystemBarStyle = transparentSystemBarStyle()

private fun marinerNavigationBarStyle(): SystemBarStyle =
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
        val darkBackground = MarinerPalette.backgroundFor(MarinerThemeSnapshot.MarinerDark)
        SystemBarStyle.dark(darkBackground.toArgb())
    } else {
        transparentSystemBarStyle()
    }

private fun transparentSystemBarStyle(): SystemBarStyle = SystemBarStyle.auto(
    lightScrim = Color.Transparent.toArgb(),
    darkScrim = Color.Transparent.toArgb()
) { currentSystemBarIsDark() }

private const val BLACK_LUMINANCE = 0f
private const val WHITE_LUMINANCE = 1f
private const val LUMINANCE_OFFSET = 0.05f
