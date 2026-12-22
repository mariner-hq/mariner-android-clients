package blue.mariner.mariner.core.playback.party

/** Server party room state (`PartyDetailResponse.state`). */
enum class PartyState(val wireValue: String) {
    Lobby("lobby"),
    Live("live");

    companion object {
        fun fromWire(value: String?): PartyState? = entries.firstOrNull {
            it.wireValue == value?.trim()
        }
    }
}

/**
 * Why a party ended. `stream_failed` is the server room event; `item_completed`
 * is the WebUI/Apple client label for a seated member whose room fetch returns
 * gone at end of item.
 */
enum class PartyEndReason(val wireValue: String) {
    StreamFailed("stream_failed"),
    ItemCompleted("item_completed");

    companion object {
        fun fromWire(value: String?): PartyEndReason? = entries.firstOrNull {
            it.wireValue == value?.trim()
        }
    }
}

/** Chat entry kind (`ChatKindDto`: `text` | `reaction`). */
enum class PartyChatKind(val wireValue: String) {
    Text("text"),
    Reaction("reaction");

    companion object {
        fun fromWire(value: String?): PartyChatKind? = entries.firstOrNull {
            it.wireValue == value?.trim()
        }
    }
}

/** A party participant as shown in seats and transport `paused_by`. */
data class PartyMember(val userId: String, val displayName: String, val avatarKey: String? = null)

/** One seat in the room's seat stack. */
data class PartySeat(
    val userId: String,
    val displayName: String,
    val ready: Boolean,
    val connected: Boolean,
    val avatarKey: String? = null
)

/** One room-chat entry; [id] is the server's monotonic order source. */
data class PartyChatMessage(
    val id: Long,
    val kind: PartyChatKind,
    val userId: String,
    val displayName: String,
    val body: String,
    val avatarKey: String? = null
)

/** Shared HLS session identity and media-time anchor for a live party. */
data class PartySessionInfo(
    val sessionId: String,
    val sessionStartSeconds: Double,
    val tierNames: List<String> = emptyList(),
    val subtitleTrackId: String? = null
)

/** Authoritative transport snapshot from `PartyTransportDto`. */
data class PartyTransport(
    val playing: Boolean,
    val positionSeconds: Double,
    val pausedBy: PartyMember? = null,
    val session: PartySessionInfo? = null
)

/**
 * Full room snapshot from `PartyDetailResponse`.
 *
 * Models stay independent of `core:api` DTOs. Map `state` with
 * [PartyState.fromWire], `created_by`/`seats[].avatar_key` nullably, nested
 * transport and session fields with safe defaults, and `recent_chat` in server
 * order (bounded to the server ring depth).
 */
data class PartyDetail(
    val id: String,
    val itemId: String,
    val itemTitle: String,
    val posterUrl: String,
    val state: PartyState,
    val createdBy: PartyMember,
    val seats: List<PartySeat>,
    val durationSeconds: Double,
    val recentChat: List<PartyChatMessage> = emptyList(),
    val transport: PartyTransport? = null
) {
    val isLive: Boolean
        get() = state == PartyState.Live

    fun seatFor(userId: String): PartySeat? = seats.firstOrNull { it.userId == userId }

    val connectedSeats: List<PartySeat>
        get() = seats.filter { it.connected }

    val watchingCount: Int
        get() = connectedSeats.size

    val sharedSubtitleTrackId: String?
        get() = transport?.session?.subtitleTrackId

    /** True only while Live with a playing authoritative transport. */
    val isSynced: Boolean
        get() = isLive && transport?.playing == true
}

/** One row of `GET /api/v1/parties`. */
data class PartySummary(
    val id: String,
    val itemId: String,
    val itemTitle: String,
    val posterUrl: String,
    val state: PartyState,
    val seatCount: Int,
    val createdByName: String,
    val createdByAvatarKey: String? = null
) {
    val isLive: Boolean
        get() = state == PartyState.Live
}

/**
 * Server `party.ended` room event. [reason] is null when the server sends an
 * unknown reason string; [rawReason] preserves the wire text for diagnostics
 * without exposing it in UI text.
 */
data class PartyEndEvent(val reason: PartyEndReason?, val rawReason: String? = null) {
    companion object {
        fun fromWire(reason: String?): PartyEndEvent = PartyEndEvent(
            reason = PartyEndReason.fromWire(reason),
            rawReason = reason
        )
    }
}

/** One parsed room-channel event, mapped by `core:api` from raw SSE JSON. */
sealed interface PartyRoomEvent {
    /** Seats/state/transport change. A null transport clears the snapshot. */
    data class Updated(
        val state: PartyState,
        val seats: List<PartySeat>,
        val transport: PartyTransport?
    ) : PartyRoomEvent

    /** Timeline/session change (play, pause, seek, re-mint, heartbeat). */
    data class Transport(val transport: PartyTransport) : PartyRoomEvent

    /** Start happened; state becomes Live. */
    data class Live(val transport: PartyTransport) : PartyRoomEvent

    /** One chat message or reaction. */
    data class Chat(val message: PartyChatMessage) : PartyRoomEvent

    /** Terminal room end. */
    data class Ended(val end: PartyEndEvent) : PartyRoomEvent
}
