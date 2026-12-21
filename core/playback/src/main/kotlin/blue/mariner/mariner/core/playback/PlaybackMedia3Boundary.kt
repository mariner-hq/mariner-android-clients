package blue.mariner.mariner.core.playback

import android.content.Context
import android.net.Uri
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import androidx.media3.extractor.text.SubtitleExtractor

/**
 * Stateless Media3/ExoPlayer boundary for core playback. The app shell keeps
 * the player view and UI; this boundary only translates a typed
 * [PlaybackMediaRequest] into Media3 data sources, media sources and an
 * ExoPlayer setup.
 *
 * When the request carries a scoped OkHttp client, all media bytes, HLS
 * playlists, HLS segments and side-loaded WebVTT subtitles load through
 * [PlaybackOkHttpDataSource], so the client's interceptors scope credentials
 * per URL and redirect hop. Static headers are used only by the
 * [DefaultHttpDataSource] fallback for header-free or local test requests and
 * are never applied alongside the OkHttp client. Nothing here stores the
 * request or logs header values.
 *
 * Side-loaded subtitle configurations are attached to the [MediaItem] as
 * Media3 `SubtitleConfiguration` entries and wrapped with the same scoped
 * data source factory. Verified burn-in-only bitmap tracks cannot be
 * side-loaded; [PlaybackSubtitlePlan.BurnInOnly] reports that HLS burn-in must
 * be requested instead.
 */
object PlaybackMedia3Boundary {
    /** Builds the HTTP data source factory carrying the request's transport. */
    fun createDataSourceFactory(request: PlaybackMediaRequest): HttpDataSource.Factory {
        val client = request.httpClient
        if (client != null) {
            return PlaybackOkHttpDataSourceFactory(client)
        }
        val factory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(false)
        val headers = request.headerMap()
        if (headers.isNotEmpty()) {
            factory.setDefaultRequestProperties(headers)
        }
        return factory
    }

    /** Builds the MediaItem with the request's side-loaded subtitle configurations. */
    fun createMediaItem(request: PlaybackMediaRequest): MediaItem {
        val builder = MediaItem.Builder().setUri(request.source.url)
        if (request.subtitleConfigurations.isNotEmpty()) {
            builder.setSubtitleConfigurations(
                request.subtitleConfigurations.map(::createSubtitleConfiguration)
            )
        }
        return builder.build()
    }

    /**
     * Builds an HLS source for Hls mode and a progressive source for Direct.
     * Requests with subtitle configurations wrap the main source and one
     * WebVTT [ProgressiveMediaSource] per subtitle in a [MergingMediaSource];
     * both use the same scoped data source factory.
     */
    fun createMediaSource(request: PlaybackMediaRequest): MediaSource {
        val dataSourceFactory = createDataSourceFactory(request)
        val mediaItem = createMediaItem(request)
        val mainSource = when (request.source.mode) {
            PlaybackMode.Hls -> HlsMediaSource.Factory(dataSourceFactory)
                .createMediaSource(mediaItem)
            PlaybackMode.Direct -> ProgressiveMediaSource.Factory(dataSourceFactory)
                .createMediaSource(mediaItem)
        }
        if (request.subtitleConfigurations.isEmpty()) return mainSource
        val sources = buildList<MediaSource> {
            add(mainSource)
            request.subtitleConfigurations.forEach { configuration ->
                createSubtitleMediaSource(dataSourceFactory, configuration)?.let(::add)
            }
        }
        return if (sources.size == 1) mainSource else MergingMediaSource(*sources.toTypedArray())
    }

    /** Exposes the plain ExoPlayer builder for callers that wire their own source. */
    fun createPlayerBuilder(context: Context): ExoPlayer.Builder = ExoPlayer.Builder(context)

    /**
     * Builds an ExoPlayer with the request's media source attached and prepared.
     * The caller owns the returned player and its lifecycle.
     *
     * Always seeks to [startPositionMs] after attaching the source and before
     * preparing, including 0. Growing HLS playlists are live to Media3, whose
     * live-window default would otherwise start after the session anchor; an
     * explicit pending seek anchors playback to the session start.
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
        player.seekTo(startPositionMs)
        player.playWhenReady = playWhenReady
        player.prepare()
        return player
    }

    private fun createSubtitleConfiguration(
        configuration: PlaybackSubtitleConfiguration
    ): MediaItem.SubtitleConfiguration {
        val builder = MediaItem.SubtitleConfiguration.Builder(Uri.parse(configuration.uri))
            .setId(configuration.id)
            .setMimeType(configuration.mimeType)
            .setSelectionFlags(configuration.selectionFlags)
            .setRoleFlags(configuration.roleFlags)
        configuration.language?.let { builder.setLanguage(it) }
        configuration.label?.let { builder.setLabel(it) }
        return builder.build()
    }

    private fun createSubtitleMediaSource(
        dataSourceFactory: HttpDataSource.Factory,
        configuration: PlaybackSubtitleConfiguration
    ): MediaSource? {
        val parserFactory = DefaultSubtitleParserFactory()
        val format = Format.Builder()
            .setId(configuration.id)
            .setSampleMimeType(configuration.mimeType)
            .setLanguage(configuration.language)
            .setLabel(configuration.label)
            .setSelectionFlags(configuration.selectionFlags)
            .setRoleFlags(configuration.roleFlags)
            .build()
        if (!parserFactory.supportsFormat(format)) return null
        val extractorsFactory = ExtractorsFactory {
            arrayOf<Extractor>(SubtitleExtractor(parserFactory.create(format), format))
        }
        val mediaItem = MediaItem.Builder()
            .setUri(configuration.uri)
            .setMimeType(configuration.mimeType)
            .build()
        return ProgressiveMediaSource.Factory(dataSourceFactory, extractorsFactory)
            .createMediaSource(mediaItem)
    }
}
