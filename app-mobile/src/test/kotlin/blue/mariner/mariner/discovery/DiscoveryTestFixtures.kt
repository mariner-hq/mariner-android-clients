package blue.mariner.mariner.discovery

import blue.mariner.mariner.core.api.BrowseRequest
import blue.mariner.mariner.core.api.CastMember
import blue.mariner.mariner.core.api.Company
import blue.mariner.mariner.core.api.CrewMember
import blue.mariner.mariner.core.api.Genre
import blue.mariner.mariner.core.api.ItemDetail
import blue.mariner.mariner.core.api.LibraryEntry
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MediaItem
import blue.mariner.mariner.core.api.PaginatedLibraryEntries
import blue.mariner.mariner.core.api.PaginatedMediaItems
import blue.mariner.mariner.core.api.Person
import blue.mariner.mariner.core.api.PlaybackSyncRequest
import blue.mariner.mariner.core.api.PlaybackSyncResponse
import blue.mariner.mariner.core.api.SearchResponse
import blue.mariner.mariner.core.api.Season
import blue.mariner.mariner.core.api.SeasonDetail
import blue.mariner.mariner.core.api.Show
import blue.mariner.mariner.core.api.ShowDetail
import blue.mariner.mariner.core.api.ShowMetadata
import blue.mariner.mariner.core.api.ShowReference
import blue.mariner.mariner.core.api.Trailer
import blue.mariner.mariner.core.api.UserProfile
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionNotice
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.session.SessionGateway
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

internal class FakeDiscoveryGateway : DiscoveryGateway {
    val browseRequests = CopyOnWriteArrayList<BrowseRequest>()
    val itemRequests = CopyOnWriteArrayList<String>()
    val showRequests = CopyOnWriteArrayList<String>()
    val seasonRequests = CopyOnWriteArrayList<String>()
    val seasonItemRequests = CopyOnWriteArrayList<Triple<String, Int?, Int?>>()
    val searchRequests = CopyOnWriteArrayList<Triple<String, String?, Pair<Int?, Int?>>>()

    var browseHandler: suspend (BrowseRequest) -> PaginatedLibraryEntries = {
        PaginatedLibraryEntries()
    }
    var itemHandler: suspend (String) -> ItemDetail = { error("Unexpected item request") }
    var snapshot: suspend (String) -> PlaybackSyncResponse? = { error("Unexpected read") }
    var change: suspend (String, PlaybackSyncRequest) -> PlaybackSyncResponse =
        { _, _ -> error("Unexpected write") }
    var localAction: DetailPlayAction? = null

    override suspend fun localPlayAction(id: String) = localAction

    override suspend fun watchedSnapshot(id: String) = snapshot(id)

    override suspend fun changeWatched(id: String, request: PlaybackSyncRequest) =
        change(id, request)

    var showHandler: suspend (String) -> ShowDetail = { error("Unexpected show request") }
    var seasonHandler: suspend (String) -> SeasonDetail = { error("Unexpected season request") }
    var seasonItemsHandler: suspend (String, Int?, Int?) -> PaginatedMediaItems = { _, _, _ ->
        PaginatedMediaItems()
    }
    var searchHandler: suspend (String, String?, Int?, Int?) -> SearchResponse = { _, _, _, _ ->
        SearchResponse()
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
}

internal class FakeSessionGateway(initialSession: Session? = testSession()) : SessionGateway {
    val sessionState = MutableStateFlow(initialSession)
    val noticeState = MutableStateFlow<SessionNotice?>(null)
    override val session: StateFlow<Session?> = sessionState
    override val notice: StateFlow<SessionNotice?> = noticeState

    var restoreCalls = 0
    var signOutCalls = 0
    var unauthorizedCalls = 0
    var client: MarinerApiClient? = null

    override fun authenticatedClient(): MarinerApiClient? = client

    override suspend fun restore() {
        restoreCalls += 1
    }

    override suspend fun signIn(serverAddress: String, username: String, password: String) {
        // Not used by discovery tests.
    }

    override suspend fun signOut() {
        signOutCalls += 1
        sessionState.value = null
    }

    override suspend fun handleUnauthorized() {
        unauthorizedCalls += 1
        sessionState.value = null
        noticeState.value = SessionNotice.SessionExpired
    }

