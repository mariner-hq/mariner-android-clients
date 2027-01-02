package blue.mariner.mariner.playback

import android.app.PictureInPictureParams
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class VideoPictureInPictureTest {
    class Host : ComponentActivity() {
        var requests = 0
        var accept = true
        var lastRequest: PictureInPictureParams? = null

        override fun enterPictureInPictureMode(params: PictureInPictureParams): Boolean {
            requests++
            lastRequest = params
            return accept
        }
    }

    private val video = Rect(0f, 0f, 320f, 180f)
    private val controller = Robolectric.buildActivity(Host::class.java).setup()
    private val host = controller.get()

    private fun window(supported: Boolean = true): VideoPictureInPicture {
        shadowOf(host.packageManager).setSystemFeature(
            PackageManager.FEATURE_PICTURE_IN_PICTURE,
            supported
        )
        return VideoPictureInPicture(host)
    }

    @Test
    fun `unsupported and denied requests leave the player in place`() {
        assertFalse(window(false).enter(video))
        assertEquals(0, host.requests)
        host.accept = false
        val pip = window()
        assertFalse(pip.enter(video))
        assertFalse(pip.active)
        controller.pause()
        assertFalse(pip.enter(video))
        pip.stopped()
        assertEquals(1, host.requests)
        assertFalse(host.isFinishing)
    }

    @Test
    @Config(sdk = [35])
    fun `expansion retains the player and later background does not dismiss it`() {
        val pip = window()
        var closes = 0
        pip.bind { closes++ }
        assertEquals(0, host.requests)
        assertTrue(pip.enter(video))
        val request = requireNotNull(host.lastRequest)
        assertFalse(request.isAutoEnterEnabled)
        assertEquals(android.graphics.Rect(0, 0, 320, 180), request.sourceRectHint)
        assertFalse(pip.enter(video))
        assertEquals(1, host.requests)
        controller.pause()
        pip.modeChanged(false)
        controller.resume()
        pip.resumed()
        controller.pause()
        pip.stopped()
        assertFalse(pip.active)
        assertEquals(0, closes)
        assertFalse(host.isFinishing)
    }

    @Test
    fun `dismissal closes once even if mode changes before stop`() {
        val pip = window()
        var closes = 0
        pip.bind { closes++ }
        assertTrue(pip.enter(video))
        controller.pause()
        pip.modeChanged(false)
        pip.stopped()
        pip.stopped()
        assertEquals(1, closes)
        assertTrue(host.isFinishing)
    }

    @Test
    fun `removing the signed in player retires its pinned window`() {
        val pip = window()
        assertTrue(pip.enter(video))
        pip.unbind()
        assertTrue(host.isFinishing)
    }
}
