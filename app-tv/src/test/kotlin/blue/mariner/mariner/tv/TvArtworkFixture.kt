package blue.mariner.mariner.tv

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onRoot
import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

private val shared = MarinerImageLoader.Shared

internal fun resetTvArtwork() {
    shared.setFetcher(null)
    shared.setNamespace(null)
    shared.clear()
    MarinerThemeRuntime.reset()
}

internal fun tvReferencePhotos(): List<File> = File(
    System.getProperty("user.home").orEmpty(),
    ".local/state/mariner-android-rc/validation/visual-reference"
).listFiles().orEmpty().filter {
    it.isFile && it.extension.lowercase() in setOf("jpg", "jpeg", "png")
}.sortedBy { it.name }

// Fetches run concurrently. Bind each scene to the same photo across previews and stores.
private val previewScenes = listOf(
    "harbor", "desert", "city", "alpine", "forest", "ocean", "aurora",
    "harbor-show", "harbor-season"
)

internal fun configureTvPreview(namespace: String, bright: ByteArray? = null): List<String> {
    val photos = previewScenes.zip(tvReferencePhotos()) { scene, file -> scene to file.readBytes() }
        .toMap()
    val requested = CopyOnWriteArrayList<String>()
    shared.configure(namespace) { path, _ ->
        requested += path
        val scene = path.substringAfterLast('/').substringAfter('-').substringBefore('.')
        val photo = if (scene == "bright") bright else photos[scene]
        if (photo != null) {
            ArtworkFetchResult.Success(photo, "image/jpeg")
        } else {
            ArtworkFetchResult.Success(TvHomePreviewArt.png(path), "image/png")
        }
    }
    return requested
}

internal fun ComposeTestRule.waitForArtwork(requested: List<String>) {
    waitForIdle()
    waitUntil(10_000) {
        requested.isNotEmpty() &&
            requested.all { path ->
                shared.cachedImage(path, MarinerImageRendition.Card) != null ||
                    shared.cachedImage(path, MarinerImageRendition.Backdrop) != null
            }
    }
    waitForIdle()
}

internal fun ComposeTestRule.captureTvPreview(
    folder: String,
    name: String,
    expectedWidth: Int = 1280,
    expectedHeight: Int = 720,
    minimumColors: Int = 12
) {
    waitForIdle()
    val image = onRoot().captureToImage().asAndroidBitmap()
    assertEquals("preview $name width", expectedWidth, image.width)
    assertEquals("preview $name height", expectedHeight, image.height)
    val directory = tvPreviewDirectory("$folder")
    val file = File(directory, name)
    image.writeTvPreview(file)
    assertTrue(
        "preview $name must contain rendered artwork",
        image.sampledColors() >= minimumColors
    )
}

internal fun Bitmap.sampledColors(columns: Int = 16, rows: Int = 12): Int {
    val colors = HashSet<Int>()
    for (row in 0 until rows) {
        for (column in 0 until columns) {
            val x = (column * (width - 1)) / (columns - 1)
            val y = (row * (height - 1)) / (rows - 1)
            colors += getPixel(x, y)
        }
    }
    return colors.size
}

internal fun tvPreviewDirectory(name: String): File =
    File(System.getProperty("mariner.tv.previewRoot", "build/outputs"), name).apply { mkdirs() }

internal fun Bitmap.writeTvPreview(file: File) {
    assertTrue("$file must be populated", width > 0 && height > 0)
    file.outputStream().use { output ->
        assertTrue("$file must encode", compress(Bitmap.CompressFormat.PNG, 100, output))
    }
    assertTrue("$file must exist", file.length() > 0L)
}
