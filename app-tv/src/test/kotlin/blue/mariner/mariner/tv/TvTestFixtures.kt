package blue.mariner.mariner.tv

import android.content.Context
import android.view.View
import blue.mariner.mariner.core.api.BrowseRequest
import blue.mariner.mariner.core.api.CastMember
import blue.mariner.mariner.core.api.CrewMember
import blue.mariner.mariner.core.api.Genre
import blue.mariner.mariner.core.api.HlsSessionResponse
import blue.mariner.mariner.core.api.HomeLibraryRow
import blue.mariner.mariner.core.api.HomeResponse
import blue.mariner.mariner.core.api.ItemDetail
import blue.mariner.mariner.core.api.LibraryEntry
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MediaItem
import blue.mariner.mariner.core.api.MediaLibrary
import blue.mariner.mariner.core.api.PaginatedLibraryEntries
import blue.mariner.mariner.core.api.PaginatedMediaItems
import blue.mariner.mariner.core.api.Person
import blue.mariner.mariner.core.api.PlaybackStateResponse
import blue.mariner.mariner.core.api.PlaybackSyncRequest
import blue.mariner.mariner.core.api.PlaybackSyncResponse
import blue.mariner.mariner.core.api.PlaybackUpdateRequest
import blue.mariner.mariner.core.api.SearchResponse
import blue.mariner.mariner.core.api.Season
import blue.mariner.mariner.core.api.SeasonDetail
import blue.mariner.mariner.core.api.Show
import blue.mariner.mariner.core.api.ShowDetail
import blue.mariner.mariner.core.api.ShowMetadata
import blue.mariner.mariner.core.api.ShowReference
import blue.mariner.mariner.core.api.TechnicalInfoResponse
import blue.mariner.mariner.core.api.TechnicalSummaryResponse
import blue.mariner.mariner.core.api.UserProfile
import blue.mariner.mariner.core.playback.PlaybackCapabilities
import blue.mariner.mariner.core.playback.PlaybackEngineEvent as TvPlaybackEngineEvent
import blue.mariner.mariner.core.playback.PlaybackMarkersResponse
import blue.mariner.mariner.core.playback.PlaybackMediaRequest
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackSource
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionNotice
import blue.mariner.mariner.core.session.SessionProfileFence
import blue.mariner.mariner.tv.error.TvErrorMessages
import blue.mariner.mariner.tv.gateway.TvGateway
import blue.mariner.mariner.tv.playback.TvPlaybackChanges
import blue.mariner.mariner.tv.playback.TvPlaybackClientSessionIdProvider
import blue.mariner.mariner.tv.playback.TvPlaybackEngine
import blue.mariner.mariner.tv.playback.TvPlaybackTicker
import blue.mariner.mariner.tv.playback.TvPlaybackTiming
import blue.mariner.mariner.tv.playback.TvPlaybackViewModel
import blue.mariner.mariner.tv.session.SessionGateway
import blue.mariner.mariner.tv.session.TvDeviceChallenge
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

internal data class TvSignInCall(
    val serverAddress: String,
    val username: String,
    val password: String
)

internal class FakeTvSessionGateway(initialSession: Session? = testTvSession()) : SessionGateway {
    val sessionState = MutableStateFlow(initialSession)
    val noticeState = MutableStateFlow<SessionNotice?>(null)
    override val session: StateFlow<Session?> = sessionState
    override val notice: StateFlow<SessionNotice?> = noticeState

    var restoreCalls = 0
    var signOutCalls = 0
    var unauthorizedCalls = 0
    val signInCalls = CopyOnWriteArrayList<TvSignInCall>()
    val applyProfileCalls = CopyOnWriteArrayList<Pair<UserProfile, SessionProfileFence>>()
    var client: MarinerApiClient? = null
    var themeBootClientValue: MarinerApiClient? = null
    var themeBootClientHandler: (suspend () -> MarinerApiClient?)? = null
    var applyProfileResult: Boolean? = null
    var noticeAfterApply: SessionNotice? = null
    var validateSessionHandler: suspend () -> Unit = {}

