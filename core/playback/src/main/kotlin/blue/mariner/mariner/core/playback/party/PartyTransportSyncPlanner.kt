package blue.mariner.mariner.core.playback.party

/** Player changes derived from one authoritative party transport snapshot. */
data class PartyTransportUpdate(
    val positionSeconds: Double,
    val playing: Boolean,
    val seekPlayerSeconds: Double?,
    val localPlaybackChange: Boolean?
)

/** What the party player should do with one authoritative transport snapshot. */
sealed interface PartyTransportDirective {
    /** Ignore a missing, malformed or sessionless snapshot. */
    data object Ignore : PartyTransportDirective

    /** Attach the shared HLS session, because its id differs from the attached one. */
    data class Attach(val session: PartySessionInfo, val transport: PartyTransport) :
        PartyTransportDirective

    /** Apply authoritative position/play state and optional seek/play adjustment. */
    data class Update(val update: PartyTransportUpdate) : PartyTransportDirective
}

/**
 * Pure decision for applying an authoritative party transport snapshot to the
 * local player, matching Apple `PartyTransportSyncPlanner`.
 *
 * - No session, blank session id, non-finite/negative position or non-finite/
 *   negative session start is ignored rather than fed to the player.
 * - A different session id attaches that shared HLS session.
 * - With the same session, the authoritative position and playing flag always
 *   update; drift beyond [tolerance] seeks to the mapped player time, and a
 *   play/pause mismatch changes local playback once the player is ready.
 * - Reconnect/resync callers pass the fresh detail's transport through the
 *   same planner after fencing stale stream events, so a changed session
 *   attaches and a drifted same-session player seeks.
 */
object PartyTransportSyncPlanner {
    fun directive(
        transport: PartyTransport,
        attachedSessionId: String?,
        timebase: PartyTimebase,
        playerSeconds: Double?,
        isReady: Boolean,
        hasItem: Boolean,
        isPlaying: Boolean,
        tolerance: Double = PartyPlaybackSyncRules.DEFAULT_DRIFT_TOLERANCE_SECONDS
    ): PartyTransportDirective {
        val session = transport.session ?: return PartyTransportDirective.Ignore
        if (session.sessionId.isBlank()) return PartyTransportDirective.Ignore
        if (!transport.positionSeconds.isFinite() ||
            transport.positionSeconds < 0.0 ||
            !session.sessionStartSeconds.isFinite() ||
            session.sessionStartSeconds < 0.0
        ) {
            return PartyTransportDirective.Ignore
        }
        if (session.sessionId != attachedSessionId) {
            return PartyTransportDirective.Attach(session = session, transport = transport)
        }
        val canResync = isReady && hasItem
        var seekPlayerSeconds: Double? = null
        if (canResync &&
            playerSeconds != null &&
            playerSeconds.isFinite() &&
            playerSeconds >= 0.0 &&
            timebase.needsResync(playerSeconds, transport.positionSeconds, tolerance)
        ) {
            seekPlayerSeconds = timebase.playerTime(transport.positionSeconds)
        }
        val localPlaybackChange = if (canResync && transport.playing != isPlaying) {
            transport.playing
        } else {
            null
        }
        return PartyTransportDirective.Update(
            PartyTransportUpdate(
                positionSeconds = transport.positionSeconds,
                playing = transport.playing,
                seekPlayerSeconds = seekPlayerSeconds,
                localPlaybackChange = localPlaybackChange
            )
        )
    }
}
