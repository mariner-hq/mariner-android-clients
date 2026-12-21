package blue.mariner.mariner.core.playback

import kotlin.math.floor
import kotlin.math.min

/**
 * One trickplay frame entry from the server manifest:
 * `{ "t": seconds, "x": px, "y": px }`.
 */
data class PlaybackTrickplayFrame(val timestampSeconds: Double, val x: Int, val y: Int)

/**
 * Request descriptor for the sprite sheet. [path] is the server
 * `TrickplayManifestResponse.sprite_url` (relative to the API root). Map it
 * to `GET /api/v1/items/{item_id}/trickplay/sprite.jpg` through the
 * `core:api` scoped media request helper; the server serves `image/jpeg` with
 * `Cache-Control: public, max-age=86400` and returns 404 when no sprite has
 * been generated.
 */
data class PlaybackTrickplaySpriteRequest(
    val path: String,
    val mimeType: String = "image/jpeg",
    val cacheable: Boolean = true
) {
    init {
        require(path.isNotBlank()) { "trickplay sprite path must not be blank" }
    }
}

/** Resolved sprite-sheet crop for one playback position. */
data class PlaybackTrickplayTile(
    val frameIndex: Int,
    val timestampSeconds: Double,
    val column: Int,
    val row: Int,
    val sourceX: Int,
    val sourceY: Int,
    val width: Int,
    val height: Int
)

/**
 * Trickplay manifest from `GET /api/v1/items/{item_id}/trickplay`.
 *
 * This model is independent of `core:api` DTOs. Map the server
 * `TrickplayManifestResponse` fields as follows:
 *
 * - `sprite_url` -> [spriteUrl]
 * - `thumb_width` -> [thumbWidth]
 * - `thumb_height` -> [thumbHeight]
 * - `tile_columns` -> [tileColumns]
 * - `tile_rows` -> [tileRows]
 * - `interval_seconds` -> [intervalSeconds]
 * - `frame_count` -> [frameCount] (clamp to Int range; reject negatives)
 * - `frames` -> [frames] parsed from `{t, x, y}` entries; pass an empty list
 *   when the server returns malformed or empty frames JSON so the interval
 *   fallback still resolves tiles
 *
 * Invalid dimensions, columns, rows, interval, zero/negative frame counts make
 * [normalized] return null, so zero-frame manifests are unavailable and callers
 * never divide by zero or render a broken tile. [frameCount] is clamped to the
 * sprite grid capacity and to the available valid frame metadata; a valid
 * positive frame count with empty frames keeps the interval fallback.
 */
