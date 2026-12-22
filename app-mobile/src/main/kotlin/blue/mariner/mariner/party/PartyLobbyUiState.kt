package blue.mariner.mariner.party

import blue.mariner.mariner.core.playback.party.PartyDetail
import blue.mariner.mariner.core.playback.party.PartyEndReason

/** Content presentation for the lobby; only a confirmed end shows ended. */
enum class PartyLobbyPresentation {
    Loading,
    Ended,
    Failed,
    Lobby
}

/** Immutable state for the party lobby hub and its actions. */
data class PartyLobbyUiState(
    val partyId: String = "",
    val isLoading: Boolean = true,
    val detail: PartyDetail? = null,
    val errorMessage: String? = null,
    val ended: Boolean = false,
    val endedReason: PartyEndReason? = null,
    val viewerId: String = "",
    val isBusy: Boolean = false,
    val actionError: String? = null,
    val membershipLost: Boolean = false,
    val showJoinLiveConfirm: Boolean = false,
    val isStreaming: Boolean = false,
    val openLiveRequested: Boolean = false,
    val exitRequested: Boolean = false
) {
    val isMember: Boolean
        get() = viewerId.isNotBlank() && detail?.seatFor(viewerId) != null

    val presentation: PartyLobbyPresentation
        get() = when {
            ended -> PartyLobbyPresentation.Ended
            detail != null -> PartyLobbyPresentation.Lobby
            errorMessage != null -> PartyLobbyPresentation.Failed
            else -> PartyLobbyPresentation.Loading
        }
}
