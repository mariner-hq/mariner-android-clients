package blue.mariner.mariner.party

import blue.mariner.mariner.core.playback.party.PartyState

internal abstract class PartyLiveScreenFixture : PartyScreenFixture() {
    protected fun render(
        state: () -> PartyLiveUiState,
        onRequestLeave: () -> Unit = {},
        onCloseAfterEnd: () -> Unit = {},
        onRetry: () -> Unit = {},
        onTogglePlayPause: () -> Unit = {},
        onSeek: (Double) -> Unit = {},
        onSkip: (Double) -> Unit = {},
        onSendChat: () -> Unit = {},
        onReaction: (String) -> Unit = {},
        onChatOpenChange: (Boolean) -> Unit = {},
        onDismissToast: (Long) -> Unit = {},
        onRetrySubtitles: () -> Unit = {},
        onSelectSubtitle: (String) -> Unit = {},
        onClearSubtitle: () -> Unit = {},
        reducedMotion: Boolean = false,
        keyboard: Boolean = false
    ) {
        setPartyContent(keyboard) {
            PartyLiveScreen(
                state = state(),
                onRequestLeave = onRequestLeave,
                onCloseAfterEnd = onCloseAfterEnd,
                onRetry = onRetry,
                onTogglePlayPause = onTogglePlayPause,
                onSeek = onSeek,
                onSkip = onSkip,
                onChatDraftChange = {},
                onSendChat = onSendChat,
                onReaction = onReaction,
                onChatOpenChange = onChatOpenChange,
                onDismissToast = onDismissToast,
                onRetrySubtitles = onRetrySubtitles,
                onSelectSubtitle = onSelectSubtitle,
                onClearSubtitle = onClearSubtitle,
                reducedMotion = reducedMotion
            )
        }
    }
}

internal fun readyLiveState(): PartyLiveUiState {
    val bob = samplePartySeat(userId = "user-2", name = "Bob", connected = true)
    return PartyLiveUiState(
        partyId = "party-1",
        itemId = "item-1",
        title = "Arrival",
        phase = PartyLivePhase.Ready,
        detail = samplePartyDetail(
            state = PartyState.Live,
            seats = listOf(samplePartySeat(userId = "user-1", name = "Alex"), bob),
            transport = samplePartyTransport(positionSeconds = 30.0)
        ),
        viewerId = "user-1",
        positionSeconds = 30.0,
        durationSeconds = 120.0,
        isPlaying = true,
        isSynced = true,
        watchingCount = 2,
        connectedSeats = listOf(samplePartySeat(userId = "user-1", name = "Alex"), bob),
        sharedTierNames = listOf("720p")
    )
}
