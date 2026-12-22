package blue.mariner.mariner.core.playback.party

/** Viewer relationship to a room. */
enum class PartyRole {
    /** The room creator with a current seat. */
    Host,

    /** A seated non-creator participant. */
    Member,

    /** A viewer without a seat (may inspect a visible lobby and join). */
    Guest
}

/** Client action whose eligibility is governed by room state and membership. */
enum class PartyAction {
    Join,
    Leave,
    SetReady,
    Start,
    ControlPlay,
    ControlPause,
    ControlSeek,
    ControlSetSubtitle,
    Chat
}

/** Why an action is unavailable. */
enum class PartyActionBlockReason {
    MissingViewer,
    NotAMember,
    AlreadyMember,
    NotLive,
    AlreadyStarted,
    PartyFull,
    ReadyGateNotMet
}

/** Deterministic eligibility result for one party action. */
data class PartyActionEligibility(
    val allowed: Boolean,
    val reason: PartyActionBlockReason? = null
) {
    companion object {
        val Allowed: PartyActionEligibility = PartyActionEligibility(allowed = true)

        fun blocked(reason: PartyActionBlockReason): PartyActionEligibility =
            PartyActionEligibility(allowed = false, reason = reason)
    }
}

/** Present-seat ready tally for the pre-live Start gate. */
data class PartyReadyGate(val presentCount: Int, val readyCount: Int) {
    val everyoneReady: Boolean
        get() = presentCount >= MIN_PARTICIPANTS_FOR_READY && readyCount == presentCount

    companion object {
        const val MIN_PARTICIPANTS_FOR_READY: Int = 2
    }
}

/**
 * Pure presence rules. A seat is present when its stream is connected or it is
 * the caller's own seat, because the server learns of the caller's connection
 * only after its room SSE opens.
 */
object PartyPresence {
    fun isPresent(seat: PartySeat, viewerId: String): Boolean =
        seat.connected || seat.userId == viewerId

    fun readyGate(seats: List<PartySeat>, viewerId: String): PartyReadyGate {
        val present = seats.filter { isPresent(it, viewerId) }
        return PartyReadyGate(
            presentCount = present.size,
            readyCount = present.count { it.ready }
        )
    }

    fun watchingCount(seats: List<PartySeat>): Int = seats.count { it.connected }
}

/** Outcome of applying one room event to [PartyRoomState]. */
sealed interface PartyRoomUpdate {
    data object IgnoredStale : PartyRoomUpdate

    data object IgnoredEnded : PartyRoomUpdate

    data object IgnoredNoDetail : PartyRoomUpdate

    data class Applied(val detail: PartyDetail, val isNewChat: Boolean = false) : PartyRoomUpdate

    data class AccessLost(val detail: PartyDetail) : PartyRoomUpdate

    data class Ended(val event: PartyEndEvent) : PartyRoomUpdate
}

/**
 * Pure party session, lobby and room-state rules verified against server
 * OpenAPI 0.4.3 and server party service source.
 *
 * Server-verified behavior:
 * - `created_by` is display metadata only. The server has no host-only
 *   controls: any seated participant may start, play, pause, seek, change the
 *   shared burn-in subtitle and chat while the room is Live.
 * - The server allows joining in Lobby or Live (Live join lands at the current
 *   position); the client asks for confirmation before a Live join.
 * - The server's `set_ready` accepts any participant in either state; the UI
 *   only offers ready controls in Lobby.
 * - Start is allowed from Lobby by any participant on the server. The client
 *   ready gate (at least two present seats, every present seat ready) matches
 *   the Apple and WebUI lobby gate; keep this UX gate before calling Start.
 * - The server caps parties at 8 seats; a seat is required for room SSE and
 *   all party mutations.
 */
object PartySessionRules {
    const val MAX_PARTICIPANTS: Int = 8

    fun role(detail: PartyDetail, viewerId: String): PartyRole {
        if (viewerId.isBlank() || detail.seatFor(viewerId) == null) return PartyRole.Guest
        return if (detail.createdBy.userId == viewerId) PartyRole.Host else PartyRole.Member
    }

    fun canJoin(
        detail: PartyDetail,
        viewerId: String,
        maxParticipants: Int = MAX_PARTICIPANTS
    ): PartyActionEligibility {
        if (viewerId.isBlank()) {
            return PartyActionEligibility.blocked(PartyActionBlockReason.MissingViewer)
        }
        if (detail.seatFor(viewerId) != null) {
            return PartyActionEligibility.blocked(PartyActionBlockReason.AlreadyMember)
        }
        if (detail.seats.size >= maxParticipants) {
            return PartyActionEligibility.blocked(PartyActionBlockReason.PartyFull)
        }
        return PartyActionEligibility.Allowed
    }

