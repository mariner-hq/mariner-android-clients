package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * One discoverable subtitle track for a media item.
 *
 * Verified server values:
 * - `source`: `embedded`, `external` or `downloaded`
 * - `format`: `srt`, `ass`, `vtt`, or the raw codec when not servable
 *
 * `burnable` defaulted to false for pre-0.4.0 payloads that predate bitmap
 * subtitle burn-in metadata.
 */
@Serializable
data class SubtitleResponse(
    @SerialName("id")
    val id: String,
    @SerialName("media_item_id")
    val mediaItemId: String,
    @SerialName("language")
    val language: String? = null,
    @SerialName("title")
    val title: String? = null,
    @SerialName("format")
    val format: String,
    @SerialName("source")
    val source: String,
    @SerialName("servable")
    val servable: Boolean,
    @SerialName("burnable")
    val burnable: Boolean = false,
    @SerialName("forced")
    val forced: Boolean,
    @SerialName("is_default")
    val isDefault: Boolean,
    @SerialName("hearing_impaired")
    val hearingImpaired: Boolean,
    @SerialName("track_index")
    val trackIndex: Long? = null,
    @SerialName("created_at")
    val createdAt: Long,
    @SerialName("updated_at")
    val updatedAt: Long
)
