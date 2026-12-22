package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Aggregate watch stats for the caller (`GET /api/v1/me/stats`). */
@Serializable
data class UserStatsResponse(
    @SerialName("total_watched_seconds")
    val totalWatchedSeconds: Long,
    @SerialName("total_completed_items")
    val totalCompletedItems: Long,
    @SerialName("total_plays")
    val totalPlays: Long,
    @SerialName("monthly")
    val monthly: List<MonthlyStatResponse> = emptyList()
)