    /** Live joins require an explicit client confirmation before sending Join. */
    fun joinRequiresLiveConfirmation(detail: PartyDetail): Boolean = detail.isLive

    fun canSetReady(detail: PartyDetail, viewerId: String): PartyActionEligibility =
        memberOnly(detail, viewerId)

    /** Ready controls belong to the lobby UI even though the server accepts Live. */
    fun shouldShowReadyControls(detail: PartyDetail, viewerId: String): Boolean =
        detail.state == PartyState.Lobby && detail.seatFor(viewerId) != null

    fun canStart(detail: PartyDetail, viewerId: String): PartyActionEligibility {
        if (viewerId.isBlank()) {
            return PartyActionEligibility.blocked(PartyActionBlockReason.MissingViewer)
        }
        if (detail.seatFor(viewerId) == null) {
            return PartyActionEligibility.blocked(PartyActionBlockReason.NotAMember)
        }
        if (detail.state != PartyState.Lobby) {
            return PartyActionEligibility.blocked(PartyActionBlockReason.AlreadyStarted)
        }
        if (!PartyPresence.readyGate(detail.seats, viewerId).everyoneReady) {
            return PartyActionEligibility.blocked(PartyActionBlockReason.ReadyGateNotMet)
        }
        return PartyActionEligibility.Allowed
    }

    fun canLeave(detail: PartyDetail, viewerId: String): PartyActionEligibility =
        memberOnly(detail, viewerId)

    fun canControl(
        detail: PartyDetail,
        viewerId: String,
        action: PartyAction
    ): PartyActionEligibility {
        if (viewerId.isBlank()) {
            return PartyActionEligibility.blocked(PartyActionBlockReason.MissingViewer)
        }
        if (detail.seatFor(viewerId) == null) {
            return PartyActionEligibility.blocked(PartyActionBlockReason.NotAMember)
        }
        return when (action) {
            PartyAction.Start -> canStart(detail, viewerId)
            PartyAction.Join -> PartyActionEligibility.blocked(
                PartyActionBlockReason.AlreadyMember
            )
            PartyAction.Leave, PartyAction.SetReady -> PartyActionEligibility.Allowed
            PartyAction.ControlPlay,
            PartyAction.ControlPause,
            PartyAction.ControlSeek,
            PartyAction.ControlSetSubtitle,
            PartyAction.Chat -> if (detail.state == PartyState.Live) {
                PartyActionEligibility.Allowed
            } else {
                PartyActionEligibility.blocked(PartyActionBlockReason.NotLive)
            }
        }
    }

    fun canChat(detail: PartyDetail, viewerId: String): PartyActionEligibility =
        canControl(detail, viewerId, PartyAction.Chat)

    /**
     * Whether the room hub should open the room SSE. A member watching the
     * lobby streams so presence and ready changes stay fresh; a member parked
     * on the lobby hub of an already-Live room does not open the stream because
     * a room SSE connection arms the seat as watching. The live player always
     * streams while watching.
     */
    fun shouldOpenRoomStream(
        detail: PartyDetail,
        viewerId: String,
        watching: Boolean = true
    ): Boolean {
        if (viewerId.isBlank() || detail.seatFor(viewerId) == null) return false
        return watching || detail.state != PartyState.Live
    }

    private fun memberOnly(detail: PartyDetail, viewerId: String): PartyActionEligibility {
        if (viewerId.isBlank()) {
            return PartyActionEligibility.blocked(PartyActionBlockReason.MissingViewer)
        }
        if (detail.seatFor(viewerId) == null) {
            return PartyActionEligibility.blocked(PartyActionBlockReason.NotAMember)
        }
        return PartyActionEligibility.Allowed
    }
}

/**
 * Pure room state holder with stream-generation fencing and snapshot merging.
 *
 * Events from a superseded stream generation are ignored so a slow event from
 * an old connection cannot overwrite the resync snapshot. Once a `.ended`
 * event is applied the room is terminal and further events are ignored.
 * `.updated` replaces state/seats/transport including a null transport (server
 * snapshot); `.transport` and `.live` replace transport and `.live` forces
 * state Live. Chat appends are deduped by monotonic message id and bounded to
 * the server ring depth.
 */
