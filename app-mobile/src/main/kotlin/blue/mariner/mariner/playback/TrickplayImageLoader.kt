package blue.mariner.mariner.playback

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import blue.mariner.mariner.core.playback.PlaybackTrickplayTile
import kotlin.math.max

/** Decodes and crops one trickplay tile from bounded sprite bytes. */
interface TrickplayImageLoader {
    fun decodeTile(spriteBytes: ByteArray, tile: PlaybackTrickplayTile): ImageBitmap?

    /** Releases any cached bitmap state when playback closes or is reconfigured. */
    fun release()
}

/**
 * Production Android bitmap decoder; adds no third-party image dependency.
 * Bounds are decoded first, dimension bombs and non-images are rejected, and
 * oversized-but-plausible sheets are sampled before the full decode.
 */
class AndroidTrickplayImageLoader : TrickplayImageLoader {
    override fun decodeTile(spriteBytes: ByteArray, tile: PlaybackTrickplayTile): ImageBitmap? {
        if (spriteBytes.isEmpty()) return null
        if (tile.width <= 0 || tile.height <= 0 || tile.sourceX < 0 || tile.sourceY < 0) {
            return null
        }
        if (tile.width > MAX_SOURCE_DIMENSION || tile.height > MAX_SOURCE_DIMENSION) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        try {
            BitmapFactory.decodeByteArray(spriteBytes, 0, spriteBytes.size, bounds)
        } catch (_: IllegalArgumentException) {
            return null
        } catch (_: OutOfMemoryError) {
            return null
        }
        val sourceWidth = bounds.outWidth
        val sourceHeight = bounds.outHeight
        if (!acceptsSourceDimensions(sourceWidth, sourceHeight)) return null

        val sampleSize = sampleSizeFor(sourceWidth, sourceHeight)
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
        }
        val decoded = try {
            BitmapFactory.decodeByteArray(spriteBytes, 0, spriteBytes.size, options)
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: OutOfMemoryError) {
            null
        } ?: return null

        val scale = decoded.width.toDouble() / sourceWidth.toDouble()
        val cropX = (tile.sourceX * scale).toInt().coerceAtLeast(0)
        val cropY = (tile.sourceY * scale).toInt().coerceAtLeast(0)
        val cropWidth = max(1, (tile.width * scale).toInt())
        val cropHeight = max(1, (tile.height * scale).toInt())
        if (cropX.toLong() + cropWidth > decoded.width ||
            cropY.toLong() + cropHeight > decoded.height
        ) {
            decoded.recycle()
            return null
        }
        val cropped = try {
            Bitmap.createBitmap(decoded, cropX, cropY, cropWidth, cropHeight)
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }
        if (cropped == null) {
            decoded.recycle()
            return null
        }
        if (cropped !== decoded) decoded.recycle()
        return cropped.asImageBitmap()
    }

    private fun sampleSizeFor(width: Int, height: Int): Int {
        var sample = 1
        while (width.toLong() / sample * (height.toLong() / sample) > MAX_DECODED_PIXELS) {
            sample *= 2
            if (sample >= MAX_SAMPLE_SIZE) return MAX_SAMPLE_SIZE
        }
        return sample
    }

    override fun release() = Unit

    companion object {
        /** Maximum accepted sprite sheet edge in pixels. */
        const val MAX_SOURCE_DIMENSION: Int = 8_192

        /** Maximum accepted source sheet pixels; larger bounds are rejected as bombs. */
        const val MAX_SOURCE_PIXELS: Long = 16_777_216L

        /** Target decoded bitmap pixel budget before sampling. */
        const val MAX_DECODED_PIXELS: Long = 4_194_304L

        private const val MAX_SAMPLE_SIZE = 64

        /** Bounds check shared by the decoder and dimension-bomb tests. */
        fun acceptsSourceDimensions(width: Int, height: Int): Boolean {
            if (width <= 0 || height <= 0) return false
            if (width > MAX_SOURCE_DIMENSION || height > MAX_SOURCE_DIMENSION) return false
            return width.toLong() * height.toLong() <= MAX_SOURCE_PIXELS
        }
    }
}
