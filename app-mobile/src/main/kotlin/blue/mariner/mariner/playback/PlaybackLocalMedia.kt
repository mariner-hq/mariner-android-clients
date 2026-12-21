package blue.mariner.mariner.playback

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import blue.mariner.mariner.core.playback.PlaybackMedia3Boundary
import blue.mariner.mariner.core.playback.PlaybackMediaRequest
import blue.mariner.mariner.core.playback.PlaybackMode

/** Builds header-free progressive Media3 players for verified local files. */
object PlaybackLocalMedia {
    fun isLocalFileRequest(request: PlaybackMediaRequest): Boolean {
        if (request.source.mode != PlaybackMode.Direct) return false
        val url = request.source.url.trim()
        return url.startsWith("file:", ignoreCase = true)
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun createPlayer(
        context: Context,
        request: PlaybackMediaRequest,
        startPositionMs: Long,
        playWhenReady: Boolean
    ): ExoPlayer {
        require(startPositionMs >= 0L) { "start position must be non-negative" }
        val player = PlaybackMedia3Boundary.createPlayerBuilder(context).build()
        val dataSourceFactory = DefaultDataSource.Factory(context)
        val mediaSource = ProgressiveMediaSource.Factory(dataSourceFactory)
            .createMediaSource(MediaItem.fromUri(request.source.url))
        player.setMediaSource(mediaSource)
        player.seekTo(startPositionMs)
        player.playWhenReady = playWhenReady
        player.prepare()
        return player
    }
}
