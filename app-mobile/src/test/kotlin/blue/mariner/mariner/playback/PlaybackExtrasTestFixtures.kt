package blue.mariner.mariner.playback

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import blue.mariner.mariner.core.playback.PlaybackMarker
import blue.mariner.mariner.core.playback.PlaybackMarkerAnalysisState
import blue.mariner.mariner.core.playback.PlaybackMarkerKind
import blue.mariner.mariner.core.playback.PlaybackMarkerSource
import blue.mariner.mariner.core.playback.PlaybackMarkersResponse
import blue.mariner.mariner.core.playback.PlaybackTrickplayFrame
import blue.mariner.mariner.core.playback.PlaybackTrickplayManifest
import blue.mariner.mariner.core.playback.PlaybackTrickplayTile
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.Assert.assertEquals
import org.junit.Test

internal class FakeTrickplayImageLoader(var decodeResult: ImageBitmap? = null) :
    TrickplayImageLoader {
    val decodeCalls = CopyOnWriteArrayList<Pair<Int, PlaybackTrickplayTile>>()
    var releaseCount = 0
    override fun decodeTile(spriteBytes: ByteArray, tile: PlaybackTrickplayTile): ImageBitmap? {
        decodeCalls += spriteBytes.size to tile
        return decodeResult
    }

    override fun release() {
        releaseCount += 1
    }
}

internal fun testImageBitmap(): ImageBitmap =
    Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).asImageBitmap()

internal fun sampleMarker(
    id: String = "marker-1",
    kind: PlaybackMarkerKind = PlaybackMarkerKind.Chapter,
    startSeconds: Double = 10.0,
    endSeconds: Double? = null,
    title: String? = "Chapter title",
    source: PlaybackMarkerSource = PlaybackMarkerSource.Embedded
): PlaybackMarker = PlaybackMarker(
    id = id,
    kind = kind,
    startSeconds = startSeconds,
    endSeconds = endSeconds,
    title = title,
    source = source
)

internal fun sampleMarkersResponse(
    markers: List<PlaybackMarker> = emptyList(),
    analysisStatus: PlaybackMarkerAnalysisState = PlaybackMarkerAnalysisState.Completed
): PlaybackMarkersResponse = PlaybackMarkersResponse(markers, analysisStatus)

internal fun sampleTrickplayManifest(
    itemId: String = "item-1",
    frameCount: Int = 4,
    frames: List<PlaybackTrickplayFrame> = emptyList(),
    thumbWidth: Int = 160,
    thumbHeight: Int = 90,
    tileColumns: Int = 2,
    tileRows: Int = 2,
    intervalSeconds: Int = 10
): PlaybackTrickplayManifest = PlaybackTrickplayManifest(
    spriteUrl = "/api/v1/items/$itemId/trickplay/sprite.jpg",
    thumbWidth = thumbWidth,
    thumbHeight = thumbHeight,
    tileColumns = tileColumns,
    tileRows = tileRows,
    intervalSeconds = intervalSeconds,
    frameCount = frameCount,
    frames = frames
)

internal fun sampleCandidate(
    provider: String = "opensubtitles",
    providerFileId: String = "file-1",
    language: String? = "eng",
    format: String? = "srt",
    title: String? = "English",
    releaseName: String? = "Sample.Movie.2024.1080p",
    hearingImpaired: Boolean = false,
    forced: Boolean = false,
    downloads: Long? = 1200L,
    year: Long? = 2024L
): PlaybackSubtitleCandidate = PlaybackSubtitleCandidate(
    provider = provider,
    providerFileId = providerFileId,
    language = language,
    format = format,
    title = title,
    releaseName = releaseName,
    hearingImpaired = hearingImpaired,
    forced = forced,
    downloads = downloads,
    year = year
)

internal class PlaybackExtrasTestFixturesTest {
    @Test
    fun `extras fixtures expose deterministic sample metadata`() {
        val candidate = sampleCandidate()
        assertEquals("opensubtitles", candidate.provider)
        assertEquals("file-1", candidate.providerFileId)
        val manifest = sampleTrickplayManifest()
        assertEquals(4, manifest.normalized()?.frameCount)
        assertEquals("marker-1", sampleMarker().id)
    }
}
