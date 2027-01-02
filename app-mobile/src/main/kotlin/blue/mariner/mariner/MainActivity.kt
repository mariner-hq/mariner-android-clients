package blue.mariner.mariner

import android.app.Activity
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.view.Window
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.design.MarinerThemeSnapshot
import blue.mariner.mariner.language.AppLocaleRuntime
import blue.mariner.mariner.language.LocaleRuntimeEntryPoint
import blue.mariner.mariner.playback.VideoPictureInPicture
import blue.mariner.mariner.theme.ThemeRuntimeEntryPoint
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.launch

internal val LocalSystemBarAppearanceOwner =
    staticCompositionLocalOf<SystemBarAppearanceOwner?> { null }

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    internal val pictureInPicture by lazy { VideoPictureInPicture(this) }

    internal val systemBarAppearanceOwner: SystemBarAppearanceOwner
        by lazy(LazyThreadSafetyMode.NONE) { SystemBarAppearanceOwner(this) }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocaleRuntime.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        addOnPictureInPictureModeChangedListener {
            pictureInPicture.modeChanged(it.isInPictureInPictureMode)
        }
        enableEdgeToEdge(
            statusBarStyle = marinerStatusBarStyle(),
            navigationBarStyle = marinerNavigationBarStyle()
        )
        val systemBars = systemBarAppearanceOwner
        systemBars.apply(MarinerThemeRuntime.current)
        lifecycleScope.launch {
            MarinerThemeRuntime.snapshots.collect { snapshot ->
                systemBars.apply(snapshot)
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
                CompositionLocalProvider(LocalSystemBarAppearanceOwner provides systemBars) {
                    MarinerTheme {
                        MarinerRoot()
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        pictureInPicture.resumed()
    }

    override fun onStop() {
        if (!isChangingConfigurations) pictureInPicture.stopped()
        super.onStop()
    }
}

/**
 * Single owner for a production Activity window's system bar appearance,
 * visibility and behavior. MainActivity owns the instance and provides it to
 * Compose, while standalone hosts build their own instance from the Activity
 * in composition. Playback scopes hide the system bars with transient swipe
 * reveal, respect touch exploration, and restore visibility, behavior and the
 * latest resolved theme on exit or background.
 */
internal class SystemBarAppearanceOwner(private val activity: Activity) {
    private val lifecycleOwner: LifecycleOwner? = activity as? LifecycleOwner
    private val accessibilityManager =
        activity.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
    private var latestSnapshot: MarinerThemeSnapshot = MarinerThemeRuntime.current
    private var playbackScope: Any? = null
    private var playbackBackdrop: Color? = null
    private var isForeground: Boolean =
        lifecycleOwner?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) ?: true
    private var immersiveActive = false
    private var savedSystemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
    private var savedSystemUiVisibility = 0
    private var touchExplorationListenerRegistered = false

    private val lifecycleObserver = LifecycleEventObserver { _, event ->
        when (event) {
            Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> {
                if (!isForeground) {
                    isForeground = true
                    latestSnapshot = MarinerThemeRuntime.current
                    render()
                }
            }
            Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                if (isForeground) {
                    isForeground = false
                    latestSnapshot = MarinerThemeRuntime.current
                    render()
                }
            }
            Lifecycle.Event.ON_DESTROY -> unregisterTouchExplorationListener()
            else -> Unit
        }
    }

    private val touchExplorationListener =
        AccessibilityManager.TouchExplorationStateChangeListener {
            if (playbackScope != null && isForeground) {
                render()
            }
        }

    init {
        lifecycleOwner?.lifecycle?.addObserver(lifecycleObserver)
    }

    fun apply(snapshot: MarinerThemeSnapshot) {
        latestSnapshot = snapshot
        render()
    }

    fun startPlayback(scope: Any, backdrop: Color) {
        playbackScope = scope
        playbackBackdrop = backdrop
        registerTouchExplorationListener()
        render()
    }

    fun updatePlayback(scope: Any, backdrop: Color) {
        if (playbackScope !== scope || playbackBackdrop == backdrop) return
        playbackBackdrop = backdrop
        render()
    }

    fun stopPlayback(scope: Any) {
        if (playbackScope !== scope) return
        playbackScope = null
        playbackBackdrop = null
        unregisterTouchExplorationListener()
        latestSnapshot = MarinerThemeRuntime.current
        render()
    }

    fun close() {
        unregisterTouchExplorationListener()
        lifecycleOwner?.lifecycle?.removeObserver(lifecycleObserver)
        val scope = playbackScope ?: return
        stopPlayback(scope)
    }

    private fun render() {
        val window = activity.window
        val playbackActive = playbackScope != null && isForeground
        val backdrop = if (playbackActive) playbackBackdrop else null
        val background = backdrop ?: MarinerPalette.backgroundFor(latestSnapshot)
        val useDarkIcons = backdrop == null && shouldUseDarkSystemBarIcons(background)
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        // Visibility and behavior restore before appearance so legacy
        // systemUiVisibility snapshots never overwrite the latest icon style.
        if (playbackActive && !isTouchExplorationEnabled()) {
            enterImmersive(window, controller)
        } else {
            exitImmersive(window, controller)
        }
        // Window background paints system bar insets when the window does not
        // extend Compose edge-to-edge (for example after an Activity recreation
        // or under legacy insets), so it must follow the resolved theme or the
        // active playback backdrop.
        window.setBackgroundDrawable(background.toArgb().toDrawable())
        controller.isAppearanceLightStatusBars = useDarkIcons
        controller.isAppearanceLightNavigationBars =
            useDarkIcons &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
    }

    private fun isTouchExplorationEnabled(): Boolean =
        accessibilityManager?.isTouchExplorationEnabled == true

    private fun registerTouchExplorationListener() {
        if (touchExplorationListenerRegistered) return
        val manager = accessibilityManager ?: return
        manager.addTouchExplorationStateChangeListener(touchExplorationListener)
        touchExplorationListenerRegistered = true
    }

    private fun unregisterTouchExplorationListener() {
        if (!touchExplorationListenerRegistered) return
        touchExplorationListenerRegistered = false
        accessibilityManager?.removeTouchExplorationStateChangeListener(touchExplorationListener)
    }

    private fun enterImmersive(window: Window, controller: WindowInsetsControllerCompat) {
        if (immersiveActive) return
        savedSystemBarsBehavior = readSystemBarsBehavior(window, controller)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            savedSystemUiVisibility = window.decorView.systemUiVisibility
        }
        writeSystemBarsBehavior(
            window,
            controller,
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        )
        immersiveActive = true
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    private fun exitImmersive(window: Window, controller: WindowInsetsControllerCompat) {
        if (!immersiveActive) return
        immersiveActive = false
        controller.show(WindowInsetsCompat.Type.systemBars())
        writeSystemBarsBehavior(window, controller, savedSystemBarsBehavior)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            window.decorView.systemUiVisibility = savedSystemUiVisibility
        }
    }

    private fun readSystemBarsBehavior(
        window: Window,
        controller: WindowInsetsControllerCompat
    ): Int {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val platformController = window.insetsController
            if (platformController != null) {
                return platformController.systemBarsBehavior
            }
        }
        return controller.systemBarsBehavior
    }

    private fun writeSystemBarsBehavior(
        window: Window,
        controller: WindowInsetsControllerCompat,
        behavior: Int
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val platformController = window.insetsController
            if (platformController != null) {
                platformController.systemBarsBehavior = behavior
                return
            }
        }
        controller.systemBarsBehavior = behavior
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
