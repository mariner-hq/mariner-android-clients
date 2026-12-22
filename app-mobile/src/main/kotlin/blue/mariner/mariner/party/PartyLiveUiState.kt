package blue.mariner.mariner.party

import blue.mariner.mariner.core.playback.party.PartyDetail
import blue.mariner.mariner.core.playback.party.PartyEndReason
import blue.mariner.mariner.core.playback.party.PartyMember
import blue.mariner.mariner.core.playback.party.PartySeat

/** Lifecycle phase of the live party player. */
sealed interface PartyLivePhase {
    data object Loading : PartyLivePhase

    data object Ready : PartyLivePhase

    /** Terminal room end; null/ItemCompleted renders the ended note. */
    data class Ended(val reason: PartyEndReason? = null) : PartyLivePhase

    data class Failed(val message: String) : PartyLivePhase
}

/** Immutable state for the live party player; never carries tokens or URLs. */
data class PartyLiveUiState(
    val partyId: String = "",
    val itemId: String = "",
    val title: String = "",
    val phase: PartyLivePhase = PartyLivePhase.Loading,
    val detail: PartyDetail? = null,
    val viewerId: String = "",
    val positionSeconds: Double = 0.0,
    val durationSeconds: Double = 0.0,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isSynced: Boolean = false,
    val watchingCount: Int = 0,
    val connectedSeats: List<PartySeat> = emptyList(),
    val pausedBy: PartyMember? = null,
    val controlPending: Boolean = false,
    val actionError: String? = null,
    val chat: PartyChatUiState = PartyChatUiState(),
    val subtitles: PartySharedSubtitleUiState = PartySharedSubtitleUiState(),
    val sharedTierNames: List<String> = emptyList(),
    val isClosed: Boolean = false
)