    var restoreHandler: suspend () -> Unit = {}
    var deviceStartHandler: suspend (String) -> TvDeviceChallenge = {
        error("Unexpected device sign-in")
    }

    override suspend fun startDeviceSignIn(serverAddress: String) =
        deviceStartHandler(serverAddress)

    var signInHandler: suspend (String, String, String) -> Unit = { server, username, _ ->
        sessionState.value = testTvSession(
            serverUrl = server,
            userId = "user-1",
            username = username,
            displayName = username
        )
    }
    var signOutHandler: suspend () -> Unit = { sessionState.value = null }
    var unauthorizedHandler: suspend () -> Unit = {
        sessionState.value = null
        noticeState.value = SessionNotice.SessionExpired
    }

    override fun authenticatedClient(): MarinerApiClient? = client

    override suspend fun themeBootClient(): MarinerApiClient? =
        themeBootClientHandler?.invoke() ?: themeBootClientValue ?: client

    override suspend fun restore() {
        restoreCalls += 1
        restoreHandler()
    }

    override suspend fun validateSession() {
        validateSessionHandler()
    }

    override suspend fun signIn(serverAddress: String, username: String, password: String) {
        signInCalls += TvSignInCall(serverAddress, username, password)
        signInHandler(serverAddress, username, password)
    }

    override suspend fun signOut() {
        signOutCalls += 1
        signOutHandler()
    }

    override suspend fun handleUnauthorized() {
        unauthorizedCalls += 1
        unauthorizedHandler()
    }

    override suspend fun applyProfile(profile: UserProfile, expectedProfileId: String): Boolean =
        applyProfile(profile, SessionProfileFence("", "", expectedProfileId))

    override suspend fun applyProfile(profile: UserProfile, fence: SessionProfileFence): Boolean {
        applyProfileCalls += profile to fence
        applyProfileResult?.let { return it }
        val active = sessionState.value ?: return false
        if (fence.serverUrl.isNotEmpty() && active.serverUrl != fence.serverUrl) return false
        if (fence.userId.isNotEmpty() && active.userId != fence.userId) return false
        if (active.profileId != fence.profileId) return false
        if (active.profileId.isNotEmpty() && active.profileId != profile.id) return false
        sessionState.value = active.copy(
            displayName = profile.displayName.trim().takeIf(String::isNotEmpty)
                ?: active.displayName?.trim()?.takeIf(String::isNotEmpty)
                ?: active.username,
            profileKind = profile.kind,
            profileId = profile.id,
            avatarKey = profile.avatarKey,
            maxContentRating = profile.maxContentRating,
            themeId = profile.themeId
        )
        noticeState.value = noticeAfterApply
        return true
    }
}

internal data class DirectRequestCall(val itemId: String, val startSeconds: Double?)

internal class FakeTvGateway : TvGateway {
    var markersHandler: suspend (String) -> PlaybackMarkersResponse = {
        PlaybackMarkersResponse(emptyList())
    }

    override suspend fun markers(itemId: String) = markersHandler(itemId)

    var profile = blue.mariner.mariner.core.playback.PlaybackProfile()

    override suspend fun playbackProfile() = profile

    var fetchPerson: suspend (String) -> Person = { Person(it, "Lee") }
    var fetchCredits: suspend (String, Long, Long) -> PaginatedLibraryEntries =
        { _, _, _ -> PaginatedLibraryEntries() }

    override suspend fun person(id: String) = fetchPerson(id)

    override suspend fun personCredits(id: String, offset: Long, limit: Long) =
        fetchCredits(id, offset, limit)

    val launches = CopyOnWriteArrayList<Boolean>()
    val readOnlyRequests = CopyOnWriteArrayList<Boolean>()
    val mutations = CopyOnWriteArrayList<PlaybackSyncRequest>()
    var snapshot: PlaybackSyncResponse? = null
    var snapshotHandler: suspend () -> PlaybackSyncResponse? = { snapshot }
    var syncHandler: suspend () -> PlaybackSyncResponse = {
        checkNotNull(snapshot).copy(outcome = "conflict")
    }

