package blue.mariner.mariner.core.playback

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource

/**
 * Stateless Media3/ExoPlayer boundary for core playback. The app shell keeps
 * the player view and UI; this boundary only translates a typed
 * [PlaybackMediaRequest] into Media3 data sources, media sources and an
 * ExoPlayer setup.
 *
 * Headers come only from the caller's [PlaybackMediaRequest] and are passed to
 * `DefaultHttpDataSource.Factory` for that request. Nothing here stores the
 * request or logs header values. Cross-protocol redirects stay disabled.
 */
object PlaybackMedia3Boundary {
    /** Builds the HTTP data source factory carrying the request's scoped headers. */
    fun createDataSourceFactory(request: PlaybackMediaRequest): HttpDataSource.Factory {
        val factory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(false)
        val headers = request.headerMap()
        if (headers.isNotEmpty()) {
            factory.setDefaultRequestProperties(headers)
        }
        return factory
    }

    /** Builds an HLS source for Hls mode and a progressive source for Direct. */
    fun createMediaSource(request: PlaybackMediaRequest): MediaSource {
        val dataSourceFactory = createDataSourceFactory(request)
        val mediaItem = MediaItem.fromUri(request.source.url)
        return when (request.source.mode) {
            PlaybackMode.Hls -> HlsMediaSource.Factory(dataSourceFactory)
                .createMediaSource(mediaItem)
            PlaybackMode.Direct -> ProgressiveMediaSource.Factory(dataSourceFactory)
                .createMediaSource(mediaItem)
        }
    }

    /** Exposes the plain ExoPlayer builder for callers that wire their own source. */
    fun createPlayerBuilder(context: Context): ExoPlayer.Builder = ExoPlayer.Builder(context)

    /**
     * Builds an ExoPlayer with the request's media source attached and prepared.
     * The caller owns the returned player and its lifecycle.
     */
    fun createPlayer(
        context: Context,
        request: PlaybackMediaRequest,
        startPositionMs: Long = 0L,
        playWhenReady: Boolean = false
    ): ExoPlayer {
        require(startPositionMs >= 0L) { "start position must be non-negative" }
        val player = createPlayerBuilder(context).build()
        player.setMediaSource(createMediaSource(request))
        if (startPositionMs > 0L) {
            player.seekTo(startPositionMs)
        }
        player.playWhenReady = playWhenReady
        player.prepare()
        return player
    }
}
