package blue.mariner.mariner.core.design

import android.graphics.Bitmap
import android.graphics.Color
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MarinerImageDecoderTest {
    @Test
    fun `all exif orientation values transform decoded pixels`() {
        val jpeg = jpegBytes(quadrantSource(40, 20))
        val expectedOrder = mapOf(
            1 to listOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW),
            2 to listOf(Color.GREEN, Color.RED, Color.YELLOW, Color.BLUE),
            3 to listOf(Color.YELLOW, Color.BLUE, Color.GREEN, Color.RED),
            4 to listOf(Color.BLUE, Color.YELLOW, Color.RED, Color.GREEN),
            5 to listOf(Color.RED, Color.BLUE, Color.GREEN, Color.YELLOW),
            6 to listOf(Color.BLUE, Color.RED, Color.YELLOW, Color.GREEN),
            7 to listOf(Color.YELLOW, Color.GREEN, Color.BLUE, Color.RED),
            8 to listOf(Color.GREEN, Color.YELLOW, Color.RED, Color.BLUE)
        )

        for ((orientation, expectedCorners) in expectedOrder) {
            val decoded = requireNotNull(
                MarinerImageDecoder.decode(
                    bytes = jpegWithOrientation(jpeg, orientation),
                    maxPixelSize = 100,
                    maxDecodedPixels = 1_000_000L
                )
            )
            val expectedWidth = if (orientation in 5..8) 20 else 40
            val expectedHeight = if (orientation in 5..8) 40 else 20
            assertEquals(expectedWidth, decoded.width)
            assertEquals(expectedHeight, decoded.height)
            val corners = listOf(
                decoded.getPixel(expectedWidth / 4, expectedHeight / 4),
                decoded.getPixel(expectedWidth * 3 / 4, expectedHeight / 4),
                decoded.getPixel(expectedWidth / 4, expectedHeight * 3 / 4),
                decoded.getPixel(expectedWidth * 3 / 4, expectedHeight * 3 / 4)
            )
            corners.zip(expectedCorners).forEachIndexed { index, (actual, expected) ->
                assertColorMatches(
                    expected = expected,
                    actual = actual,
                    message = "orientation $orientation corner $index"
                )
            }
        }
    }

    @Test
    fun `malformed and unknown exif metadata falls back to unrotated decode`() {
        val source = Bitmap.createBitmap(6, 4, Bitmap.Config.ARGB_8888)
        source.eraseColor(Color.GREEN)
        val jpeg = jpegBytes(source)
        val malformed = byteArrayOf(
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
        val malformedDecoded = requireNotNull(
            MarinerImageDecoder.decode(malformed, 100, 1_000_000L)
        )
        assertEquals(6, malformedDecoded.width)
        assertEquals(4, malformedDecoded.height)
        assertColorMatches(
            Color.GREEN,
            malformedDecoded.getPixel(3, 2),
            "malformed exif"
        )

        val truncated = byteArrayOf(
            0xFF.toByte(),
            0xD8.toByte(),
            0xFF.toByte(),
            0xE1.toByte(),
            0x00,
            0x0C,
            'E'.code.toByte(),
            'x'.code.toByte(),
            'i'.code.toByte(),
            'f'.code.toByte(),
            0x00,
            0x00,
            'I'.code.toByte(),
            'I'.code.toByte(),
            0x2A,
            0x00
        ) + jpeg.drop(2)
        val truncatedDecoded = requireNotNull(
            MarinerImageDecoder.decode(truncated, 100, 1_000_000L)
        )
        assertEquals(6, truncatedDecoded.width)
        assertEquals(4, truncatedDecoded.height)

        val unknownOrientation = requireNotNull(
            MarinerImageDecoder.decode(
                bytes = jpegWithOrientation(jpeg, 99),
                maxPixelSize = 100,
                maxDecodedPixels = 1_000_000L
            )
        )
        assertEquals(6, unknownOrientation.width)
        assertEquals(4, unknownOrientation.height)
    }

    @Test
    fun `bounded decode rejects invalid payloads and caps dimensions`() {
        assertNull(MarinerImageDecoder.decode(ByteArray(0), 100, 1_000_000L))
        assertNull(MarinerImageDecoder.decode(ByteArray(32) { 7 }, 100, 1_000_000L))

        val jpeg = jpegBytes(quadrantSource(64, 32))
        assertNull(MarinerImageDecoder.decode(jpeg, 100, 64L * 32L - 1L))

        val capped = requireNotNull(MarinerImageDecoder.decode(jpeg, 24, 1_000_000L))
        assertEquals(24, capped.width)
        assertEquals(12, capped.height)

        val uncapped = requireNotNull(MarinerImageDecoder.decode(jpeg, 100, 1_000_000L))
        assertEquals(64, uncapped.width)
        assertEquals(32, uncapped.height)
    }

    private fun quadrantSource(width: Int, height: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val top = y < height / 2
                val left = x < width / 2
                val color = when {
                    left && top -> Color.RED
                    !left && top -> Color.GREEN
                    left && !top -> Color.BLUE
                    else -> Color.YELLOW
                }
                bitmap.setPixel(x, y, color)
            }
        }
        return bitmap
    }

    private fun assertColorMatches(expected: Int, actual: Int, message: String) {
        val red = Color.red(actual)
        val green = Color.green(actual)
        val blue = Color.blue(actual)
        val matches = when (expected) {
            Color.RED -> red > 180 && green < 80 && blue < 80
            Color.GREEN -> green > 180 && red < 80 && blue < 80
            Color.BLUE -> blue > 180 && red < 80 && green < 80
            Color.YELLOW -> red > 180 && green > 180 && blue < 80
            else -> false
        }
        val description = "$message expected ${colorName(expected)} " +
            "but was ($red, $green, $blue)"
        assertTrue(description, matches)
    }

    private fun colorName(color: Int): String = when (color) {
        Color.RED -> "red"
        Color.GREEN -> "green"
        Color.BLUE -> "blue"
        Color.YELLOW -> "yellow"
        else -> color.toString()
    }

    private fun jpegWithOrientation(jpeg: ByteArray, orientation: Int): ByteArray {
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

    private fun jpegBytes(bitmap: Bitmap): ByteArray {
        val output = ByteArrayOutputStream()
        assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 100, output))
        return output.toByteArray()
    }
}
