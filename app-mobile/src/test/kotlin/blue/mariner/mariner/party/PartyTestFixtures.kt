package blue.mariner.mariner.party

import blue.mariner.mariner.core.api.SseFrame
import blue.mariner.mariner.core.api.SseStreamEvent
import blue.mariner.mariner.core.playback.PlaybackMediaRequest
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackSource
import blue.mariner.mariner.core.playback.PlaybackSubtitleTrack
import blue.mariner.mariner.core.playback.party.PartyChatKind
import blue.mariner.mariner.core.playback.party.PartyChatMessage
import blue.mariner.mariner.core.playback.party.PartyControlAction
import blue.mariner.mariner.core.playback.party.PartyDetail
import blue.mariner.mariner.core.playback.party.PartyMember
import blue.mariner.mariner.core.playback.party.PartySeat
import blue.mariner.mariner.core.playback.party.PartySessionInfo
import blue.mariner.mariner.core.playback.party.PartyState
import blue.mariner.mariner.core.playback.party.PartySummary
import blue.mariner.mariner.core.playback.party.PartyTransport
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Test

internal class FakePartyGateway : PartyGateway {
    val listRequests = CopyOnWriteArrayList<Unit>()
    val createRequests = CopyOnWriteArrayList<String>()
    val partyRequests = CopyOnWriteArrayList<String>()
    val joinRequests = CopyOnWriteArrayList<String>()
    val leaveRequests = CopyOnWriteArrayList<String>()
    val readyRequests = CopyOnWriteArrayList<Pair<String, Boolean>>()
    val startRequests = CopyOnWriteArrayList<String>()
    val chatRequests = CopyOnWriteArrayList<Triple<String, PartyChatKind, String>>()
    val controlRequests = CopyOnWriteArrayList<Pair<String, PartyControlAction>>()
    val subtitleRequests = CopyOnWriteArrayList<String>()
    val hlsStatusRequests = CopyOnWriteArrayList<String>()
    val hlsMediaRequests = CopyOnWriteArrayList<String>()

    var listHandler: suspend () -> List<PartySummary> = { emptyList() }
    var createHandler: suspend (String) -> PartyDetail = { itemId ->
        samplePartyDetail(itemId = itemId)
    }
    var partyHandler: suspend (String) -> PartyDetail = {
        samplePartyDetail(id = it, state = PartyState.Live)
    }
    var joinHandler: suspend (String) -> PartyDetail = { samplePartyDetail(id = it) }
    var leaveHandler: suspend (String) -> Unit = {}
    var readyHandler: suspend (String, Boolean) -> PartyDetail = { id, _ ->
        samplePartyDetail(id = id)
    }
    var startHandler: suspend (String) -> PartyDetail = { id ->
        samplePartyDetail(
            id = id,
            state = PartyState.Live,
            transport = samplePartyTransport()
        )
    }
    var chatHandler: suspend (String, PartyChatKind, String) -> Unit = { _, _, _ -> }
    var controlHandler: suspend (String, PartyControlAction) -> Unit = { _, _ -> }
    var subtitlesHandler: suspend (String) -> List<PlaybackSubtitleTrack> = { emptyList() }
    var hlsStatusHandler: suspend (String) -> Int = { 200 }
    var hlsMediaRequestHandler: (String) -> PlaybackMediaRequest = { sessionId ->
        PlaybackMediaRequest(
            source = PlaybackSource(
                url = "https://media.example.com/api/v1/hls/$sessionId/master.m3u8",
                mode = PlaybackMode.Hls
            ),
            headers = mapOf("Authorization" to "Bearer session-token")
        )
    }
    var viewerEventsHandler: () -> Flow<SseStreamEvent> = { emptyFlow() }
    var partyEventsHandler: (String) -> Flow<SseStreamEvent> = { emptyFlow() }
    val viewerEventLastIds = CopyOnWriteArrayList<String?>()
    val partyEventLastIds = CopyOnWriteArrayList<String?>()

    override suspend fun listParties(): List<PartySummary> {
        listRequests += Unit
        return listHandler()
    }

    override suspend fun createParty(itemId: String): PartyDetail {
        createRequests += itemId
        return createHandler(itemId)
    }

    override suspend fun party(partyId: String): PartyDetail {
        partyRequests += partyId
        return partyHandler(partyId)
    }

