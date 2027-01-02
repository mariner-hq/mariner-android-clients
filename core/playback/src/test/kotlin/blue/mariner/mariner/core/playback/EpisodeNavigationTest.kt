package blue.mariner.mariner.core.playback

import blue.mariner.mariner.core.api.ItemDetail
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.MediaItem
import blue.mariner.mariner.core.api.PaginatedMediaItems
import blue.mariner.mariner.core.api.PlaybackSnapshotItem
import blue.mariner.mariner.core.api.PlaybackSnapshotsResponse
import blue.mariner.mariner.core.api.PlaybackStateResponse
import blue.mariner.mariner.core.api.PlaybackSyncResponse
import blue.mariner.mariner.core.api.Season
import blue.mariner.mariner.core.api.SeasonDetail
import blue.mariner.mariner.core.api.ShowDetail
import blue.mariner.mariner.core.api.ShowMetadata
import blue.mariner.mariner.core.api.ShowReference
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EpisodeNavigationTest {
    private val current = ItemDetail("now", "lib", seasonId = "one", episodeNumber = 2)
    private val one = Season("one", "show", 1)
    private val two = Season("two", "show", 2)
    private val before = MediaItem("before", "First", episodeNumber = 1)
    private val now = MediaItem("now", "Current", episodeNumber = 2)
    private val after = MediaItem("after", "Third", episodeNumber = 3)
    private var owned = true
    private var expired = 0
    private var previousCalls = 0
    private var nextCalls = 0
    private val pages = mutableListOf<Pair<String, Int>>()
    private val batches = mutableListOf<List<String>>()
    private var item: suspend () -> ItemDetail = { current }
    private var next: suspend () -> ItemDetail? = { current.copy(id = "after") }
    private var previous: suspend () -> ItemDetail? = { current.copy(id = "before") }
    private var page: suspend (String, Int) -> PaginatedMediaItems = { _, _ ->
        PaginatedMediaItems(listOf(before, now, after), 3)
    }
    private var snapshots: suspend (List<String>) -> PlaybackSnapshotsResponse = {
        error("Unexpected history")
    }
    private val gateway = object : EpisodeNavigationGateway {
        override val viewerId = "viewer"
        override suspend fun item(id: String) = item()
        override suspend fun nextUp(id: String): ItemDetail? {
            nextCalls++
            return next()
        }

        override suspend fun previousEpisode(id: String): ItemDetail? {
            previousCalls++
            return previous()
        }

        override suspend fun season(id: String) = SeasonDetail(one, ShowReference("show", "Show"))

        override suspend fun show(id: String) = ShowDetail(
            ShowMetadata("show", "lib", "Show"),
            listOf(two, one, two, two.copy(id = "other", showId = "different"))
        )

        override suspend fun seasonItems(id: String, offset: Int, limit: Int): PaginatedMediaItems {
            assertEquals(50, limit)
            pages += id to offset
            return page(id, offset)
        }

        override suspend fun playbackSnapshots(ids: List<String>): PlaybackSnapshotsResponse {
            batches += ids
            return snapshots(ids)
        }
    }

    private fun TestScope.player() =
        EpisodeNavigation(backgroundScope, gateway, "now", { owned }, { expired++ })

    private fun TestScope.openDrawer() = player().also {
        runCurrent()
        it.open()
        runCurrent()
    }

    @Test
    fun gatewayRequestsPresentablePagesAndRejectsMalformedHistoryIdsLocally() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .addHeader("Content-Type", "application/json")
                    .body("""{"items":[],"total":50,"offset":50,"limit":50}""")
                    .build()
            )
            server.start()
            val client = MarinerApiClient(server.url("/").toString())
            val api = ApiEpisodeNavigationGateway(client, "viewer")
            api.seasonItems("season", 50, 50)
            val request = server.takeRequest()
            assertEquals("true", request.url.queryParameter("presentable_only"))
            assertEquals("50", request.url.queryParameter("offset"))
            assertEquals("50", request.url.queryParameter("limit"))
            val result = runCatching { api.playbackSnapshots(listOf("bad")) }
            assertTrue(result.exceptionOrNull() is MarinerError.Decoding)
            assertEquals(1, server.requestCount)
        }
    }

    @Test
    fun finishAndManualNextShareOneRequestIncludingCancelledWaiters() = runTest {
        val answer = CompletableDeferred<ItemDetail>()
        next = { answer.await() }
        val nav = player()
        val timer = async { nav.awaitNext("now") }
        runCurrent()
        assertEquals(EpisodeAction.Loading, nav.state.value.next)
        assertNull(nav.next())
        timer.cancel()
        val candidate = current.copy(id = "after", posterUrl = "poster")
        answer.complete(candidate)
        runCurrent()
        assertEquals(candidate, nav.awaitNext("now"))
        assertNull(nav.awaitNext("different"))
        assertEquals(1, nextCalls)
        assertEquals("after", nav.next())
        assertNull(nav.next())
        assertNull(nav.previous())
        assertTrue(pages.isEmpty())
    }

    @Test
    fun earlyEndSharesLegacyCandidateEvenWhenItemLookupFinishesLater() = runTest {
        val lookup = CompletableDeferred<ItemDetail>()
        item = { lookup.await() }
        val legacy = current.copy(id = "legacy", seasonId = null)
        next = { legacy }
        val nav = player()
        assertEquals(legacy, nav.awaitNext("now"))
        lookup.complete(current)
        runCurrent()
        assertEquals(EpisodeAction.Ready, nav.state.value.next)
        assertEquals(1, nextCalls)
    }

    @Test
    fun explicitForwardRetryReplacesTheFailureForFinish() = runTest {
        next = { throw MarinerError.Server(503) }
        val nav = player()
        runCurrent()
        val result = runCatching { nav.awaitNext("now") }
        assertEquals(MarinerError.Server(503), result.exceptionOrNull())
        assertEquals(1, nextCalls)
        next = { current.copy(id = "later") }
        repeat(2) { assertNull(nav.next()) }
        runCurrent()
        assertEquals("later", nav.awaitNext("now")?.id)
        assertEquals(2, nextCalls)
    }

    @Test
    fun lookupFailureRequiresRetryAndMovieHasNoControls() = runTest {
        item = { throw MarinerError.Server(503) }
        val nav = player()
        runCurrent()
        assertTrue(nav.state.value.lookupFailed)
        item = { current.copy(seasonId = null) }
        nav.retryLookup()
        runCurrent()
        nav.open()
        assertFalse(nav.state.value.episode)
        assertFalse(nav.state.value.open)
        assertEquals(0, nextCalls + previousCalls)
    }

    @Test
    fun missingSelfMusicAndRestrictedOrUnsupportedNeighboursNeverNavigate() = runTest {
        for (invalid in listOf(
            current,
            current.copy(id = "bad", missingSince = 1),
            current.copy(id = "bad", albumId = "album"),
            null
        )) {
            next = { invalid }
            previous = { throw MarinerError.Server(if (invalid == null) 403 else 404) }
            val nav = player()
            runCurrent()
            assertEquals(EpisodeAction.Unavailable, nav.state.value.previous)
            assertEquals(EpisodeAction.Unavailable, nav.state.value.next)
            assertNull(nav.awaitNext("now"))
            assertNull(nav.previous())
            nav.dispose()
        }
    }

    @Test
    fun failedNeighboursRetryIndependentlyAndOnlyOnExplicitIntent() = runTest {
        next = { throw MarinerError.Server(500) }
        previous = { throw MarinerError.Server(503) }
        val nav = player()
        runCurrent()
        assertEquals(EpisodeAction.Retry, nav.state.value.previous)
        assertEquals(EpisodeAction.Retry, nav.state.value.next)
        previous = { current.copy(id = "first") }
        repeat(2) { assertNull(nav.previous()) }
        runCurrent()
        assertEquals(1, nextCalls)
        assertEquals(2, previousCalls)
        assertEquals("first", nav.previous())
    }

    @Test
    fun locatesCurrentThroughRawPagesThenWaitsForExplicitAppendAndRetry() = runTest {
        page = { _, offset ->
            when (offset) {
                0 -> PaginatedMediaItems(
                    listOf(
                        before,
                        before.copy(id = "bad", missingSince = 1),
                        before.copy(id = "music", albumId = "album"),
                        before.copy(id = "blank", title = " ")
                    ),
                    7
                )
                4 -> PaginatedMediaItems(listOf(before, now), 7, 4)
                else -> throw MarinerError.Server(503)
            }
        }
        val nav = openDrawer()
        assertEquals(listOf(one, two), nav.state.value.seasons)
        assertEquals(listOf(before, now), nav.state.value.episodes)
        assertEquals(listOf("one" to 0, "one" to 4), pages)
        repeat(2) { nav.loadMore() }
        runCurrent()
        assertTrue(nav.state.value.failed)
        nav.loadMore()
        runCurrent()
        assertEquals(3, pages.size)
        page = { _, _ -> PaginatedMediaItems(listOf(after), 7, 6) }
        nav.retry()
        runCurrent()
        assertFalse(nav.state.value.hasMore)
        assertEquals(listOf(0, 4, 6, 6), pages.map { it.second })
        assertNull(nav.select("bad"))
        assertEquals("after", nav.select("after"))
        assertNull(nav.select("after"))
    }

    @Test
    fun staleSeasonPageCannotReplaceNewSeasonOrExpireSession() = runTest {
        val release = CompletableDeferred<Unit>()
        page = { id, _ ->
            if (id == "one") {
                withContext(NonCancellable) { release.await() }
                throw MarinerError.Unauthorized()
            }
            PaginatedMediaItems(listOf(after), 1)
        }
        val nav = openDrawer()
        nav.selectSeason("other")
        nav.selectSeason("two")
        release.complete(Unit)
        runCurrent()
        assertEquals(0, expired)
        assertEquals("two", nav.state.value.seasonId)
        assertEquals(listOf(after), nav.state.value.episodes)
        assertFalse(nav.state.value.loading)
    }

    @Test
    fun currentClosesAndMalformedPageStopsInsteadOfSpinning() = runTest {
        val nav = openDrawer()
        assertNull(nav.select("now"))
        assertFalse(nav.state.value.open)
        page = { _, _ -> PaginatedMediaItems(emptyList(), 3) }
        nav.open()
        runCurrent()
        assertTrue(nav.state.value.failed)
        assertEquals(2, pages.size)
        assertEquals("before", nav.previous())
    }

    @Test
    fun expiredSessionClearsStateOnceAndStaleErrorsAreIgnored() = runTest {
        val release = CompletableDeferred<Unit>()
        next = {
            release.await()
            throw MarinerError.Unauthorized()
        }
        val old = player()
        runCurrent()
        owned = false
        release.complete(Unit)
        runCurrent()
        assertNull(old.previous())
        assertEquals(0, expired)
        old.dispose()
        owned = true
        val fresh = player()
        runCurrent()
        assertEquals(1, expired)
        assertEquals(EpisodeNavigationState(), fresh.state.value)
    }

    @Test
    fun visibleRowsShareOneBatchAndUnavailableDiffersFromAbsentHistory() = runTest {
        val saved = PlaybackStateResponse("before", 90.0, 100.0, true, 1)
        val snapshot = PlaybackSyncResponse(1, "viewer", 2, saved, "current", true)
        snapshots = {
            PlaybackSnapshotsResponse(
                1,
                listOf(
                    PlaybackSnapshotItem("before", snapshot),
                    PlaybackSnapshotItem("now", snapshot.copy(state = null)),
                    PlaybackSnapshotItem("after", null)
                )
            )
        }
        val nav = openDrawer()
        assertTrue(batches.isEmpty())
        repeat(2) { nav.state.value.episodes.forEach { nav.loadProgress(it.id) } }
        runCurrent()
        assertEquals(listOf(listOf("before", "now", "after")), batches)
        assertEquals(mapOf("before" to saved), nav.state.value.progress)
        assertEquals(listOf(before, now), nav.state.value.episodes)
        assertNull(nav.select("after"))
    }

    @Test
    fun invalidProgressRetriesAsOnePageAndLegacyServerStopsFurtherRequests() = runTest {
        val wrong = PlaybackSyncResponse(1, "other", 2, null, "current", true)
        snapshots = { ids ->
            PlaybackSnapshotsResponse(1, ids.map { PlaybackSnapshotItem(it, wrong) })
        }
        val nav = openDrawer()
        nav.loadProgress("now")
        runCurrent()
        assertEquals(setOf("before", "now", "after"), nav.state.value.progressFailed)
        assertTrue(nav.state.value.progress.isEmpty())
        snapshots = { throw MarinerError.Server(404) }
        nav.loadProgress("before")
        nav.retryProgress("after")
        nav.retryProgress("before")
        runCurrent()
        assertTrue(nav.state.value.progressFailed.isEmpty())
        nav.selectSeason("two")
        runCurrent()
        nav.loadProgress("after")
        runCurrent()
        assertEquals(2, batches.size)
        assertEquals(3, nav.state.value.episodes.size)
    }
}
