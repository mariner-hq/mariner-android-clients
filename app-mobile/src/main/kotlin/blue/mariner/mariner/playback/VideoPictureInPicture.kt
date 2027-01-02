package blue.mariner.mariner.playback

import android.app.PictureInPictureParams
import android.content.pm.PackageManager
import android.os.Build
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toAndroidRect
import androidx.compose.ui.unit.roundToIntRect
import androidx.lifecycle.Lifecycle

internal fun PlaybackUiState.canPinVideo() =
    phase == PlaybackUiPhase.Ready && isPlaying && resumePrompt == null

/** Only the full-screen solo route can request a pinned window. Android keeps it STARTED. */
internal class VideoPictureInPicture(private val activity: ComponentActivity) {
    val supported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
        activity.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    var active by mutableStateOf(supported && activity.isInPictureInPictureMode)
        private set

    private var awaitingResume = false
    private var closePlayer: (() -> Unit)? = null

    fun bind(close: () -> Unit) {
        closePlayer = close
    }

    fun unbind() {
        closePlayer = null
        // A session change can remove the destination while its window is pinned.
        if (active && !activity.isChangingConfigurations) activity.finish()
    }

    fun enter(bounds: Rect): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            !supported ||
            active ||
            activity.isFinishing ||
            activity.lifecycle.currentState != Lifecycle.State.RESUMED
        ) {
            return false
        }
        val source = bounds.roundToIntRect().toAndroidRect()
        if (source.isEmpty) return false
        // Android allows 1:2.39 through 2.39:1. Clamp after rounding to whole pixels.
        val ratio = Rational(source.width(), source.height())
            .coerceIn(Rational(100, 239), Rational(239, 100))
        val params = PictureInPictureParams.Builder()
            .setAspectRatio(ratio)
            .setSourceRectHint(source)
            .apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setAutoEnterEnabled(false)
                }
            }
            .build()
        val accepted = try {
            activity.enterPictureInPictureMode(params)
        } catch (_: IllegalStateException) {
            // Some devices reject entry during another window transition.
            false
        } catch (_: SecurityException) {
            // The user or device policy can revoke PiP independently of feature support.
            false
        } catch (_: IllegalArgumentException) {
            // Some window managers impose tighter aspect ratio bounds.
            false
        }
        if (accepted) modeChanged(true)
        return accepted
    }

    fun modeChanged(pinned: Boolean) {
        if (active && !pinned) {
            // Dismissal may report the mode change before STOP. Expansion resumes instead.
            awaitingResume = activity.lifecycle.currentState != Lifecycle.State.RESUMED
        }
        active = pinned
    }

    fun resumed() {
        awaitingResume = false
    }

    fun stopped() {
        if (!active && !awaitingResume) return
        active = false
        awaitingResume = false
        closePlayer?.invoke()
        activity.finish()
    }
}
