package blue.mariner.mariner.playback

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

private fun Modifier.playbackKeys(session: PlaybackControlsSession): Modifier =
    onPreviewKeyEvent { event ->
        when (event.type) {
            KeyEventType.KeyDown -> session.handleKeyDown(event.key)
            KeyEventType.KeyUp -> session.handleKeyUp(event.key)
            else -> false
        }
    }

/** Observe all pointers before children consume events, including touches on transport controls. */
internal fun Modifier.playbackInput(session: PlaybackControlsSession): Modifier =
    pointerInput(session) {
        try {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.changes.any { it.pressed }) {
                        session.input.touchDown()
                    } else {
                        session.input.touchUp()
                    }
                }
            }
        } finally {
            session.input.touchUp()
        }
    }
        .onPointerCancel { session.input.touchUp() }
        .playbackKeys(session)

/** Only short, stationary taps on the video itself toggle the overlay. */
internal fun Modifier.videoTapInput(session: PlaybackControlsSession): Modifier =
    playbackKeys(session)
        .pointerInput(session) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val up = waitForUpOrCancellation() ?: return@awaitEachGesture
                if (up.uptimeMillis - down.uptimeMillis <
                    viewConfiguration.longPressTimeoutMillis &&
                    (up.position - down.position).getDistance() <=
                    viewConfiguration.touchSlop
                ) {
                    session.controls.onVideoTap()
                }
            }
        }
