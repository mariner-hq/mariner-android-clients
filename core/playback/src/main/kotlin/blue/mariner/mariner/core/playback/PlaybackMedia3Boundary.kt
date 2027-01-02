package blue.mariner.mariner.core.playback

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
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
 * data source factory. Explicitly selected configurations receive
 * DEFAULT/AUTOSELECT selection flags while server default/forced metadata
 * stays on [PlaybackSubtitleConfiguration]; a single explicitly selected
 * configuration is also enforced with a Media3 `TrackSelectionOverride` when
 * tracks become available. Verified burn-in-only bitmap tracks cannot be
 * side-loaded; [PlaybackSubtitlePlan.BurnInOnly] reports that HLS burn-in must
 * be requested instead.
 *
 * Side-loaded cues are shifted by
 * [PlaybackMediaRequest.subtitleContentOffsetSeconds] so Media3 HLS sessions
 * anchored at a non-zero content start stay aligned; the app custom WebVTT
 * overlay remains the primary accurate path for HLS offsets.
 */
object PlaybackMedia3Boundary {
    /**
     * Builds the HTTP data source factory carrying the request's transport.
     *
     * Opts into Media3's unstable HTTP data source factory API only at this
     * boundary.
     */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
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
     *
     * Opts into Media3's unstable media source factories and merging source
     * only at this boundary.
     */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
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
                createSubtitleMediaSource(
                    dataSourceFactory,
                    configuration,
                    request.subtitleContentOffsetSeconds
                )?.let(::add)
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
     * preparing, including 0. [AnchoredHlsMediaSource] also preserves a zero
     * start when Media3 replaces its placeholder with the first HLS window.
     *
     * When the request carries exactly one explicitly selected subtitle
     * configuration, this also installs a track-selection override for its
     * side-loaded text track once tracks are known, so the app-selected track
     * wins over embedded or default tracks.
     */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun createPlayer(
        context: Context,
        request: PlaybackMediaRequest,
        startPositionMs: Long = 0L,
        playWhenReady: Boolean = false
    ): ExoPlayer = createPreparedPlayer(
        context,
        startPositionMs,
        playWhenReady,
        request.subtitleConfigurations.singleOrNull { it.explicitlySelected }
    ) {
        val source = createMediaSource(request)
        if (request.source.mode == PlaybackMode.Hls && startPositionMs == 0L) {
            AnchoredHlsMediaSource(source)
        } else {
            source
        }
    }

    /** Owns the new player until preparation succeeds, including for local file sources. */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun createPreparedPlayer(
        context: Context,
        startPositionMs: Long,
        playWhenReady: Boolean,
        selectedSubtitle: PlaybackSubtitleConfiguration? = null,
        createSource: () -> MediaSource
    ): ExoPlayer {
        require(startPositionMs >= 0L) { "start position must be non-negative" }
        val source = createSource()
        val player = createPlayerBuilder(context).build()
        try {
            if (selectedSubtitle != null) {
                player.addListener(object : Player.Listener {
                    override fun onTracksChanged(tracks: Tracks) {
                        applySelectedSubtitleOverride(player, tracks, selectedSubtitle)
                    }
                })
            }
            player.setMediaSource(source)
            player.seekTo(startPositionMs)
            player.playWhenReady = playWhenReady
            player.prepare()
            return player
        } catch (failure: Throwable) {
            try {
                player.release()
            } catch (cleanup: Throwable) {
                failure.addSuppressed(cleanup)
            }
            throw failure
        }
    }

    /**
     * Resolves the Media3 track selection override for the side-loaded track
     * whose format id matches [configurationId], or null when it is absent.
     */
    internal fun subtitleSelectionOverride(
        tracks: Tracks,
        configurationId: String
    ): TrackSelectionOverride? {
        for (group in tracks.groups) {
            if (group.type != C.TRACK_TYPE_TEXT) continue
            for (index in 0 until group.length) {
                if (group.getTrackFormat(index).id == configurationId) {
                    return TrackSelectionOverride(group.mediaTrackGroup, index)
                }
            }
        }
        return null
    }

    private fun applySelectedSubtitleOverride(
        player: ExoPlayer,
        tracks: Tracks,
        configuration: PlaybackSubtitleConfiguration
    ) {
        val override = subtitleSelectionOverride(tracks, configuration.id) ?: return
        val parameters = player.trackSelectionParameters.buildUpon()
            .setOverrideForType(override)
            .build()
        if (player.trackSelectionParameters != parameters) {
            player.trackSelectionParameters = parameters
        }
    }

    private fun createSubtitleConfiguration(
        configuration: PlaybackSubtitleConfiguration
    ): MediaItem.SubtitleConfiguration {
        val builder = MediaItem.SubtitleConfiguration.Builder(Uri.parse(configuration.uri))
            .setId(configuration.id)
            .setMimeType(configuration.mimeType)
            .setSelectionFlags(configuration.effectiveSelectionFlags)
            .setRoleFlags(configuration.roleFlags)
        configuration.language?.let { builder.setLanguage(it) }
        configuration.label?.let { builder.setLabel(it) }
        return builder.build()
    }

    /**
     * Opts into Media3's unstable format, subtitle extraction and progressive
     * source APIs only at this side-loaded subtitle boundary.
     */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private fun createSubtitleMediaSource(
        dataSourceFactory: HttpDataSource.Factory,
        configuration: PlaybackSubtitleConfiguration,
        contentOffsetSeconds: Double
    ): MediaSource? {
        val parserFactory = DefaultSubtitleParserFactory()
        val format = Format.Builder()
            .setId(configuration.id)
            .setSampleMimeType(configuration.mimeType)
            .setLanguage(configuration.language)
            .setLabel(configuration.label)
            .setSelectionFlags(configuration.effectiveSelectionFlags)
            .setRoleFlags(configuration.roleFlags)
            .build()
        if (!parserFactory.supportsFormat(format)) return null
        val extractorsFactory = ExtractorsFactory {
            val parser = PlaybackOffsetSubtitleParser(
                parserFactory.create(format),
                contentOffsetSeconds
            )
            arrayOf<Extractor>(SubtitleExtractor(parser, format))
        }
        val mediaItem = MediaItem.Builder()
            .setUri(configuration.uri)
            .setMimeType(configuration.mimeType)
            .build()
        return ProgressiveMediaSource.Factory(dataSourceFactory, extractorsFactory)
            .createMediaSource(mediaItem)
    }
}
