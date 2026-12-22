package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One page of people ordered by credit count, then name. */
@Serializable
data class PaginatedPeopleResponse(
    @SerialName("people")
    val people: List<PersonResponse> = emptyList(),
    @SerialName("total")
    val total: Long = 0,
    @SerialName("offset")
    val offset: Long = 0,
    @SerialName("limit")
    val limit: Long = 0
)
