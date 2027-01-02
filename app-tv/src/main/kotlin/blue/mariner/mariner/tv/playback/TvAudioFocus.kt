package blue.mariner.mariner.tv.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper

/** One listener per grant so queued callbacks cannot affect a replacement player. */
internal class TvAudioFocus(context: Context, private val changed: (Int) -> Unit) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private var listener: AudioManager.OnAudioFocusChangeListener? = null
    private var abandon: (() -> Unit)? = null

    @Suppress("DEPRECATION") // Fire OS on Android 7 uses the stream-based API.
    fun acquire(): Boolean {
        if (listener != null) return true
        val manager = audio ?: return false
        val callback = object : AudioManager.OnAudioFocusChangeListener {
            override fun onAudioFocusChange(change: Int) {
                if (listener === this) changed(change)
            }
        }
        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                .build()
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attributes)
                .setWillPauseWhenDucked(true)
                .setOnAudioFocusChangeListener(callback, Handler(Looper.getMainLooper()))
                .build()
            abandon = { manager.abandonAudioFocusRequest(request) }
            manager.requestAudioFocus(request)
        } else {
            abandon = { manager.abandonAudioFocus(callback) }
            manager.requestAudioFocus(
                callback,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN
            )
        }
        if (result != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            release()
            return false
        }
        listener = callback
        return true
    }

    fun release() {
        listener = null
        val previous = abandon
        abandon = null
        previous?.invoke()
    }
}
