package blue.mariner.mariner.core.playback.party

/**
 * Pure ordered chat ring helpers: monotonic message ids are the single order
 * source, duplicates are ignored, late lower ids insert in order and the ring
 * keeps at most the newest server-defined depth.
 */
object PartyChatHistory {
    fun append(
        existing: List<PartyChatMessage>,
        message: PartyChatMessage,
        maxHistory: Int = PartyChatPolicy.MAX_HISTORY
    ): List<PartyChatMessage> {
        if (maxHistory <= 0) return emptyList()
        if (existing.any { it.id == message.id }) return existing
        val merged = (existing + message).sortedBy { it.id }
        return if (merged.size > maxHistory) merged.takeLast(maxHistory) else merged
    }

    /**
     * Merges a reconnect detail backfill ring with local messages received
     * after (or alongside) the snapshot. Fresh entries win for duplicate ids,
     * local entries newer than the backfill's newest id are retained, and the
     * result is ordered and bounded.
     */
    fun mergeBackfill(
        existing: List<PartyChatMessage>,
        fresh: List<PartyChatMessage>,
        maxHistory: Int = PartyChatPolicy.MAX_HISTORY
    ): List<PartyChatMessage> {
        if (maxHistory <= 0) return emptyList()
        val ringMaxId = fresh.maxOfOrNull { it.id }
        val merged = LinkedHashMap<Long, PartyChatMessage>()
        fresh.forEach { merged[it.id] = it }
        existing.forEach { message ->
            if (ringMaxId == null || message.id > ringMaxId) {
                merged[message.id] = message
            }
        }
        val ordered = merged.values.sortedBy { it.id }
        return if (ordered.size > maxHistory) ordered.takeLast(maxHistory) else ordered
    }
}
