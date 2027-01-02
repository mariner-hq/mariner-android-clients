package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.ItemDetail
import blue.mariner.mariner.core.api.SubtitleCandidateResponse
import blue.mariner.mariner.core.api.SubtitleResponse
import blue.mariner.mariner.core.api.TrickplayFrame
import blue.mariner.mariner.core.api.TrickplayManifestResponse
import blue.mariner.mariner.core.playback.PlaybackNextUpItem
import blue.mariner.mariner.core.playback.PlaybackSubtitleTrack
import blue.mariner.mariner.core.playback.PlaybackTrickplayFrame
import blue.mariner.mariner.core.playback.PlaybackTrickplayManifest

/** Maps the verified server subtitle track DTO into the core playback model. */
internal fun SubtitleResponse.toPlaybackSubtitleTrack(): PlaybackSubtitleTrack? {
    if (id.isBlank() || format.isBlank()) return null
    return PlaybackSubtitleTrack(
        id = id,
        mediaItemId = mediaItemId,
        format = format,
        servable = servable,
        source = source,
        burnable = burnable,
        forced = forced,
        isDefault = isDefault,
        hearingImpaired = hearingImpaired,
        language = language,
        title = title,
        trackIndex = trackIndex
    )
}

/** Maps a provider search candidate without inventing server fields. */
internal fun SubtitleCandidateResponse.toPlaybackSubtitleCandidate(): PlaybackSubtitleCandidate? {
    if (provider.isBlank() || providerFileId.isBlank()) return null
    return PlaybackSubtitleCandidate(
        provider = provider,
        providerFileId = providerFileId,
        language = language,
        format = format,
        title = title,
        releaseName = releaseName,
        hearingImpaired = hearingImpaired,
        forced = forced,
        downloads = downloads,
        fps = fps,
        uploader = uploader,
        year = year
    )
}

/** Maps the trickplay manifest DTO into the core model; invalid values stay invalid. */
internal fun TrickplayManifestResponse.toPlaybackTrickplayManifest(): PlaybackTrickplayManifest =
    PlaybackTrickplayManifest(
        spriteUrl = spriteUrl,
        thumbWidth = thumbWidth.toSafeDimension(),
        thumbHeight = thumbHeight.toSafeDimension(),
        tileColumns = tileColumns.toSafeDimension(),
        tileRows = tileRows.toSafeDimension(),
        intervalSeconds = intervalSeconds.toSafeDimension(),
        frameCount = frameCount.toSafeFrameCount(),
        frames = frames.map { it.toPlaybackTrickplayFrame() }
    )

private fun TrickplayFrame.toPlaybackTrickplayFrame(): PlaybackTrickplayFrame =
    PlaybackTrickplayFrame(
        timestampSeconds = timestamp,
        x = x.toSafeFrameOffset(),
        y = y.toSafeFrameOffset()
    )

private fun Long.toSafeDimension(): Int = when {
    this <= 0L -> 0
    this > Int.MAX_VALUE.toLong() -> 0
    else -> toInt()
}

private fun Long.toSafeFrameCount(): Int = when {
    this < 0L -> -1
    this > Int.MAX_VALUE.toLong() -> Int.MAX_VALUE
    else -> toInt()
}

private fun Long.toSafeFrameOffset(): Int = when {
    this < 0L -> -1
    this > Int.MAX_VALUE.toLong() -> -1
    else -> toInt()
}

/** Maps the guarded next-up item fields including server missing_since. */
internal fun ItemDetail?.toNextUpFetchResult(): PlaybackNextUpFetchResult {
    if (this == null) return PlaybackNextUpFetchResult.None
    return PlaybackNextUpFetchResult.Available(
        PlaybackNextUpDetails(
            item = toPlaybackNextUpItem(),
            posterUrl = posterUrl,
            backdropUrl = backdropUrl,
            runtimeMinutes = runtime,
            episodeNumber = episodeNumber
        )
    )
}

internal fun ItemDetail.toPlaybackNextUpItem(): PlaybackNextUpItem = PlaybackNextUpItem(
    id = id,
    title = title,
    albumId = albumId,
    missingSince = missingSince
)
