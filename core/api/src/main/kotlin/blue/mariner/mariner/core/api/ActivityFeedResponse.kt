package blue.mariner.mariner.core.api

import kotlinx.serialization.Serializable

@Serializable
data class ActivityFeedResponse(val items: List<ActivityFeedEntryDto>, val total: Long)
