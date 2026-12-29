package blue.mariner.mariner.core.design

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.core.graphics.scale
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayInputStream
import java.io.IOException
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Decodes artwork bytes with bounded pixel checks, JPEG EXIF orientation and
 * a downscale to the rendition's largest side. Sample sizes stay at powers
 * of two (Android's documented `inSampleSize` rounding). If the intermediate
 * budget requires a smaller result, keep its native size without upscaling.
 */
internal object MarinerImageDecoder {
    // At most 16 MiB of sampled ARGB_8888 pixels, separate from the source pixel limit.
    private const val MAX_INTERMEDIATE_PIXELS = 2048L * 2048L

    fun decode(bytes: ByteArray, maxPixelSize: Int, maxDecodedPixels: Long): Bitmap? {
        if (bytes.isEmpty() || maxPixelSize <= 0) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val width = bounds.outWidth
        val height = bounds.outHeight
        if (width <= 0 || height <= 0) return null
        val pixels = width.toLong() * height.toLong()
        if (pixels <= 0L || pixels > maxDecodedPixels) return null
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize(width, height, maxPixelSize)
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
        }
        val decoded = try {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        } catch (_: OutOfMemoryError) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } ?: return null
        if (decoded.width <= 0 ||
            decoded.height <= 0 ||
            decoded.width.toLong() * decoded.height > MAX_INTERMEDIATE_PIXELS
        ) {
            decoded.recycle()
            return null
        }
        // EXIF only swaps or reflects axes. Scale first so rotation never duplicates
        // the larger intermediate bitmap, and release owned pixels on failures too.
        val scaled = scaleToMaxSide(decoded, maxPixelSize)
        if (scaled !== decoded) decoded.recycle()
        if (scaled == null) return null
        val oriented = applyExifOrientation(scaled, readExifOrientation(bytes))
        if (oriented !== scaled) scaled.recycle()
        return oriented
    }

    internal fun sampleSize(width: Int, height: Int, maxPixelSize: Int): Int {
        // Round down first: a sample of 2 for an 801px card would discard half its detail.
        val ratio = maxOf(width, height) / maxPixelSize
        var sample = Integer.highestOneBit(ratio.coerceAtLeast(1))

        // Codecs can round each axis up independently, especially for odd JPEG sizes.
        while (sampledSide(width, sample) * sampledSide(height, sample) > MAX_INTERMEDIATE_PIXELS) {
            sample *= 2
        }
        return sample
    }

    private fun sampledSide(side: Int, sample: Int): Long = (side.toLong() + sample - 1) / sample

    private fun readExifOrientation(bytes: ByteArray): Int {
        if (bytes.size < 2 ||
            bytes[0] != JPEG_SOI_0 ||
            bytes[1] != JPEG_SOI_1
        ) {
            return ExifInterface.ORIENTATION_NORMAL
        }
        return try {
            val exif = ExifInterface(ByteArrayInputStream(bytes))
            exif.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        } catch (_: IOException) {
            ExifInterface.ORIENTATION_NORMAL
        } catch (_: RuntimeException) {
            ExifInterface.ORIENTATION_NORMAL
        }
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap? {
        if (orientation == ExifInterface.ORIENTATION_NORMAL ||
            orientation == ExifInterface.ORIENTATION_UNDEFINED
        ) {
            return bitmap
        }
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
                matrix.setRotate(180f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(-90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
            else -> return bitmap
        }
        return try {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        } catch (_: OutOfMemoryError) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun scaleToMaxSide(bitmap: Bitmap, maxPixelSize: Int): Bitmap? {
        val largest = maxOf(bitmap.width, bitmap.height)
        if (largest <= maxPixelSize) return bitmap
        val targetWidth: Int
        val targetHeight: Int
        if (bitmap.width >= bitmap.height) {
            targetWidth = maxPixelSize
            targetHeight = max(
                1,
                (bitmap.height.toDouble() * maxPixelSize / bitmap.width).roundToInt()
            )
        } else {
            targetHeight = maxPixelSize
            targetWidth = max(
                1,
                (bitmap.width.toDouble() * maxPixelSize / bitmap.height).roundToInt()
            )
        }
        return try {
            bitmap.scale(targetWidth, targetHeight)
        } catch (_: OutOfMemoryError) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private val JPEG_SOI_0 = 0xFF.toByte()
    private val JPEG_SOI_1 = 0xD8.toByte()
}