    override suspend fun joinParty(partyId: String): PartyDetail {
        joinRequests += partyId
        return joinHandler(partyId)
    }

    override suspend fun leaveParty(partyId: String) {
        leaveRequests += partyId
        leaveHandler(partyId)
    }

    override suspend fun setPartyReady(partyId: String, ready: Boolean): PartyDetail {
        readyRequests += partyId to ready
        return readyHandler(partyId, ready)
    }

    override suspend fun startParty(partyId: String): PartyDetail {
        startRequests += partyId
        return startHandler(partyId)
    }

    override suspend fun sendPartyChat(partyId: String, kind: PartyChatKind, body: String) {
        chatRequests += Triple(partyId, kind, body)
        chatHandler(partyId, kind, body)
    }

    override suspend fun controlParty(partyId: String, action: PartyControlAction) {
        controlRequests += partyId to action
        controlHandler(partyId, action)
    }

    override suspend fun subtitles(itemId: String): List<PlaybackSubtitleTrack> {
        subtitleRequests += itemId
        return subtitlesHandler(itemId)
    }

    override suspend fun hlsPlaylistStatus(masterPlaylistUrl: String): Int {
        hlsStatusRequests += masterPlaylistUrl
        return hlsStatusHandler(masterPlaylistUrl)
    }

    override fun partyHlsMediaRequest(sessionId: String): PlaybackMediaRequest {
        hlsMediaRequests += sessionId
        return hlsMediaRequestHandler(sessionId)
    }

    override fun partyEvents(partyId: String, lastEventId: String?): Flow<SseStreamEvent> {
        partyEventLastIds += lastEventId
        return partyEventsHandler(partyId)
    }

    override fun viewerEvents(lastEventId: String?): Flow<SseStreamEvent> {
        viewerEventLastIds += lastEventId
        return viewerEventsHandler()
    }
}

internal class FakePartyDiscovery(initial: PartyDiscoveryState = PartyDiscoveryState()) :
    PartyDiscovery {
    private val stateFlow = MutableStateFlow(initial)
    override val state: StateFlow<PartyDiscoveryState> = stateFlow
    val refreshCalls = CopyOnWriteArrayList<Unit>()
    val refreshIfLoadedCalls = CopyOnWriteArrayList<Unit>()
    val applied = CopyOnWriteArrayList<PartyDetail>()
    val visibleOwners = CopyOnWriteArrayList<String>()
    var foregroundCalls = 0
    var backgroundCalls = 0
    var onRefresh: suspend () -> Unit = {}

    fun setState(state: PartyDiscoveryState) {
        stateFlow.value = state
    }

    override suspend fun refresh() {
        refreshCalls += Unit
        onRefresh()
    }

    override suspend fun refreshIfLoaded() {
        refreshIfLoadedCalls += Unit
        onRefresh()
    }

    override fun apply(detail: PartyDetail) {
        applied += detail
        val summary = PartySummary(
            id = detail.id,
            itemId = detail.itemId,
            itemTitle = detail.itemTitle,
            posterUrl = detail.posterUrl,
            state = detail.state,
            seatCount = detail.connectedSeats.size,
            createdByName = detail.createdBy.displayName,
            createdByAvatarKey = detail.createdBy.avatarKey
        )
        stateFlow.value = stateFlow.value.copy(
            summaries = listOf(summary) + stateFlow.value.summaries
                .filterNot { it.id == summary.id || it.itemId == summary.itemId },
            hasLoaded = true,
            errorMessage = null
        )
    }

    override fun onVisible(owner: String) {
        visibleOwners += owner
    }

    override fun onHidden(owner: String) {
        visibleOwners -= owner
    }

    override fun onForeground() {
        foregroundCalls += 1
    }

    override fun onBackground() {
        backgroundCalls += 1
    }
}

internal class FakePartyClock(var nowMillis: Long = 0L) : PartyClock {
    override fun nowMillis(): Long = nowMillis
}

internal class FakePartySleeper : PartySleeper {
    val sleeps = CopyOnWriteArrayList<Long>()
    var onSleep: suspend (Long) -> Unit = {}
    override suspend fun sleep(millis: Long) {
        sleeps += millis
        onSleep(millis)
    }
}

