package blue.mariner.mariner.core.api

import java.util.UUID
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class PlaybackSnapshotsRequest(@SerialName("item_ids") val itemIds: List<String>) {
    init {
        require(itemIds.size in 1..50)
        // Canonical UUIDs keep even a full batch below the 4096-byte body limit.
        val ids = itemIds.map { id ->
            require(id.length == 36)
            UUID.fromString(id).also { require(it.toString().equals(id, ignoreCase = true)) }
        }
        require(ids.distinct().size == ids.size)
    }
}
