package blue.mariner.mariner.login

import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.ui.unit.Dp

/**
 * Scroll geometry for the sign-in form. Focused fields are kept fully inside
 * the safe viewport, with breathing room when the viewport is tall enough.
 */
internal object LoginViewport {
    fun scrollDistance(offset: Float, size: Float, containerSize: Float, margin: Float): Float {
        if (containerSize <= 0f || size <= 0f || !size.isFinite() || !offset.isFinite()) {
            return 0f
        }
        if (size >= containerSize) {
            return offset
        }
        val safeMargin = margin.coerceIn(0f, (containerSize - size) / 2f)
        val safeStart = safeMargin
        val safeEnd = containerSize - safeMargin
        val rectEnd = offset + size
        return when {
            offset < safeStart -> offset - safeStart
            rectEnd > safeEnd -> rectEnd - safeEnd
            else -> 0f
        }
    }
}

internal class LoginViewportBringIntoViewSpec(private val margin: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        LoginViewport.scrollDistance(
            offset = offset,
            size = size,
            containerSize = containerSize,
            margin = margin
        )
}

internal data class LoginViewportRequest(
    val focusedField: LoginField?,
    val width: Dp,
    val height: Dp,
    val layout: LoginLayout,
    val step: LoginStep,
    val notice: String?,
    val maintenanceNotice: String?,
    val errorMessage: String?,
    val failureTarget: LoginField?,
    val cleartextWarning: Boolean,
    val usernameLength: Int,
    val passwordLength: Int,
    val isSubmitting: Boolean
)
