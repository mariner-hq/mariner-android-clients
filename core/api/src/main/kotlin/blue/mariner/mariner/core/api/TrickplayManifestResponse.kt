package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Trickplay manifest: sprite sheet URL, grid geometry and frame offsets. */
@Serializable
data class TrickplayManifestResponse(
    @SerialName("sprite_url")
    val spriteUrl: String,
    @SerialName("thumb_width")
    val thumbWidth: Long,
    @SerialName("thumb_height")
    val thumbHeight: Long,
    @SerialName("tile_columns")
    val tileColumns: Long,
    @SerialName("tile_rows")
    val tileRows: Long,
    @SerialName("interval_seconds")
    val intervalSeconds: Long,
    @SerialName("frame_count")
    val frameCount: Long,
    @SerialName("frames")
    @Serializable(with = TolerantTrickplayFramesSerializer::class)
    val frames: List<TrickplayFrame> = emptyList()
)
