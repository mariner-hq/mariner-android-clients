package blue.mariner.mariner.core.design

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/** Shared system motion preference observed while a theme composition is active. */
object MarinerMotion {
    /** Reduced-motion state supplied once by [MarinerTheme] to shared components. */
    val LocalReducedMotion = staticCompositionLocalOf { false }

    @Composable
    fun rememberReducedMotion(): Boolean {
        val context = LocalContext.current
        val lifecycleOwner = LocalLifecycleOwner.current
        var reducedMotion by remember(context) {
            mutableStateOf(isReducedMotion(context))
        }
        DisposableEffect(context, lifecycleOwner) {
            val update = { reducedMotion = isReducedMotion(context) }
            val contentObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    update()
                }
            }
            val uri = Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
            context.contentResolver.registerContentObserver(uri, false, contentObserver)
            val lifecycleObserver = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_START || event == Lifecycle.Event.ON_RESUME) {
                    update()
                }
            }
            lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
            update()
            onDispose {
                context.contentResolver.unregisterContentObserver(contentObserver)
                lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            }
        }
        return reducedMotion
    }

    fun isReducedMotion(context: Context): Boolean = Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f
    ) == 0f
}
