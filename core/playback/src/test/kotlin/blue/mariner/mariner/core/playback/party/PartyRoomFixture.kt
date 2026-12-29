package blue.mariner.mariner.core.playback.party

internal fun seat(
    userId: String,
    ready: Boolean = false,
    connected: Boolean = true,
    displayName: String = userId
) = PartySeat(
    userId = userId,
    displayName = displayName,
    ready = ready,
    connected = connected
)

internal fun partyDetail(
    state: PartyState = PartyState.Lobby,
    seats: List<PartySeat> = listOf(seat("host", ready = true)),
    transport: PartyTransport? = null,
    durationSeconds: Double = 100.0,
    recentChat: List<PartyChatMessage> = emptyList()
) = PartyDetail(
    id = "p1",
    itemId = "i1",
    itemTitle = "Movie",
    posterUrl = "/poster",
    state = state,
    createdBy = PartyMember("host", "Host"),
    seats = seats,
    durationSeconds = durationSeconds,
    recentChat = recentChat,
    transport = transport
)
