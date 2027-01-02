package blue.mariner.mariner.tv

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.testing.BackDispatcherFixture
import blue.mariner.mariner.tv.login.TvDeviceSignInScreen
import blue.mariner.mariner.tv.login.TvDeviceSignInState
import blue.mariner.mariner.tv.login.verificationQr
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VerificationQrTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `credentials queries fragments and unscannably long addresses stay out of QR`() {
        listOf(
            "https://viewer@tv.example.com/connect",
            "https://tv.example.com/connect?code=ABCD-2345",
            "https://tv.example.com/connect#code",
            "https://tv.example.com/other",
            "https://tv.example.com/${"a".repeat(256)}/connect",
            "file:///connect",
            "invalid address"
        ).forEach { assertNull(verificationQr(it)) }
    }

    @Test
    @Config(qualifiers = "w480dp-h540dp-mdpi")
    fun `compact viewport retains visible address and code without QR`() {
        val server = "http://192.168.1.5:8096"
        val state = TvDeviceSignInState.Waiting("ABCD-2345", "$server/connect")
        val back = BackDispatcherFixture()
        compose.setContent {
            CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides back) {
                MarinerTheme {
                    TvDeviceSignInScreen(state, server, onCancel = {})
                }
            }
        }
        compose.onNodeWithTag("tv-verification-qr").assertDoesNotExist()
        compose.onNodeWithText(state.userCode).assertIsDisplayed()
        compose.onNodeWithText(state.verificationUrl).assertIsDisplayed()
    }

    @Test
    fun `mounted verification address alone renders with quiet zone beside manual code`() {
        val server = "https://tv.example.com/media"
        val address = "$server/connect"
        val state = TvDeviceSignInState.Waiting("ABCD-2345", address)
        val back = BackDispatcherFixture()
        compose.setContent {
            CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides back) {
                MarinerTheme {
                    TvDeviceSignInScreen(state, server, onCancel = {})
                }
            }
        }
        val tag = "tv-verification-qr"
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(state.userCode).assertIsDisplayed()
        compose.onNodeWithText(address).assertIsDisplayed()
        val symbol = compose.onNodeWithTag(tag).assertIsDisplayed()
        val image = symbol.captureToImage().asAndroidBitmap()
        val expected = requireNotNull(verificationQr(address))
        val scale = image.width / (expected.size + 8)
        val origin = (image.width - expected.size * scale) / 2
        assertTrue(scale >= 3 && origin >= scale * 4)
        assertEquals(image.width, image.height)
        for (y in 0 until image.height) {
            for (x in 0 until image.width) {
                val ink = x >= origin &&
                    y >= origin &&
                    expected.getModule((x - origin) / scale, (y - origin) / scale)
                val color = if (ink) MarinerPalette.QrInk else MarinerPalette.QrPaper
                assertEquals(color.toArgb(), image.getPixel(x, y))
            }
        }
        compose.onRoot().captureToImage().asAndroidBitmap()
            .writeTvPreview(tvPreviewDirectory("tv-login").resolve("verification.png"))
    }
}
