package blue.mariner.mariner.playback

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

/** Hosts the engine's player surface inside Compose through AndroidView. */
@Composable
fun PlaybackSurface(engine: PlaybackEngine, modifier: Modifier = Modifier) {
    AndroidView(
        modifier = modifier,
        factory = { context -> engine.createSurface(context) },
        onRelease = { view -> engine.detachSurface(view) }
    )
}
