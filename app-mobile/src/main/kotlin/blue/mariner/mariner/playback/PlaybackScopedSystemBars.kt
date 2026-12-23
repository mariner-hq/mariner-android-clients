package blue.mariner.mariner.playback

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import blue.mariner.mariner.LocalSystemBarAppearanceOwner
import blue.mariner.mariner.SystemBarAppearanceOwner

/**
 * Scopes playback system bar behavior and dark media bars to the playback
 * surface. Production hosts provide the MainActivity-owned appearance owner
 * through composition; standalone hosts safely fall back to an owner created
 * for the Activity in composition and released when playback leaves.
 */
@Composable
internal fun PlaybackScopedSystemBars(backdrop: Color) {
    val providedOwner = LocalSystemBarAppearanceOwner.current
    val context = LocalContext.current
    val activity = remember(context) { findActivity(context) }
    val fallbackOwner = remember(providedOwner, activity) {
        if (providedOwner == null) activity?.let(::SystemBarAppearanceOwner) else null
    }
    val owner = providedOwner ?: fallbackOwner
    val scope = remember(owner) { Any() }
    DisposableEffect(owner, scope) {
        if (owner == null) {
            onDispose {}
        } else {
            owner.startPlayback(scope, backdrop)
            onDispose {
                owner.stopPlayback(scope)
                if (owner === fallbackOwner) {
                    owner.close()
                }
            }
        }
    }
    SideEffect {
        if (owner != null) {
            owner.updatePlayback(scope, backdrop)
        }
    }
}

private fun findActivity(context: Context): Activity? {
    var current: Context? = context
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return current as? Activity
}
