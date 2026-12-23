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
 * an exact downscale to the rendition's largest side. Sample sizes stay at
 * powers of two (Android's documented `inSampleSize` rounding) and a final
 * scaled copy enforces the exact cap while preserving aspect ratio.
 */
internal object MarinerImageDecoder {
    fun decode(bytes: ByteArray, maxPixelSize: Int, maxDecodedPixels: Long): Bitmap? {
        if (bytes.isEmpty()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val width = bounds.outWidth
        val height = bounds.outHeight
        if (width <= 0 || height <= 0) return null
        val pixels = width.toLong() * height.toLong()
        if (pixels <= 0L || pixels > maxDecodedPixels) return null
        val largest = maxOf(width, height)
        val desiredSample = ceilDivide(largest, maxPixelSize).coerceAtLeast(1)
        val sampleSize = if (desiredSample <= 1) {
            1
        } else {
            Integer.highestOneBit(desiredSample)
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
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
        if (decoded.width <= 0 || decoded.height <= 0) {
            decoded.recycle()
            return null
        }
        val oriented = applyExifOrientation(decoded, readExifOrientation(bytes))
            ?: run {
                decoded.recycle()
                return null
            }
        if (oriented !== decoded) decoded.recycle()
        return scaleToMaxSide(oriented, maxPixelSize)
    }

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
        val scaled = try {
            bitmap.scale(targetWidth, targetHeight)
        } catch (_: OutOfMemoryError) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } ?: return null
        if (scaled !== bitmap) bitmap.recycle()
        return scaled
    }

    private fun ceilDivide(numerator: Int, denominator: Int): Int =
        ((numerator.toLong() + denominator - 1L) / denominator).toInt()

    private val JPEG_SOI_0 = 0xFF.toByte()
    private val JPEG_SOI_1 = 0xD8.toByte()
}