    override suspend fun applyProfile(profile: UserProfile, expectedProfileId: String): Boolean =
        false
}

internal suspend fun <T> StateFlow<T>.awaitState(predicate: (T) -> Boolean): T =
    withContext(Dispatchers.Default) {
        withTimeout(5_000) {
            first(predicate)
        }
    }

internal fun testSession(
    serverUrl: String = "https://media.example.com",
    userId: String = "user-1",
    username: String = "alex",
    displayName: String? = "Alex"
): Session = Session(
    serverUrl = serverUrl,
    sessionToken = "session-token",
    deviceToken = "device-token",
    userId = userId,
    username = username,
    displayName = displayName
)

internal fun sampleMediaEntry(
    id: String = "movie-1",
    title: String = "Arrival",
    year: Int? = 2016,
    posterUrl: String? = "https://media.example.com/poster.jpg"
): LibraryEntry = LibraryEntry(
    kind = "movie",
    item = MediaItem(id = id, title = title, year = year, posterUrl = posterUrl)
)

internal fun sampleShowEntry(
    id: String = "show-1",
    title: String = "The Show",
    episodeCount: Int = 8
): LibraryEntry = LibraryEntry(
    kind = "tv",
    show = Show(
        id = id,
        title = title,
        year = 2020,
        posterUrl = "https://media.example.com/show.jpg"
    ),
    episodeCount = episodeCount
)

internal fun sampleItemDetail(id: String = "item-1"): ItemDetail = ItemDetail(
    id = id,
    libraryId = "lib-1",
    title = "Arrival",
    year = 2016,
    runtime = 116,
    overview = "A linguist meets visitors.",
    posterUrl = "https://media.example.com/poster.jpg",
    releaseDate = "2016-11-11",
    voteAverage = 7.6,
    voteCount = 1200,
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
    companies = listOf(Company(id = "co1", name = "Paramount")),
    trailers = listOf(
        Trailer(
            name = "Official Trailer",
            url = "https://example.com/trailer",
            site = "YouTube",
            kind = "Trailer",
            isOfficial = true
        )
    )
)

internal fun sampleShowDetail(id: String = "show-1"): ShowDetail = ShowDetail(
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
        Season(
            id = "season-2",
            showId = id,
            seasonNumber = 2,
            name = "Second Season",
            year = 2022
        ),
        Season(
            id = "season-1",
            showId = id,
            seasonNumber = 1,
            name = null,
            year = 2019
        )
    ),
    cast = listOf(
        CastMember(id = "c1", personId = "p1", name = "Lead Actor", characterName = "Role")
    ),
    crew = listOf(
        CrewMember(id = "cr1", personId = "p2", name = "Show Runner", job = "Creator")
    ),
    trailers = listOf(Trailer(name = "Season Trailer", site = "YouTube", kind = "Trailer")),
    companies = listOf(Company(id = "co1", name = "Studio")),
    genres = listOf(Genre(id = "g1", key = "drama", name = "Drama"))
)

internal fun sampleSeasonDetail(id: String = "season-1"): SeasonDetail = SeasonDetail(
    season = Season(
        id = id,
        showId = "show-1",
        seasonNumber = 1,
        name = "First Season",
        overview = "The beginning.",
        year = 2020
    ),
    show = ShowReference(id = "show-1", title = "The Show"),
    cast = listOf(
        CastMember(id = "c1", personId = "p1", name = "Lead Actor", characterName = "Role")
    ),
    crew = listOf(CrewMember(id = "cr1", personId = "p2", name = "Producer", job = "Producer")),
    trailers = listOf(Trailer(name = "Season Trailer")),
    genres = listOf(Genre(id = "g1", key = "drama", name = "Drama"))
)

internal fun sampleEpisode(id: String, number: Int, title: String? = "Episode $number"): MediaItem =
    MediaItem(
        id = id,
        title = title,
        year = 2020,
        overview = "Overview for $id",
        episodeNumber = number,
        seasonNumber = 1
    )

internal fun samplePerson(id: String = "person-1", name: String = "Jane Doe"): Person = Person(
    id = id,
    name = name,
    creditCount = 4
)

internal class DiscoveryTestFixturesTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `fake discovery gateway records requests and delegates to handlers`() = runTest {
        val gateway = FakeDiscoveryGateway()
        gateway.browseHandler = { PaginatedLibraryEntries(total = 1) }
        gateway.itemHandler = { sampleItemDetail(it) }
        gateway.searchHandler = { query, _, _, _ -> SearchResponse(total = 2, suggestion = query) }

        val page = gateway.browse(
            BrowseRequest(
                scope = blue.mariner.mariner.core.api.BrowseScope(kind = "library", id = "lib-1")
            )
        )
        val item = gateway.item("item-9")
        val search = gateway.search("arrival")

        assertEquals(1, page.total)
        assertEquals("item-9", item.id)
        assertEquals("arrival", search.suggestion)
        assertEquals(1, gateway.browseRequests.size)
        assertEquals(listOf("item-9"), gateway.itemRequests)
        assertEquals(1, gateway.searchRequests.size)
    }

    @Test
    fun `fake session gateway clears session and exposes expiry on unauthorized`() = runTest {
        val gateway = FakeSessionGateway()
        assertEquals("Alex", gateway.session.value?.effectiveDisplayName)

        gateway.handleUnauthorized()

        assertEquals(1, gateway.unauthorizedCalls)
        assertNull(gateway.session.value)
        assertEquals(SessionNotice.SessionExpired, gateway.notice.value)
    }
}
