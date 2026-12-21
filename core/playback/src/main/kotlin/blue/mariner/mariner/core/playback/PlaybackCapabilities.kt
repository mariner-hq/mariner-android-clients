package blue.mariner.mariner.core.playback

/**
 * Android Media3/ExoPlayer playback capabilities used by [PlaybackPlanner].
 *
 * Container defaults mirror the extractors shipped in `media3-extractor`
 * (MP4/MOV/M4V, Matroska/WebM, MPEG-TS, MPEG-PS, FLV, AVI, Ogg, FLAC, MP3, WAV,
 * AAC/ADTS, AMR and AC-3). Codec defaults are the platform MediaCodec codecs
 * ExoPlayer's `MediaCodecVideoRenderer` and `MediaCodecAudioRenderer` expect on
 * a typical Android device. Unlike AVPlayer, Media3 can direct-play Matroska,
 * WebM, MPEG-TS and AVI containers when the device decoders support the codecs.
 *
 * High bit depth and HDR direct playback default to disabled because decoder
 * and display support vary by device. Callers can pass capabilities refined
 * from `MediaCodecList` and the active display to enable them, and can narrow
 * the default sets when a device lacks a codec or container.
 */
data class PlaybackCapabilities(
    val directContainers: Set<String> = DEFAULT_DIRECT_CONTAINERS,
    val directAudioContainers: Set<String> = DEFAULT_DIRECT_AUDIO_CONTAINERS,
    val directVideoCodecs: Set<String> = DEFAULT_DIRECT_VIDEO_CODECS,
    val directAudioCodecs: Set<String> = DEFAULT_DIRECT_AUDIO_CODECS,
    val highBitDepthVideoCodecs: Set<String> = emptySet(),
    val hdrVideoCodecs: Set<String> = emptySet()
) {
    companion object {
        /** Containers backed by Media3's bundled extractors. */
        val DEFAULT_DIRECT_CONTAINERS: Set<String> = setOf(
            "mp4",
            "m4v",
            "mov",
            "m4a",
            "3gp",
            "3g2",
            "mj2",
            "matroska",
            "mkv",
            "webm",
            "mpegts",
            "ts",
            "m2ts",
            "mts",
            "mpeg",
            "mpg",
            "ps",
            "vob",
            "flv",
            "avi",
            "ogg",
            "oga",
            "ogv",
            "flac",
            "mp3",
            "wav",
            "aac",
            "adts",
            "amr",
            "ac3",
            "eac3"
        )

        /** Audio containers that can play without a video stream. */
        val DEFAULT_DIRECT_AUDIO_CONTAINERS: Set<String> = setOf(
            "mp3",
            "m4a",
            "mp4",
            "m4v",
            "mov",
            "aac",
            "adts",
            "flac",
            "wav",
            "ogg",
            "oga",
            "opus",
            "matroska",
            "mkv",
            "webm",
            "mpegts",
            "ts",
            "ac3"
        )

        /** Video codecs with common Android MediaCodec decoder support. */
        val DEFAULT_DIRECT_VIDEO_CODECS: Set<String> = setOf(
            "h264",
            "hevc",
            "vp8",
            "vp9",
            "av1"
        )

        /** Audio codecs with common Android MediaCodec or PCM support. */
        val DEFAULT_DIRECT_AUDIO_CODECS: Set<String> = setOf(
            "aac",
            "mp3",
            "flac",
            "opus",
            "vorbis",
            "ac3",
            "eac3",
            "alac",
            "pcm_s16le",
            "pcm_s24le",
            "pcm_s32le",
            "pcm_f32le",
            "pcm_u8"
        )
    }
}
