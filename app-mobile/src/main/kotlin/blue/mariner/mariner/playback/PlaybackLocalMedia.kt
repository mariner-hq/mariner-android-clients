package blue.mariner.mariner.playback

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import blue.mariner.mariner.core.playback.LocalMediaExtractors
import blue.mariner.mariner.core.playback.PlaybackMedia3Boundary
import blue.mariner.mariner.core.playback.PlaybackMediaRequest
import blue.mariner.mariner.core.playback.PlaybackMode
import java.io.File
import java.net.URI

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
    ): ExoPlayer = PlaybackMedia3Boundary.createPreparedPlayer(
        context,
        startPositionMs,
        playWhenReady
    ) {
        val dataSourceFactory = DefaultDataSource.Factory(context)
        val extractors = LocalMediaExtractors(File(URI(request.source.url)))
        ProgressiveMediaSource.Factory(dataSourceFactory, extractors)
            .createMediaSource(MediaItem.fromUri(request.source.url))
    }
}