data class PlaybackTrickplayManifest(
    val spriteUrl: String,
    val thumbWidth: Int,
    val thumbHeight: Int,
    val tileColumns: Int,
    val tileRows: Int,
    val intervalSeconds: Int,
    val frameCount: Int,
    val frames: List<PlaybackTrickplayFrame> = emptyList()
) {
    /** Sprite request descriptor, or null when the manifest is unusable. */
    val spriteRequest: PlaybackTrickplaySpriteRequest?
        get() = if (normalized() == null) {
            null
        } else {
            PlaybackTrickplaySpriteRequest(path = spriteUrl.trim())
        }

    /**
     * Validates the manifest, clamps [frameCount] to the grid capacity, and
     * replaces malformed frame entries with deterministic interval/grid
     * values. Returns null when the manifest cannot render any tile,
     * including zero-frame and negative-frame manifests.
     */
    fun normalized(): PlaybackTrickplayManifest? {
        if (spriteUrl.isBlank()) return null
        if (thumbWidth <= 0 || thumbHeight <= 0) return null
        if (tileColumns <= 0 || tileRows <= 0) return null
        if (intervalSeconds <= 0) return null
        if (frameCount <= 0) return null

        val capacity = min(
            tileColumns.toLong() * tileRows.toLong(),
            Int.MAX_VALUE.toLong()
        )
        val clampedCount = min(frameCount.toLong(), capacity).toInt()
        if (clampedCount == 0) return null
        val rawFrames = frames.take(clampedCount)
        if (rawFrames.isEmpty()) {
            return copy(frameCount = clampedCount, frames = emptyList())
        }
        val sanitized = rawFrames.mapIndexed { index, frame ->
            if (frame.timestampSeconds.isFinite() &&
                frame.timestampSeconds >= 0.0 &&
                frame.x >= 0 &&
                frame.y >= 0
            ) {
                frame
            } else {
                fallbackFrame(index)
            }
        }
        return copy(frameCount = clampedCount, frames = sanitized)
    }

    /**
     * Resolves the source tile at [positionSeconds].
     *
     * Uses valid frame timestamps when present (last frame whose timestamp is
     * at or before the position, first frame before the first timestamp, and
     * clamped to the last frame after the end). Falls back to
     * `floor(position / interval)` clamped to the last frame when frames are
     * missing, and always derives row/column grid coordinates from the frame
     * index. Non-finite positions or unusable manifests return null.
     */
    fun resolve(positionSeconds: Double): PlaybackTrickplayTile? {
        if (!positionSeconds.isFinite()) return null
        val normalized = normalized() ?: return null
        val count = normalized.frameCount
        if (count <= 0) return null
        val position = positionSeconds.coerceAtLeast(0.0)
        val frames = normalized.frames

        val frameIndex: Int
        val timestampSeconds: Double
        val sourceX: Int
        val sourceY: Int
        if (frames.isNotEmpty()) {
            frameIndex = frameIndexForPosition(frames, position)
            val frame = frames[frameIndex]
            timestampSeconds = frame.timestampSeconds
            sourceX = frame.x
            sourceY = frame.y
        } else {
            val rawIndex = floor(position / normalized.intervalSeconds.toDouble())
            frameIndex = when {
                !rawIndex.isFinite() || rawIndex >= (count - 1).toDouble() -> count - 1
                rawIndex <= 0.0 -> 0
                else -> rawIndex.toInt()
            }
            timestampSeconds = frameIndex.toDouble() * normalized.intervalSeconds
            val column = frameIndex % normalized.tileColumns
            val row = frameIndex / normalized.tileColumns
            sourceX = safePixelOffset(column, normalized.thumbWidth)
            sourceY = safePixelOffset(row, normalized.thumbHeight)
        }
        if (frameIndex !in 0 until count) return null
        return PlaybackTrickplayTile(
            frameIndex = frameIndex,
            timestampSeconds = timestampSeconds,
            column = frameIndex % normalized.tileColumns,
            row = frameIndex / normalized.tileColumns,
            sourceX = sourceX,
            sourceY = sourceY,
            width = normalized.thumbWidth,
            height = normalized.thumbHeight
        )
    }

    private fun frameIndexForPosition(frames: List<PlaybackTrickplayFrame>, position: Double): Int {
        if (isTimestampOrdered(frames)) {
            var low = 0
            var high = frames.size - 1
            var best = 0
            while (low <= high) {
                val mid = low + (high - low) / 2
                if (frames[mid].timestampSeconds <= position) {
                    best = mid
                    low = mid + 1
                } else {
                    high = mid - 1
                }
            }
            return best
        }
        var best = 0
        var bestTimestamp = Double.NEGATIVE_INFINITY
        var found = false
        frames.forEachIndexed { index, frame ->
            if (frame.timestampSeconds <= position && frame.timestampSeconds > bestTimestamp) {
                best = index
                bestTimestamp = frame.timestampSeconds
                found = true
            }
        }
        return if (found) best else 0
    }

    private fun isTimestampOrdered(frames: List<PlaybackTrickplayFrame>): Boolean {
        for (index in 1 until frames.size) {
            if (frames[index - 1].timestampSeconds > frames[index].timestampSeconds) {
                return false
            }
        }
        return true
    }

    private fun fallbackFrame(index: Int): PlaybackTrickplayFrame {
        val column = index % tileColumns
        val row = index / tileColumns
        return PlaybackTrickplayFrame(
            timestampSeconds = index.toDouble() * intervalSeconds,
            x = safePixelOffset(column, thumbWidth),
            y = safePixelOffset(row, thumbHeight)
        )
    }

    private fun safePixelOffset(index: Int, size: Int): Int =
        (index.toLong() * size.toLong()).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
}