    override suspend fun playbackSync(itemId: String, launch: Boolean): PlaybackSyncResponse? {
        launches += launch
        return snapshotHandler()
    }

    override suspend fun updatePlaybackSync(
        itemId: String,
        request: PlaybackSyncRequest
    ): PlaybackSyncResponse {
        mutations += request
        return syncHandler()
    }

    val homeCalls = CopyOnWriteArrayList<Unit>()
    val browseRequests = CopyOnWriteArrayList<BrowseRequest>()
    val itemRequests = CopyOnWriteArrayList<String>()
    val showRequests = CopyOnWriteArrayList<String>()
    val seasonRequests = CopyOnWriteArrayList<String>()
    val seasonItemRequests = CopyOnWriteArrayList<Triple<String, Int?, Int?>>()
    val searchRequests = CopyOnWriteArrayList<Triple<String, String?, Pair<Int?, Int?>>>()
    val technicalInfoRequests = CopyOnWriteArrayList<String>()
    val playbackStateRequests = CopyOnWriteArrayList<String>()
    val updateRequests = CopyOnWriteArrayList<Pair<String, PlaybackUpdateRequest>>()
    val startHlsRequests = CopyOnWriteArrayList<TvPlaybackTestHlsStart>()
    val endHlsRequests = CopyOnWriteArrayList<Pair<String, String?>>()
    val hlsStatusRequests = CopyOnWriteArrayList<String>()
    val directRequests = CopyOnWriteArrayList<DirectRequestCall>()
    val hlsMediaRequests = CopyOnWriteArrayList<String>()

    var homeHandler: suspend () -> HomeResponse = { sampleTvHome() }
    var browseHandler: suspend (BrowseRequest) -> PaginatedLibraryEntries = { request ->
        val libraryId = request.scope.id ?: ""
        PaginatedLibraryEntries(
            items = listOf(sampleTvMediaEntry(id = "$libraryId-movie")),
            total = 1,
            offset = request.offset ?: 0,
            limit = request.limit ?: 24
        )
    }
    var itemHandler: suspend (String) -> ItemDetail = { sampleTvItemDetail(it) }
    var showHandler: suspend (String) -> ShowDetail = { sampleTvShowDetail(it) }
    var seasonHandler: suspend (String) -> SeasonDetail = { sampleTvSeasonDetail(it) }
    var seasonItemsHandler: suspend (String, Int?, Int?) -> PaginatedMediaItems = { _, _, _ ->
        PaginatedMediaItems(items = emptyList(), total = 0, offset = 0, limit = 24)
    }
    var searchHandler: suspend (String, String?, Int?, Int?) -> SearchResponse =
        { _, _, _, _ -> SearchResponse() }
    var technicalInfoHandler: suspend (String) -> TechnicalInfoResponse = { itemId ->
        sampleTvTechnicalInfo(itemId = itemId)
    }
    var playbackStateHandler: suspend (String) -> PlaybackStateResponse? = { null }
    var updateHandler: suspend (String, PlaybackUpdateRequest) -> PlaybackStateResponse? = {
            itemId,
            request
        ->
        PlaybackStateResponse(
            mediaItemId = itemId,
            positionSeconds = request.positionSeconds,
            durationSeconds = request.durationSeconds,
            completed = request.positionSeconds >= request.durationSeconds * 0.95,
            updatedAt = 0L
        )
    }
    var startHlsHandler: suspend (TvPlaybackTestHlsStart) -> HlsSessionResponse = { request ->
        HlsSessionResponse(
            sessionId = "hls-session-${startHlsRequests.size}",
            masterPlaylistUrl = "/api/v1/hls/session-${startHlsRequests.size}/master.m3u8",
            activeTiers = listOf("720p"),
            durationSeconds = 100.0,
            startSeconds = request.startSeconds ?: 0.0,
            deliveredMode = "sdr_tone_mapped"
        )
    }
    var endHlsHandler: suspend (String, String?) -> Unit = { _, _ -> }
    var hlsPlaylistStatusHandler: suspend (String) -> Int = { 200 }
    var directRequestHandler: (String, Double?) -> PlaybackMediaRequest = { itemId, _ ->
        PlaybackMediaRequest(
            source = PlaybackSource(
                url = "https://media.example.com/api/v1/items/$itemId/stream",
                mode = PlaybackMode.Direct
            )
        )
    }
    var hlsMediaRequestHandler: (String) -> PlaybackMediaRequest = { url ->
        PlaybackMediaRequest(
            source = PlaybackSource(
                url = if (url.startsWith("http")) url else "https://media.example.com$url",
                mode = PlaybackMode.Hls
            )
        )
    }

