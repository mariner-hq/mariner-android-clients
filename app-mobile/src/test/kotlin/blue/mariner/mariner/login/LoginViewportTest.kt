package blue.mariner.mariner.login

import org.junit.Assert.assertEquals
import org.junit.Test

class LoginViewportTest {
    @Test
    fun `field already inside the safe margins needs no scroll`() {
        assertEquals(
            0f,
            LoginViewport.scrollDistance(
                offset = 20f,
                size = 64f,
                containerSize = 97f,
                margin = 8f
            ),
            0.001f
        )
    }

    @Test
    fun `field below the viewport scrolls until its bottom clears the margin`() {
        assertEquals(
            51f,
            LoginViewport.scrollDistance(
                offset = 76f,
                size = 64f,
                containerSize = 97f,
                margin = 8f
            ),
            0.001f
        )
    }

    @Test
    fun `field above the viewport scrolls back until its top clears the margin`() {
        assertEquals(
            -28f,
            LoginViewport.scrollDistance(
                offset = -20f,
                size = 64f,
                containerSize = 97f,
                margin = 8f
            ),
            0.001f
        )
    }

    @Test
    fun `short viewport clamps margin so the full field remains visible`() {
        assertEquals(
            47f,
            LoginViewport.scrollDistance(
                offset = 50f,
                size = 64f,
                containerSize = 70f,
                margin = 8f
            ),
            0.001f
        )
        assertEquals(
            0f,
            LoginViewport.scrollDistance(
                offset = 3f,
                size = 64f,
                containerSize = 70f,
                margin = 8f
            ),
            0.001f
        )
    }

    @Test
    fun `field taller than the viewport aligns its top to keep the label visible`() {
        assertEquals(
            -12f,
            LoginViewport.scrollDistance(
                offset = -12f,
                size = 70f,
                containerSize = 60f,
                margin = 8f
            ),
            0.001f
        )
        assertEquals(
            15f,
            LoginViewport.scrollDistance(
                offset = 15f,
                size = 70f,
                containerSize = 60f,
                margin = 8f
            ),
            0.001f
        )
    }

    @Test
    fun `invalid geometry never scrolls`() {
        assertEquals(0f, LoginViewport.scrollDistance(10f, 0f, 97f, 8f), 0.001f)
        assertEquals(0f, LoginViewport.scrollDistance(10f, 64f, 0f, 8f), 0.001f)
        assertEquals(0f, LoginViewport.scrollDistance(Float.NaN, 64f, 97f, 8f), 0.001f)
    }
}
