package blue.mariner.mariner.tv.playback

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

/** Hosts the TV engine's player surface inside Compose through AndroidView. */
@Composable
fun TvPlaybackSurface(engine: TvPlaybackEngine, modifier: Modifier = Modifier) {
    AndroidView(
        modifier = modifier,
        factory = { context -> engine.createSurface(context) },
        onRelease = { view -> engine.detachSurface(view) }
    )
}