    override suspend fun home(): HomeResponse {
        homeCalls += Unit
        return homeHandler()
    }

    override suspend fun browse(request: BrowseRequest): PaginatedLibraryEntries {
        browseRequests += request
        return browseHandler(request)
    }

    override suspend fun item(id: String): ItemDetail {
        itemRequests += id
        return itemHandler(id)
    }

    override suspend fun show(id: String): ShowDetail {
        showRequests += id
        return showHandler(id)
    }

    override suspend fun season(id: String): SeasonDetail {
        seasonRequests += id
        return seasonHandler(id)
    }

    override suspend fun seasonItems(id: String, offset: Int?, limit: Int?): PaginatedMediaItems {
        seasonItemRequests += Triple(id, offset, limit)
        return seasonItemsHandler(id, offset, limit)
    }

    override suspend fun search(
        query: String,
        type: String?,
        offset: Int?,
        limit: Int?
    ): SearchResponse {
        searchRequests += Triple(query, type, offset to limit)
        return searchHandler(query, type, offset, limit)
    }

    override suspend fun technicalInfo(itemId: String): TechnicalInfoResponse {
        technicalInfoRequests += itemId
        return technicalInfoHandler(itemId)
    }

    override suspend fun playbackState(itemId: String): PlaybackStateResponse? {
        playbackStateRequests += itemId
        return playbackStateHandler(itemId)
    }

    override suspend fun updatePlaybackState(
        itemId: String,
        request: PlaybackUpdateRequest
    ): PlaybackStateResponse? {
        updateRequests += itemId to request
        return updateHandler(itemId, request)
    }

    override suspend fun startHlsSession(
        itemId: String,
        startSeconds: Double?,
        clientSessionId: String?,
        subtitleTrackId: String?,
        hdr: Boolean?,
        playbackSync: Boolean,
        audioIndex: Long?
    ): HlsSessionResponse {
        readOnlyRequests += playbackSync
        val request = TvPlaybackTestHlsStart(
            itemId,
            startSeconds,
            clientSessionId,
            subtitleTrackId,
            hdr,
            audioIndex
        )
        startHlsRequests += request
        return startHlsHandler(request)
    }

    override suspend fun endHlsSession(sessionId: String, clientSessionId: String?) {
        endHlsRequests += sessionId to clientSessionId
        endHlsHandler(sessionId, clientSessionId)
    }

    override suspend fun hlsPlaylistStatus(masterPlaylistUrl: String): Int {
        hlsStatusRequests += masterPlaylistUrl
        return hlsPlaylistStatusHandler(masterPlaylistUrl)
    }

    override fun directMediaRequest(
        itemId: String,
        startSeconds: Double?,
        playbackSync: Boolean
    ): PlaybackMediaRequest {
        readOnlyRequests += playbackSync
        directRequests += DirectRequestCall(itemId, startSeconds)
        return directRequestHandler(itemId, startSeconds)
    }

    override fun hlsMediaRequest(masterPlaylistUrl: String): PlaybackMediaRequest {
        hlsMediaRequests += masterPlaylistUrl
        return hlsMediaRequestHandler(masterPlaylistUrl)
    }
}

internal data class TvPlaybackTestHlsStart(
    val itemId: String,
    val startSeconds: Double?,
    val clientSessionId: String?,
    val subtitleTrackId: String?,
    val hdr: Boolean?,
    val audioIndex: Long? = null
)

internal data class TvPrepareCall(
    val request: PlaybackMediaRequest,
    val startPositionMs: Long,
    val playWhenReady: Boolean
)