/** Suspends inside sleep until [release] is called, for polling tests. */
internal class ManualPartySleeper : PartySleeper {
    val requests = Channel<Long>(Channel.UNLIMITED)

    @Volatile
    private var waiter: kotlinx.coroutines.CompletableDeferred<Unit>? = null

    override suspend fun sleep(millis: Long) {
        requests.send(millis)
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        waiter = gate
        try {
            gate.await()
        } finally {
            if (waiter === gate) waiter = null
        }
    }

    fun release() {
        val current = waiter
        waiter = null
        current?.complete(Unit)
    }
}

internal fun samplePartySeat(
    userId: String = "user-1",
    name: String = "Alex",
    ready: Boolean = false,
    connected: Boolean = true,
    avatarKey: String? = null
): PartySeat = PartySeat(
    userId = userId,
    displayName = name,
    ready = ready,
    connected = connected,
    avatarKey = avatarKey
)

internal fun samplePartyMember(
    userId: String = "user-1",
    name: String = "Alex",
    avatarKey: String? = null
): PartyMember = PartyMember(userId = userId, displayName = name, avatarKey = avatarKey)

internal fun samplePartySession(
    sessionId: String = "party-session-1",
    startSeconds: Double = 10.0,
    tierNames: List<String> = listOf("720p"),
    subtitleTrackId: String? = null
): PartySessionInfo = PartySessionInfo(
    sessionId = sessionId,
    sessionStartSeconds = startSeconds,
    tierNames = tierNames,
    subtitleTrackId = subtitleTrackId
)

internal fun samplePartyTransport(
    playing: Boolean = true,
    positionSeconds: Double = 30.0,
    pausedBy: PartyMember? = null,
    session: PartySessionInfo? = samplePartySession()
): PartyTransport = PartyTransport(
    playing = playing,
    positionSeconds = positionSeconds,
    pausedBy = pausedBy,
    session = session
)

internal fun samplePartyChatMessage(
    id: Long = 1L,
    kind: PartyChatKind = PartyChatKind.Text,
    userId: String = "user-1",
    name: String = "Alex",
    body: String = "Hello"
): PartyChatMessage = PartyChatMessage(
    id = id,
    kind = kind,
    userId = userId,
    displayName = name,
    body = body
)

internal fun samplePartyDetail(
    id: String = "party-1",
    itemId: String = "item-1",
    itemTitle: String = "Arrival",
    state: PartyState = PartyState.Lobby,
    createdBy: PartyMember = samplePartyMember(),
    seats: List<PartySeat> = listOf(samplePartySeat()),
    durationSeconds: Double = 120.0,
    recentChat: List<PartyChatMessage> = emptyList(),
    transport: PartyTransport? = if (state == PartyState.Live) samplePartyTransport() else null
): PartyDetail = PartyDetail(
    id = id,
    itemId = itemId,
    itemTitle = itemTitle,
    posterUrl = "/api/v1/items/$itemId/images/poster",
    state = state,
    createdBy = createdBy,
    seats = seats,
    durationSeconds = durationSeconds,
    recentChat = recentChat,
    transport = transport
)

internal fun samplePartySummary(
    id: String = "party-1",
    itemId: String = "item-1",
    title: String = "Arrival",
    state: PartyState = PartyState.Lobby,
    seatCount: Int = 1,
    creatorName: String = "Alex"
): PartySummary = PartySummary(
    id = id,
    itemId = itemId,
    itemTitle = title,
    posterUrl = "/api/v1/items/$itemId/images/poster",
    state = state,
    seatCount = seatCount,
    createdByName = creatorName
)

internal fun roomFrame(event: String, data: String, id: String? = null): SseStreamEvent.Frame =
    SseStreamEvent.Frame(SseFrame(data = data, event = event, id = id))

internal fun viewerFrame(event: String, data: String): SseStreamEvent.Frame =
    SseStreamEvent.Frame(SseFrame(data = data, event = event))

internal class PartyTestFixturesSmokeTest {
    @Test
    fun `fixtures expose live party with transport and burnable flag defaults`() {
        val detail = samplePartyDetail(state = PartyState.Live)
        assertEquals(PartyState.Live, detail.state)
        assertEquals("party-session-1", detail.transport?.session?.sessionId)
        assertEquals("Alex", samplePartySeat().displayName)
        assertEquals("Hello", samplePartyChatMessage().body)
    }
}
