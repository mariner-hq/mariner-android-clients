package blue.mariner.mariner.core.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackTrickplayTest {
    private fun manifest(
        thumbWidth: Int = 320,
        thumbHeight: Int = 180,
        columns: Int = 10,
        rows: Int = 1,
        intervalSeconds: Int = 10,
        frameCount: Int = 5,
        frames: List<PlaybackTrickplayFrame> = if (
            frameCount > 0 && columns > 0 && thumbWidth >= 0 && thumbHeight >= 0
        ) {
            List(frameCount) { index ->
                PlaybackTrickplayFrame(
                    timestampSeconds = index * intervalSeconds.toDouble(),
                    x = (index % columns) * thumbWidth,
                    y = (index / columns) * thumbHeight
                )
            }
        } else {
            emptyList()
        },
        spriteUrl: String = "/api/v1/items/m1/trickplay/sprite.jpg"
    ) = PlaybackTrickplayManifest(
        spriteUrl = spriteUrl,
        thumbWidth = thumbWidth,
        thumbHeight = thumbHeight,
        tileColumns = columns,
        tileRows = rows,
        intervalSeconds = intervalSeconds,
        frameCount = frameCount,
        frames = frames
    )

    @Test
    fun `resolves frame timestamps tile coordinates and clamps edges`() {
        val manifest = manifest()

        val first = manifest.resolve(0.0) ?: error("expected first tile")
        assertEquals(0, first.frameIndex)
        assertEquals(0.0, first.timestampSeconds, 0.0)
        assertEquals(0, first.column)
        assertEquals(0, first.row)
        assertEquals(0, first.sourceX)
        assertEquals(0, first.sourceY)
        assertEquals(320, first.width)
        assertEquals(180, first.height)

        val mid = manifest.resolve(24.0) ?: error("expected mid tile")
        assertEquals(2, mid.frameIndex)
        assertEquals(20.0, mid.timestampSeconds, 0.0)
        assertEquals(640, mid.sourceX)

        val last = manifest.resolve(99.0) ?: error("expected last tile")
        assertEquals(4, last.frameIndex)
        assertEquals(40.0, last.timestampSeconds, 0.0)
        assertEquals(1280, last.sourceX)

        val before = manifest.resolve(-5.0) ?: error("expected first tile")
        assertEquals(0, before.frameIndex)
        assertNull(manifest.resolve(Double.NaN))
        assertNull(manifest.resolve(Double.POSITIVE_INFINITY))
    }

    @Test
    fun `computes row and column rectangles and clamps without frames`() {
        val fallback = manifest(
            columns = 2,
            rows = 2,
            intervalSeconds = 10,
            frameCount = 4,
            frames = emptyList()
        )

        val frame0 = fallback.resolve(0.0) ?: error("expected tile")
        assertEquals(0, frame0.frameIndex)
        assertEquals(0, frame0.column)
        assertEquals(0, frame0.row)
        assertEquals(0, frame0.sourceX)
        assertEquals(0, frame0.sourceY)

        val frame1 = fallback.resolve(15.0) ?: error("expected tile")
        assertEquals(1, frame1.frameIndex)
        assertEquals(1, frame1.column)
        assertEquals(0, frame1.row)
        assertEquals(320, frame1.sourceX)
        assertEquals(0, frame1.sourceY)
        assertEquals(10.0, frame1.timestampSeconds, 0.0)

        val frame2 = fallback.resolve(20.0) ?: error("expected tile")
        assertEquals(2, frame2.frameIndex)
        assertEquals(0, frame2.column)
        assertEquals(1, frame2.row)
        assertEquals(0, frame2.sourceX)
        assertEquals(180, frame2.sourceY)

        val frame3 = fallback.resolve(999.0) ?: error("expected last tile")
        assertEquals(3, frame3.frameIndex)
        assertEquals(1, frame3.column)
        assertEquals(1, frame3.row)
        assertEquals(320, frame3.sourceX)
        assertEquals(180, frame3.sourceY)

        val negative = fallback.resolve(-10.0) ?: error("expected first tile")
        assertEquals(0, negative.frameIndex)
        assertNotNull(fallback.normalized())
        assertEquals(
            "/api/v1/items/m1/trickplay/sprite.jpg",
            fallback.spriteRequest?.path
        )
    }

    @Test
    fun `replaces malformed frame metadata and handles unsorted timestamps`() {
        val malformed = manifest(
            columns = 2,
            rows = 1,
            intervalSeconds = 10,
            frameCount = 2,
            frames = listOf(
                PlaybackTrickplayFrame(Double.NaN, -1, 0),
                PlaybackTrickplayFrame(10.0, 320, 0)
            )
        )
        val normalized = malformed.normalized() ?: error("expected normalized manifest")
        assertEquals(2, normalized.frames.size)
        assertEquals(0.0, normalized.frames[0].timestampSeconds, 0.0)
        assertEquals(0, normalized.frames[0].x)
        val second = malformed.resolve(15.0) ?: error("expected tile")
        assertEquals(1, second.frameIndex)
        assertEquals(320, second.sourceX)
        assertEquals(10.0, second.timestampSeconds, 0.0)

        val unsorted = manifest(
            columns = 2,
            rows = 1,
            intervalSeconds = 10,
            frameCount = 2,
            frames = listOf(
                PlaybackTrickplayFrame(20.0, 0, 0),
                PlaybackTrickplayFrame(0.0, 320, 0)
            )
        )
        val resolved = unsorted.resolve(25.0) ?: error("expected tile")
        assertEquals(0, resolved.frameIndex)
        assertEquals(20.0, resolved.timestampSeconds, 0.0)
        val early = unsorted.resolve(5.0) ?: error("expected tile")
        assertEquals(1, early.frameIndex)
        assertEquals(0.0, early.timestampSeconds, 0.0)
        assertEquals(320, early.sourceX)
    }

    @Test
    fun `invalid manifests and clamping guards prevent broken tiles`() {
        assertNull(manifest(spriteUrl = " ").normalized())
        assertNull(manifest(spriteUrl = " ").resolve(0.0))
        assertNull(manifest(spriteUrl = " ").spriteRequest)
        assertEquals(
            "/api/v1/items/m1/trickplay/sprite.jpg",
            manifest().spriteRequest?.path
        )
        assertEquals("image/jpeg", manifest().spriteRequest?.mimeType)
        assertTrue(manifest().spriteRequest?.cacheable == true)

        assertNull(manifest(thumbWidth = 0).normalized())
        assertNull(manifest(thumbHeight = -1).normalized())
        assertNull(manifest(columns = 0).normalized())
        assertNull(manifest(rows = 0).normalized())
        assertNull(manifest(intervalSeconds = 0).normalized())
        assertNull(manifest(frameCount = -1).normalized())
        assertNull(manifest(frameCount = 0, frames = emptyList()).normalized())
        assertNull(manifest(frameCount = 0, frames = emptyList()).resolve(0.0))
        assertNull(manifest(frameCount = 0, frames = emptyList()).spriteRequest)
        assertNull(
            manifest(
                frameCount = 0,
                frames = listOf(PlaybackTrickplayFrame(0.0, 0, 0))
            ).normalized()
        )
        assertNull(manifest(columns = 0).spriteRequest)

        val clamped = manifest(columns = 2, rows = 1, frameCount = 5)
        val normalized = clamped.normalized() ?: error("expected clamped manifest")
        assertEquals(2, normalized.frameCount)
        assertEquals(2, normalized.frames.size)
        val last = clamped.resolve(99.0) ?: error("expected tile")
        assertEquals(1, last.frameIndex)
        assertEquals(320, last.sourceX)
    }

    @Test
    fun `short frame metadata stays within available frames`() {
        val partial = manifest(
            columns = 10,
            rows = 1,
            intervalSeconds = 10,
            frameCount = 5,
            frames = listOf(PlaybackTrickplayFrame(0.0, 0, 0))
        )
        assertNotNull(partial.normalized())
        val tile = partial.resolve(50.0) ?: error("expected tile")
        assertEquals(0, tile.frameIndex)
        assertEquals(0.0, tile.timestampSeconds, 0.0)
    }
}
