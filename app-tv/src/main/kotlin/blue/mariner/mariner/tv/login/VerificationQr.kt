package blue.mariner.mariner.tv.login

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import io.nayuki.qrcodegen.QrCode
import java.net.URI
import java.net.URISyntaxException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val QUIET_ZONE = 4
private const val MAX_ADDRESS_LENGTH = 256

/** Only the address from core:api enters the encoder. Longer mounts retain manual sign-in. */
internal fun verificationQr(address: String): QrCode? {
    if (address.length > MAX_ADDRESS_LENGTH) return null
    val uri = try {
        URI(address)
    } catch (_: URISyntaxException) {
        return null
    }
    if (uri.scheme !in setOf("https", "http") ||
        uri.host == null ||
        uri.rawUserInfo != null ||
        uri.rawQuery != null ||
        uri.rawFragment != null ||
        !uri.rawPath.endsWith("/connect")
    ) {
        return null
    }
    return QrCode.encodeText(address, QrCode.Ecc.MEDIUM)
}

@Composable
internal fun rememberVerificationQr(address: String): QrCode? = key(address) {
    produceState<QrCode?>(null) {
        value = withContext(Dispatchers.Default) { verificationQr(address) }
    }.value
}

@Composable
internal fun VerificationQr(code: QrCode) {
    Canvas(Modifier.size(MarinerSpacing.authBrandMaxWidth).testTag("tv-verification-qr")) {
        val scale = size.minDimension.toInt() / (code.size + 2 * QUIET_ZONE)
        val origin = (size.minDimension.toInt() - code.size * scale) / 2
        val module = Size(scale.toFloat(), scale.toFloat())
        drawRect(MarinerPalette.QrPaper)
        for (y in 0 until code.size) {
            for (x in 0 until code.size) {
                if (code.getModule(x, y)) {
                    drawRect(
                        MarinerPalette.QrInk,
                        Offset((origin + x * scale).toFloat(), (origin + y * scale).toFloat()),
                        module
                    )
                }
            }
        }
    }
}
