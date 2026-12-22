package blue.mariner.mariner.core.playback.party

import blue.mariner.mariner.core.playback.PlaybackSubtitleSelection
import blue.mariner.mariner.core.playback.PlaybackSubtitleTrack

/**
 * Transport control actions accepted by `POST /api/v1/parties/{id}/control`
 * (server `ControlAction`, OpenAPI 0.4.3).
 *
 * Wire shapes:
 * - Play/Pause: `{"action":"play"}` / `{"action":"pause"}`;
 * - Seek: `{"action":"seek","position":<double>}`;
 * - SetSubtitle: `{"action":"set_subtitle","track_id":"<id>"}` or
 *   `{"action":"set_subtitle","track_id":null}` to clear.
 *
 * Any seated participant may send these while the room is Live; last writer
 * wins and the authoritative echo arrives as a room `party.transport` event.
 */
sealed interface PartyControlAction {
    val wireAction: String

    data object Play : PartyControlAction {
        override val wireAction: String = "play"
    }

    data object Pause : PartyControlAction {
        override val wireAction: String = "pause"
    }

    data class Seek(val positionSeconds: Double) : PartyControlAction {
        override val wireAction: String = "seek"
    }

    data class SetSubtitle(val trackId: String?) : PartyControlAction {
        override val wireAction: String = "set_subtitle"
    }
}

/** Why a control action cannot be sent as constructed. */
enum class PartyControlValidationError {
    NonFiniteSeekPosition,
    BlankSubtitleTrackId
}

/** Server decision for a seek target against the current shared window. */
sealed interface PartySeekPlan {
    /** Target is within the current window; server moves the timeline base. */
    data class InWindow(val serverPositionSeconds: Double) : PartySeekPlan

    /** Target is outside the window; server re-mints at [anchorSeconds]. */
    data class ReMint(val anchorSeconds: Double) : PartySeekPlan

    /** Missing session or non-finite values; do not send. */
    data object Invalid : PartySeekPlan
}

/** Pure control validation and server seek-window planning. */
object PartyControlRules {
    /** Server `PARTY_SEEK_LEAD_SECONDS`: forward margin for in-window seeks. */
    const val SEEK_LEAD_SECONDS: Double = 5.0

    /** Server in-window seek tolerance before the window start. */
    const val SEEK_BACK_TOLERANCE_SECONDS: Double = 1.0

    /** Server `PARTY_MINT_END_RUNWAY_S`: minimum content left after a re-mint. */
    const val MINT_END_RUNWAY_SECONDS: Double = 1.0

    fun validate(action: PartyControlAction): PartyControlValidationError? = when (action) {
        PartyControlAction.Play, PartyControlAction.Pause -> null
        is PartyControlAction.Seek -> if (!action.positionSeconds.isFinite()) {
            PartyControlValidationError.NonFiniteSeekPosition
        } else {
            null
        }
        is PartyControlAction.SetSubtitle -> if (
            action.trackId != null && action.trackId.trim().isEmpty()
        ) {
            PartyControlValidationError.BlankSubtitleTrackId
        } else {
            null
        }
    }

    /**
     * Normalizes an action for sending: rejects invalid actions with null,
     * clamps a finite seek to `[0, duration - 1s]` (with unknown duration only
     * clamping negative values), and trims a non-null subtitle id. Validation
     * runs first, so a blank subtitle id returns null rather than being sent.
     */
    fun normalized(action: PartyControlAction, durationSeconds: Double): PartyControlAction? {
        if (validate(action) != null) return null
        return when (action) {
            PartyControlAction.Play -> PartyControlAction.Play
            PartyControlAction.Pause -> PartyControlAction.Pause
            is PartyControlAction.Seek -> PartyControlAction.Seek(
                normalizedSeekTarget(action.positionSeconds, durationSeconds)
            )
            is PartyControlAction.SetSubtitle -> PartyControlAction.SetSubtitle(
                action.trackId?.trim()?.takeIf { it.isNotEmpty() }
            )
        }
    }

    /** Client seek clamp matching Apple `PartySeekHold.clampedTarget`. */
    fun normalizedSeekTarget(positionSeconds: Double, durationSeconds: Double): Double {
        val nonnegative = if (positionSeconds.isFinite()) {
            maxOf(0.0, positionSeconds)
        } else {
            0.0
        }
        if (!durationSeconds.isFinite() || durationSeconds <= 0.0) return nonnegative
        return minOf(nonnegative, maxOf(0.0, durationSeconds - MINT_END_RUNWAY_SECONDS))
    }

    /**
     * Plans how the server will apply a seek using verified server rules:
     * target is clamped to `[0, duration]` (only lower-bounded when duration is
     * unknown), an in-window target in `[sessionStart - 1s, currentPosition + 5s]`
     * moves the timeline base (clamped up to the window start), and anything
     * else re-mints at the target with the 1 second end runway applied.
     */
    fun planSeek(
        targetSeconds: Double,
        session: PartySessionInfo?,
        currentPositionSeconds: Double,
        durationSeconds: Double
    ): PartySeekPlan {
        if (session == null) return PartySeekPlan.Invalid
        if (!targetSeconds.isFinite() ||
            !currentPositionSeconds.isFinite() ||
            currentPositionSeconds < 0.0 ||
            !session.sessionStartSeconds.isFinite() ||
            session.sessionStartSeconds < 0.0
        ) {
            return PartySeekPlan.Invalid
        }
        val clamped = when {
            durationSeconds.isFinite() && durationSeconds > 0.0 ->
                targetSeconds.coerceIn(0.0, durationSeconds)
            else -> maxOf(0.0, targetSeconds)
        }
        val inWindow = clamped >= session.sessionStartSeconds - SEEK_BACK_TOLERANCE_SECONDS &&
            clamped <= currentPositionSeconds + SEEK_LEAD_SECONDS
        if (inWindow) {
            return PartySeekPlan.InWindow(
                serverPositionSeconds = maxOf(clamped, session.sessionStartSeconds)
            )
        }
        val anchor = if (durationSeconds.isFinite() && durationSeconds > 0.0) {
            clamped.coerceIn(0.0, maxOf(0.0, durationSeconds - MINT_END_RUNWAY_SECONDS))
        } else {
            clamped
        }
        return PartySeekPlan.ReMint(anchorSeconds = anchor)
    }
}

/**
 * Verified shared burn-in subtitle rules: only embedded bitmap tracks the
 * server marked `burnable` for the current item may be sent in `set_subtitle`,
 * reusing the playback subtitle verification from the parent package.
 */
object PartySharedSubtitles {
    fun burnableTracks(
        tracks: List<PlaybackSubtitleTrack>,
        itemId: String
    ): List<PlaybackSubtitleTrack> = tracks.filter {
        PlaybackSubtitleSelection.isVerifiedBurnableImageTrack(it, itemId)
    }

    fun contains(trackId: String?, tracks: List<PlaybackSubtitleTrack>, itemId: String): Boolean {
        val candidate = trackId?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        return tracks.any {
            it.id == candidate &&
                PlaybackSubtitleSelection.isVerifiedBurnableImageTrack(it, itemId)
        }
    }
}
