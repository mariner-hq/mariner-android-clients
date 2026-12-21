package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * One trickplay frame entry mapping a timestamp to its sprite grid offset.
 *
 * The server OpenAPI document leaves `frames` untyped; the wire fields match
 * the server `TrickplayFrame` serializer (`t`, `x`, `y`).
 */
@Serializable
data class TrickplayFrame(
    @SerialName("t")
    val timestamp: Double,
    @SerialName("x")
    val x: Long,
    @SerialName("y")
    val y: Long
)