class PartyRoomState(initialDetail: PartyDetail? = null) {
    var detail: PartyDetail? = initialDetail
        private set

    var ended: PartyEndEvent? = null
        private set

    var streamGeneration: Long = 0L
        private set

    /**
     * Monotonic state revision for fencing REST snapshots against newer stream
     * state. Incremented whenever seats, room state or transport changes.
     */
    var revision: Long = 0L
        private set

    fun beginStream(): Long {
        streamGeneration += 1L
        return streamGeneration
    }

    fun reset(detail: PartyDetail? = null) {
        streamGeneration += 1L
        revision += 1L
        this.detail = detail
        ended = null
    }

    fun apply(
        event: PartyRoomEvent,
        generation: Long = streamGeneration,
        viewerId: String? = null,
        maxChatHistory: Int = PartyChatPolicy.MAX_HISTORY
    ): PartyRoomUpdate {
        if (generation != streamGeneration) return PartyRoomUpdate.IgnoredStale
        if (ended != null) return PartyRoomUpdate.IgnoredEnded
        if (event is PartyRoomEvent.Ended) {
            ended = event.end
            revision += 1L
            return PartyRoomUpdate.Ended(event.end)
        }
        val current = detail ?: return PartyRoomUpdate.IgnoredNoDetail
        val updated = when (event) {
            is PartyRoomEvent.Updated -> {
                if (current.isLive && event.state != PartyState.Live) {
                    return PartyRoomUpdate.IgnoredStale
                }
                current.copy(
                    state = event.state,
                    seats = event.seats,
                    transport = event.transport
                )
            }
            is PartyRoomEvent.Transport -> current.copy(
                state = PartyState.Live,
                transport = event.transport
            )
            is PartyRoomEvent.Live -> current.copy(
                state = PartyState.Live,
                transport = event.transport
            )
            is PartyRoomEvent.Chat -> {
                val isNew = current.recentChat.none { it.id == event.message.id }
                val next = current.copy(
                    recentChat = PartyChatHistory.append(
                        current.recentChat,
                        event.message,
                        maxChatHistory
                    )
                )
                detail = next
                return if (memberLost(next, viewerId)) {
                    PartyRoomUpdate.AccessLost(next)
                } else {
                    PartyRoomUpdate.Applied(next, isNewChat = isNew)
                }
            }
            is PartyRoomEvent.Ended -> return PartyRoomUpdate.IgnoredNoDetail
        }
        detail = updated
        revision += 1L
        return if (memberLost(updated, viewerId)) {
            PartyRoomUpdate.AccessLost(updated)
        } else {
            PartyRoomUpdate.Applied(updated)
        }
    }

    /**
     * Applies a reconnect or REST detail snapshot. Fresh chat backfill replaces
     * the old ring while local messages newer than the backfill's newest id are
     * kept; everything is deduped by id and bounded. Stale generations, stale
     * REST snapshots captured before newer state events ([expectedRevision]),
     * a Live to Lobby regression, and terminal rooms are ignored.
     */
    fun applyResync(
        fresh: PartyDetail,
        generation: Long = streamGeneration,
        viewerId: String? = null,
        maxChatHistory: Int = PartyChatPolicy.MAX_HISTORY,
        expectedRevision: Long? = null
    ): PartyRoomUpdate {
        if (generation != streamGeneration) return PartyRoomUpdate.IgnoredStale
        if (expectedRevision != null && expectedRevision != revision) {
            return PartyRoomUpdate.IgnoredStale
        }
        if (ended != null) return PartyRoomUpdate.IgnoredEnded
        val current = detail
        if (current?.isLive == true && fresh.state != PartyState.Live) {
            return PartyRoomUpdate.IgnoredStale
        }
        val merged = current?.let { existing ->
            fresh.copy(
                recentChat = PartyChatHistory.mergeBackfill(
                    existing = existing.recentChat,
                    fresh = fresh.recentChat,
                    maxHistory = maxChatHistory
                )
            )
        } ?: fresh
        detail = merged
        revision += 1L
        return if (memberLost(merged, viewerId)) {
            PartyRoomUpdate.AccessLost(merged)
        } else {
            PartyRoomUpdate.Applied(merged)
        }
    }

    private fun memberLost(detail: PartyDetail, viewerId: String?): Boolean =
        viewerId != null && viewerId.isNotBlank() && detail.seatFor(viewerId) == null
}
