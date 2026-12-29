package blue.mariner.mariner.core.design

import android.graphics.Bitmap
import android.graphics.Color
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertTrue

internal fun pngBytes(width: Int, height: Int, color: Int = Color.RED): ByteArray {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    bitmap.eraseColor(color)
    return try {
        encodedBytes(bitmap, Bitmap.CompressFormat.PNG)
    } finally {
        bitmap.recycle()
    }
}

internal fun jpegBytes(bitmap: Bitmap): ByteArray = encodedBytes(bitmap, Bitmap.CompressFormat.JPEG)

private fun encodedBytes(bitmap: Bitmap, format: Bitmap.CompressFormat): ByteArray {
    val output = ByteArrayOutputStream()
    assertTrue(bitmap.compress(format, 100, output))
    return output.toByteArray()
}

internal fun malformedExif(jpeg: ByteArray): ByteArray = byteArrayOf(
    0xFF.toByte(),
    0xD8.toByte(),
    0xFF.toByte(),
    0xE1.toByte(),
    0x00,
    0x08,
    0x00,
    0x01,
    0x02,
    0x03
) + jpeg.drop(2)

internal fun jpegWithOrientation(jpeg: ByteArray, orientation: Int): ByteArray {
    val app1 = byteArrayOf(
        0xFF.toByte(),
        0xD8.toByte(),
        0xFF.toByte(),
        0xE1.toByte(),
        0x00,
        0x22,
        'E'.code.toByte(),
        'x'.code.toByte(),
        'i'.code.toByte(),
        'f'.code.toByte(),
        0x00,
        0x00,
        'I'.code.toByte(),
        'I'.code.toByte(),
        0x2A,
        0x00,
        0x08,
        0x00,
        0x00,
        0x00,
        0x01,
        0x00,
        0x12,
        0x01,
        0x03,
        0x00,
        0x01,
        0x00,
        0x00,
        0x00,
        orientation.toByte(),
        0x00,
        0x00,
        0x00,
        0x00,
        0x00,
        0x00,
        0x00
    )
    return app1 + jpeg.drop(2)
}

internal fun unavailableReason(result: MarinerImageResult): MarinerImageUnavailableReason =
    (result as MarinerImageResult.Unavailable).reason
