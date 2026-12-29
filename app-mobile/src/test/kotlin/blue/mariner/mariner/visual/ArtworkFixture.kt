package blue.mariner.mariner.visual

import androidx.compose.ui.test.junit4.ComposeTestRule
import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.home.SyntheticMediaArt
import java.util.concurrent.CopyOnWriteArrayList

internal fun MarinerImageLoader.recordArtwork(namespace: String): List<String> {
    val requested = CopyOnWriteArrayList<String>()
    configure(namespace) { path, _ ->
        requested += path
        ArtworkFetchResult.Success(SyntheticMediaArt.png(path), "image/png")
    }
    return requested
}

internal fun ComposeTestRule.waitForArtwork(
    requested: List<String>,
    required: List<Pair<String, MarinerImageRendition>>
) {
    waitForIdle()
    waitUntil(8_000) {
        required.all { (path, rendition) ->
            path in requested && MarinerImageLoader.Shared.cachedImage(path, rendition) != null
        }
    }
    waitForIdle()
}
