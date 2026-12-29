package blue.mariner.mariner.playback

import android.content.Context
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.playback.PlaybackMediaRequest
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackSource
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [PlaybackLocalMediaTest.CancelledPlayer::class])
class PlaybackLocalMediaTest {
    class Cancelled(val player: ExoPlayer) : CancellationException("Cancelled during preparation")

    @Implements(className = "androidx.media3.exoplayer.ExoPlayerImpl", isInAndroidSdk = false)
    class CancelledPlayer {
        @RealObject
        lateinit var player: ExoPlayer

        @Implementation
        fun prepare(): Unit = throw Cancelled(player)
    }

    @Test
    fun `cancelled local preparation releases its player and propagates cancellation`() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val request = PlaybackMediaRequest(
            PlaybackSource("file:///sample.mp4", PlaybackMode.Direct)
        )
        val cancelled = assertThrows(Cancelled::class.java) {
            PlaybackLocalMedia.createPlayer(context, request, 0L, false)
        }
        try {
            assertTrue(cancelled.player.isReleased)
        } finally {
            if (!cancelled.player.isReleased) cancelled.player.release()
        }
    }
}