internal class FakeTvPlaybackEngine : TvPlaybackEngine {
    private val eventFlow = MutableSharedFlow<TvPlaybackEngineEvent>(extraBufferCapacity = 32)
    override val events: Flow<TvPlaybackEngineEvent> = eventFlow

    val prepares = CopyOnWriteArrayList<TvPrepareCall>()
    val playCalls = CopyOnWriteArrayList<Unit>()
    val pauseCalls = CopyOnWriteArrayList<Unit>()
    val seekCalls = CopyOnWriteArrayList<Long>()
    var releaseCount = 0
    var positionMs = 0L
    var duration = 100_000L
    var seekableEnd: Long? = null
    var playing = false
    var prepareFailure: RuntimeException? = null

    override fun prepare(
        request: PlaybackMediaRequest,
        startPositionMs: Long,
        playWhenReady: Boolean
    ) {
        prepares += TvPrepareCall(request, startPositionMs, playWhenReady)
        prepareFailure?.let { throw it }
        playing = playWhenReady
    }

    override fun play() {
        playCalls += Unit
        playing = true
    }

    override fun pause() {
        pauseCalls += Unit
        playing = false
    }

    override fun seekTo(positionMs: Long) {
        seekCalls += positionMs
        this.positionMs = positionMs
    }

    override fun currentPositionMs(): Long = positionMs

    override fun durationMs(): Long = duration

    override fun seekableEndMs(): Long? = seekableEnd

    override fun isPlaying(): Boolean = playing

    override fun playbackSpeed(): Float = 1f

    override fun createSurface(context: Context): View = View(context)

    override fun detachSurface(surface: View) = Unit

    override fun release() {
        releaseCount += 1
        playing = false
    }

    suspend fun emit(event: TvPlaybackEngineEvent) {
        eventFlow.emit(event)
    }
}

internal class FakeTvPlaybackTicker : TvPlaybackTicker {
    private val tickFlow = MutableSharedFlow<Unit>(extraBufferCapacity = 32)

    override fun ticks(): Flow<Unit> = tickFlow

    suspend fun tick() {
        tickFlow.emit(Unit)
    }
}

internal suspend fun <T> StateFlow<T>.awaitTvState(predicate: (T) -> Boolean): T =
    withContext(Dispatchers.Default) {
        withTimeout(5_000) {
            first(predicate)
        }
    }

internal suspend fun awaitTvCondition(timeoutMs: Long = 5_000, predicate: () -> Boolean) {
    withContext(Dispatchers.Default) {
        withTimeout(timeoutMs) {
            while (!predicate()) {
                delay(10)
            }
        }
    }
}

internal fun testTvSession(
    serverUrl: String = "https://media.example.com",
    userId: String = "user-1",
    username: String = "alex",
    displayName: String? = "Alex",
    isAdmin: Boolean = false,
    profileKind: String = "standard",
    profileId: String = "profile-1",
    maxContentRating: String? = null,
    avatarKey: String? = null,
    themeId: String? = null
): Session = Session(
    serverUrl = serverUrl,
    sessionToken = "session-token",
    deviceToken = "device-token",
    userId = userId,
    username = username,
    displayName = displayName,
    isAdmin = isAdmin,
    profileKind = profileKind,
    profileId = profileId,
    avatarKey = avatarKey,
    maxContentRating = maxContentRating,
    themeId = themeId
)

internal fun sampleTvLibrary(
    id: String = "lib-1",
    name: String = "Movies",
    type: String = "movie",
    itemCount: Int = 12
): MediaLibrary = MediaLibrary(id = id, name = name, type = type, itemCount = itemCount)

internal fun sampleTvMediaEntry(
    id: String = "movie-1",
    title: String = "Arrival",
    year: Int? = 2016,
    positionSeconds: Double? = null,
    durationSeconds: Double? = null
): LibraryEntry = LibraryEntry(
    kind = "movie",
    item = MediaItem(
        id = id,
        title = title,
        year = year,
        positionSeconds = positionSeconds,
        durationSeconds = durationSeconds
    )
)

