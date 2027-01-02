package blue.mariner.mariner.core.playback

import androidx.media3.common.Timeline
import androidx.media3.exoplayer.source.ForwardingTimeline
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.WrappingMediaSource

/**
 * Media3 can replace an explicit zero seek with the live default when the
 * placeholder timeline resolves. For a growing Mariner transcode, window
 * zero already represents the requested content time. Keep that default
 * while the window still starts at the session origin.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class AnchoredHlsMediaSource(source: MediaSource) : WrappingMediaSource(source) {
    override fun onChildSourceInfoRefreshed(newTimeline: Timeline) {
        refreshSourceInfo(object : ForwardingTimeline(newTimeline) {
            override fun getWindow(
                index: Int,
                window: Window,
                defaultPositionProjectionUs: Long
            ): Window {
                super.getWindow(index, window, defaultPositionProjectionUs)
                if (window.isLive && window.isDynamic && window.positionInFirstPeriodUs == 0L) {
                    window.defaultPositionUs = 0L
                }
                return window
            }
        })
    }
}
