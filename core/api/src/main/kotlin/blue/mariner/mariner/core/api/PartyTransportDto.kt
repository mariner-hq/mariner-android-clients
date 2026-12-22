package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The authoritative party transport snapshot, the server clock clients sync to. */
@Serializable
data class PartyTransportDto(
    @SerialName("playing")
    val playing: Boolean,
    @SerialName("position_seconds")
    val positionSeconds: Double,
    @SerialName("paused_by")
    val pausedBy: PartyMemberDto? = null,
    @SerialName("session")
    val session: PartySessionDto? = null
)