internal fun sampleTvShowEntry(
    id: String = "show-1",
    title: String = "The Show",
    episodeCount: Int = 8
): LibraryEntry = LibraryEntry(
    kind = "tv",
    show = Show(id = id, title = title, year = 2020),
    episodeCount = episodeCount
)

internal fun sampleTvHome(): HomeResponse = HomeResponse(
    libraries = listOf(
        sampleTvLibrary(id = "lib-movies", name = "Movies", type = "movie", itemCount = 4),
        sampleTvLibrary(id = "lib-tv", name = "Series", type = "tv", itemCount = 2)
    ),
    featured = listOf(sampleTvShowEntry()),
    continueWatching = listOf(
        MediaItem(
            id = "item-c1",
            title = "Continue Movie",
            positionSeconds = 30.0,
            durationSeconds = 100.0
        )
    ),
    upNext = listOf(
        MediaItem(id = "item-u1", title = "Next Episode", episodeNumber = 2, seasonNumber = 1)
    ),
    favorites = listOf(MediaItem(id = "item-f1", title = "Favorite Movie")),
    recentlyAdded = listOf(
        HomeLibraryRow(
            library = sampleTvLibrary(id = "lib-movies", name = "Movies", type = "movie"),
            recentlyAdded = listOf(sampleTvMediaEntry(id = "item-r1", title = "Recent Movie"))
        )
    )
)

internal fun sampleTvItemDetail(id: String = "item-1", missing: Boolean = false): ItemDetail =
    ItemDetail(
        id = id,
        libraryId = "lib-1",
        title = "Arrival",
        year = 2016,
        runtime = 116,
        overview = "A linguist meets visitors.",
        posterUrl = "https://media.example.com/poster.jpg",
        releaseDate = "2016-11-11",
        voteAverage = 7.6,
        contentRating = "PG-13",
        status = "Released",
        originalLanguage = "en",
        originalCountry = "US",
        marinerScore = 8.0,
        genres = listOf(
            Genre(id = "g1", key = "sci-fi", name = "Science fiction"),
            Genre(id = "g2", key = "drama", name = "Drama")
        ),
        cast = listOf(
            CastMember(
                id = "c1",
                personId = "p1",
                name = "Amy Adams",
                characterName = "Louise Banks"
            )
        ),
        crew = listOf(
            CrewMember(id = "cr1", personId = "p2", name = "Denis Villeneuve", job = "Director")
        ),
        missingSince = if (missing) 1_700_000_000L else null
    )

internal fun sampleTvShowDetail(id: String = "show-1"): ShowDetail = ShowDetail(
    show = ShowMetadata(
        id = id,
        libraryId = "lib-2",
        title = "The Show",
        overview = "A long running series.",
        year = 2020,
        posterUrl = "https://media.example.com/show.jpg",
        contentRating = "TV-14",
        status = "Returning series",
        originalLanguage = "en",
        originalCountry = "US",
        originalNetwork = "Mariner Channel",
        score = 8.2,
        marinerScore = 9.0,
        averageRuntime = 45
    ),
    seasons = listOf(
        Season(id = "season-2", showId = id, seasonNumber = 2, name = "Second Season", year = 2022),
        Season(id = "season-1", showId = id, seasonNumber = 1, name = null, year = 2019)
    ),
    cast = listOf(
        CastMember(id = "c1", personId = "p1", name = "Lead Actor", characterName = "Role")
    ),
    crew = listOf(
        CrewMember(id = "cr1", personId = "p2", name = "Show Runner", job = "Creator")
    ),
    genres = listOf(Genre(id = "g1", key = "drama", name = "Drama"))
)

internal fun sampleTvSeasonDetail(id: String = "season-1"): SeasonDetail = SeasonDetail(
    season = Season(
        id = id,
        showId = "show-1",
        seasonNumber = 1,
        name = "Season One",
        overview = "The first season.",
        year = 2019
    ),
    show = ShowReference(id = "show-1", title = "The Show"),
    cast = listOf(
        CastMember(id = "c1", personId = "p1", name = "Lead Actor", characterName = "Role")
    ),
    crew = listOf(
        CrewMember(id = "cr1", personId = "p2", name = "Show Runner", job = "Creator")
    ),
    genres = listOf(Genre(id = "g1", key = "drama", name = "Drama"))
)

