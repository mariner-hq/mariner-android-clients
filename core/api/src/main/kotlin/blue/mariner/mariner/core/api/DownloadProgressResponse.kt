package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Numeric progress of a download preparation.
 *
 * `unit` is one of `us`, `bytes`, `items` or `percent`.
 */
@Serializable
data class DownloadProgressResponse(
    @SerialName("done")
    val done: Long,
    @SerialName("total")
    val total: Long? = null,
    @SerialName("unit")
    val unit: String,
    @SerialName("percent")
    val percent: Double? = null,
    @SerialName("rate")
    val rate: Double? = null
)
