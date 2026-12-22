package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One calendar month (`YYYY-MM`) of watched seconds. */
@Serializable
data class MonthlyStatResponse(
    @SerialName("month")
    val month: String,
    @SerialName("watched_seconds")
    val watchedSeconds: Long
)