internal fun sampleTvEpisode(
    id: String = "episode-1",
    title: String? = "Pilot",
    episodeNumber: Int = 1
): MediaItem = MediaItem(
    id = id,
    title = title,
    showTitle = "The Show",
    seasonNumber = 1,
    episodeNumber = episodeNumber,
    overview = "The beginning."
)

internal fun sampleTvSearchResponse(): SearchResponse = SearchResponse(
    items = listOf(
        sampleTvMediaEntry(id = "movie-1", title = "Arrival"),
        sampleTvShowEntry(id = "show-1", title = "The Show")
    ),
    people = listOf(Person(id = "person-1", name = "Amy Adams", creditCount = 12)),
    suggestion = "Arrival",
    total = 2,
    offset = 0,
    limit = 20
)

internal fun sampleTvTechnicalInfo(
    itemId: String = "item-1",
    probeState: String = "ok",
    container: String = "mp4",
    videoCodec: String = "h264",
    audioCodec: String = "aac",
    durationSeconds: Double = 120.0
): TechnicalInfoResponse = TechnicalInfoResponse(
    summary = TechnicalSummaryResponse(
        container = container,
        videoCodec = videoCodec,
        audioCodec = audioCodec,
        durationSeconds = durationSeconds,
        createdAt = 1L,
        updatedAt = 1L
    ),
    probeState = probeState
)

internal fun sampleTvPlaybackState(
    itemId: String = "item-1",
    positionSeconds: Double = 30.0,
    durationSeconds: Double = 120.0,
    completed: Boolean = false
): PlaybackStateResponse = PlaybackStateResponse(
    mediaItemId = itemId,
    positionSeconds = positionSeconds,
    durationSeconds = durationSeconds,
    completed = completed,
    updatedAt = 1L
)

internal fun testTvPlaybackTiming(): TvPlaybackTiming = TvPlaybackTiming(
    hlsPlaylistPollIntervalMs = 2L,
    hlsPlaylistTimeoutMs = 300L,
    hlsStartRetryDelaysMs = listOf(1L, 1L),
    hlsDeleteTimeoutMs = 200L,
    tickerIntervalMs = 1_000L
)

internal fun createTvPlaybackViewModel(
    context: Context,
    gateway: TvGateway = FakeTvGateway(),
    sessionGateway: SessionGateway = FakeTvSessionGateway(),
    engine: FakeTvPlaybackEngine = FakeTvPlaybackEngine(),
    ticker: FakeTvPlaybackTicker = FakeTvPlaybackTicker(),
    capabilities: PlaybackCapabilities = PlaybackCapabilities(),
    timing: TvPlaybackTiming = testTvPlaybackTiming(),
    clientSessionId: String = "client-session-1",
    changes: TvPlaybackChanges = TvPlaybackChanges()
): TvPlaybackViewModel = TvPlaybackViewModel(
    gateway = gateway,
    sessionGateway = sessionGateway,
    engine = engine,
    capabilities = capabilities,
    errorMessages = TvErrorMessages(context),
    ticker = ticker,
    clientSessionIdProvider = TvPlaybackClientSessionIdProvider { clientSessionId },
    timing = timing,
    context = context,
    changes = changes
)

class TvTestFixturesTest {
    @Test
    fun `sample fixtures stay aligned across entries and session defaults`() {
        val session = testTvSession()
        assertEquals("https://media.example.com", session.serverUrl)
        assertEquals("Alex", session.effectiveDisplayName)
        val home = sampleTvHome()
        assertEquals(2, home.libraries.size)
        assertEquals("show-1", home.featured.single().show?.id)
        assertEquals(30.0, home.continueWatching.single().positionSeconds)
        assertTrue(sampleTvItemDetail().missingSince == null)
        assertTrue(sampleTvItemDetail(missing = true).missingSince != null)
        assertEquals("ok", sampleTvTechnicalInfo().probeState)
    }
}
