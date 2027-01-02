package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

@Serializable
data class PlaybackSnapshotsResponse(
    @SerialName("version") val version: Int,
    val items: List<PlaybackSnapshotItem>
)

// Missing state must never silently become a history reset.
private val snapshotJson = Json(MarinerJson) { explicitNulls = true }

internal fun decodeSnapshots(body: JsonElement): PlaybackSnapshotsResponse = try {
    snapshotJson.decodeFromJsonElement(PlaybackSnapshotsResponse.serializer(), body)
} catch (error: SerializationException) {
    throw MarinerError.Decoding(error)
}
