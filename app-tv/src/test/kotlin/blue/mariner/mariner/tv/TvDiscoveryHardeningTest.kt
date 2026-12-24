package blue.mariner.mariner.tv

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.MediaItem
import blue.mariner.mariner.core.api.PaginatedMediaItems
import blue.mariner.mariner.core.api.Season
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.tv.browse.TvBrowseViewModel
import blue.mariner.mariner.tv.browse.TvEntriesState
import blue.mariner.mariner.tv.browse.TvLibrariesState
import blue.mariner.mariner.tv.discovery.TvDiscoveryMapper
import blue.mariner.mariner.tv.discovery.TvItemDetailState
import blue.mariner.mariner.tv.discovery.TvItemDetailViewModel
import blue.mariner.mariner.tv.discovery.TvSeasonDetailState
import blue.mariner.mariner.tv.discovery.TvSeasonDetailViewModel
import blue.mariner.mariner.tv.discovery.TvShowDetailState
import blue.mariner.mariner.tv.discovery.TvShowDetailViewModel
import blue.mariner.mariner.tv.error.TvErrorMessages
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TvDiscoveryHardeningTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun mapper(): TvDiscoveryMapper = TvDiscoveryMapper(context)

    private fun itemVm(
        gateway: FakeTvGateway,
        sessionGateway: FakeTvSessionGateway = FakeTvSessionGateway()
    ): TvItemDetailViewModel = TvItemDetailViewModel(
        gateway = gateway,
        sessionGateway = sessionGateway,
        mapper = mapper(),
        errorMessages = TvErrorMessages(context)
    )

    private fun showVm(
        gateway: FakeTvGateway,
        sessionGateway: FakeTvSessionGateway = FakeTvSessionGateway()
    ): TvShowDetailViewModel = TvShowDetailViewModel(
        gateway = gateway,
        sessionGateway = sessionGateway,
        mapper = mapper(),
        errorMessages = TvErrorMessages(context)
    )

    private fun seasonVm(
        gateway: FakeTvGateway,
        sessionGateway: FakeTvSessionGateway = FakeTvSessionGateway()
    ): TvSeasonDetailViewModel = TvSeasonDetailViewModel(
        gateway = gateway,
        sessionGateway = sessionGateway,
        mapper = mapper(),
        errorMessages = TvErrorMessages(context),
        context = context
    )

    @Test
    fun `item detail rejects blank unsafe mismatched and unexpected failure safely`() = runTest {
        val expected = context.getString(R.string.tvErrors_requestFailed)
        val gateway = FakeTvGateway()
        val viewModel = itemVm(gateway)
        listOf("", "../", "%2e%2e").forEach { unsafe ->
            viewModel.load(unsafe)
            assertEquals(
                expected,
                (viewModel.uiState.value as TvItemDetailState.Error).message
            )
        }
        assertTrue(gateway.itemRequests.isEmpty())

        gateway.itemHandler = { requested -> sampleTvItemDetail(id = "different-$requested") }
        viewModel.load("item-1")
        val mismatch = viewModel.uiState.awaitTvState { it is TvItemDetailState.Error }
        assertEquals(expected, (mismatch as TvItemDetailState.Error).message)

        gateway.itemHandler = { throw IllegalStateException("raw server crash") }
        viewModel.load("item-2")
        val crash = viewModel.uiState.awaitTvState { it is TvItemDetailState.Error }
        val message = (crash as TvItemDetailState.Error).message
        assertEquals(expected, message)
        assertFalse(message.contains("raw server crash"))
    }

    @Test
    fun `show detail rejects mismatched show identity and filters unsafe seasons`() = runTest {
        val expected = context.getString(R.string.tvErrors_requestFailed)
        val gateway = FakeTvGateway()
        val viewModel = showVm(gateway)
        gateway.showHandler = { requested ->
            sampleTvShowDetail(id = "other-$requested")
        }
        viewModel.load("show-1")
        val mismatch = viewModel.uiState.awaitTvState { it is TvShowDetailState.Error }
        assertEquals(expected, (mismatch as TvShowDetailState.Error).message)

        val detail = sampleTvShowDetail(id = "show-1")
        val filtered = mapper().showDetail(
            detail.copy(
                seasons = listOf(
                    Season(id = "../bad", showId = "show-1", seasonNumber = 1),
                    Season(id = "season-ok", showId = "show-1", seasonNumber = 2),
                    Season(id = "season-wrong-show", showId = "show-2", seasonNumber = 3)
                )
            )
        )
        assertEquals(listOf("season-ok"), filtered.seasons.map { it.id })

        viewModel.load("../")
        val unsafe = viewModel.uiState.value as TvShowDetailState.Error
        assertEquals(expected, unsafe.message)
    }

    @Test
    fun `late expiry cleanup cannot replace newer account detail`() = runTest {
        val gateway = FakeTvGateway()
        val session = FakeTvSessionGateway()
        val release = CompletableDeferred<Unit>()
        session.unauthorizedHandler = { withContext(NonCancellable) { release.await() } }
        gateway.itemHandler = { throw MarinerError.Unauthorized() }
        val viewModel = itemVm(gateway, session)
        viewModel.load("expired")
        assertEquals(1, session.unauthorizedCalls)
        session.sessionState.value = testTvSession(userId = "other")
        gateway.itemHandler = { sampleTvItemDetail(it) }
        viewModel.load("current")
        viewModel.load("current")
        val current = viewModel.uiState.value as TvItemDetailState.Loaded
        assertEquals("current", current.detail.id)
        release.complete(Unit)
        testScheduler.advanceUntilIdle()
        assertEquals(current, viewModel.uiState.value)
        assertEquals(listOf("expired", "current"), gateway.itemRequests)
    }

    @Test
    fun `refresh cancels the pending episode page and allows paging the refreshed season`() =
        runTest {
            val gateway = FakeTvGateway()
            val viewModel = seasonVm(gateway)
            val cancelled = CompletableDeferred<Unit>()
            gateway.seasonItemsHandler = { _, offset, _ ->
                if (offset == 1 && !cancelled.isCompleted) {
                    try {
                        awaitCancellation()
                    } finally {
                        cancelled.complete(Unit)
                    }
                }
                PaginatedMediaItems(
                    items = listOf(sampleTvEpisode(id = "episode-$offset")),
                    total = 2,
                    offset = offset?.toLong() ?: 0L,
                    limit = 1
                )
            }
            viewModel.load("season-1")
            viewModel.loadMore()
            viewModel.loadMore()
            viewModel.retryEpisodes()
            assertTrue(cancelled.isCompleted)
            val refreshed = viewModel.uiState.value as TvSeasonDetailState.Loaded
            assertFalse(refreshed.isLoadingMore)
            viewModel.loadMore()
            val loaded = viewModel.uiState.value as TvSeasonDetailState.Loaded
            assertEquals(listOf("episode-0", "episode-1"), loaded.episodes.map { it.id })
            assertEquals(listOf(0, 1, 0, 1), gateway.seasonItemRequests.map { it.second })
        }

    @Test
    fun `season detail rejects mismatched identity and filters unsafe episode ids`() = runTest {
        val expected = context.getString(R.string.tvErrors_requestFailed)
        val gateway = FakeTvGateway()
        val viewModel = seasonVm(gateway)
        gateway.seasonHandler = { requested ->
            sampleTvSeasonDetail(id = "other-$requested")
        }
        viewModel.load("season-1")
        val mismatch = viewModel.uiState.awaitTvState { it is TvSeasonDetailState.Error }
        assertEquals(expected, (mismatch as TvSeasonDetailState.Error).message)

        gateway.seasonHandler = { sampleTvSeasonDetail(id = it) }
        gateway.seasonItemsHandler = { _, _, _ ->
            PaginatedMediaItems(
                items = listOf(
                    sampleTvEpisode(id = "../evil"),
                    sampleTvEpisode(id = "episode-ok")
                ),
                total = 2,
                offset = 0,
                limit = 24
            )
        }
        viewModel.load("season-1")
        val loaded = viewModel.uiState.awaitTvState {
            (it as? TvSeasonDetailState.Loaded)?.isLoadingEpisodes == false
        } as TvSeasonDetailState.Loaded
        assertEquals(listOf("episode-ok"), loaded.episodes.map { it.id })

        gateway.seasonItemsHandler = { _, _, _ ->
            throw IllegalStateException("raw episodes failure")
        }
        viewModel.load("season-2")
        val episodesFailed = viewModel.uiState.awaitTvState {
            (it as? TvSeasonDetailState.Loaded)?.isLoadingEpisodes == false &&
                (it as? TvSeasonDetailState.Loaded)?.episodesError != null
        } as TvSeasonDetailState.Loaded
        assertEquals(
            context.getString(R.string.tvDetail_episodesCouldNotLoad),
            episodesFailed.episodesError
        )
        assertFalse(episodesFailed.episodesError.orEmpty().contains("raw episodes"))
    }

    @Test
    fun `mappers filter unsafe entry show person and credit ids`() = runTest {
        val mapper = mapper()
        assertNull(mapper.libraryEntry(sampleTvMediaEntry(id = "../evil")))
        assertNull(mapper.libraryEntry(sampleTvMediaEntry(id = "%2e%2e")))
        assertNull(mapper.libraryEntry(sampleTvShowEntry(id = "../evil")))
        assertNull(mapper.mediaItemEntry(MediaItem(id = " ")))
        assertNull(
            mapper.person(
                blue.mariner.mariner.core.api.Person(id = "../person", name = "Unsafe")
            )
        )
        val item = sampleTvItemDetail(id = "item-1").copy(
            cast = listOf(
                blue.mariner.mariner.core.api.CastMember(
                    id = "../cast",
                    personId = "p1",
                    name = "Bad"
                ),
                blue.mariner.mariner.core.api.CastMember(
                    id = "cast-ok",
                    personId = "p2",
                    name = "Good"
                )
            )
        )
        assertEquals(listOf("Good"), mapper.itemDetail(item).cast.map { it.name })
    }

    @Test
    fun `browse filters unsafe library and entry ids`() = runTest {
        val gateway = FakeTvGateway()
        gateway.homeHandler = {
            sampleTvHome().copy(
                libraries = listOf(
                    sampleTvLibrary(id = "../bad"),
                    sampleTvLibrary(id = "lib-good", name = "Good")
                )
            )
        }
        gateway.browseHandler = {
            blue.mariner.mariner.core.api.PaginatedLibraryEntries(
                items = listOf(
                    sampleTvMediaEntry(id = "../bad"),
                    sampleTvMediaEntry(id = "movie-good")
                ),
                total = 2,
                offset = 0,
                limit = 24
            )
        }
        val viewModel = TvBrowseViewModel(
            gateway = gateway,
            sessionGateway = FakeTvSessionGateway(),
            discoveryMapper = mapper(),
            errorMessages = TvErrorMessages(context),
            context = context
        )
        viewModel.loadLibraries()
        val libraries = viewModel.uiState.awaitTvState {
            it.libraries is TvLibrariesState.Loaded
        }.libraries as TvLibrariesState.Loaded
        assertEquals(listOf("lib-good"), libraries.libraries.map { it.id })
        viewModel.openLibrary(libraries.libraries.single())
        val entries = viewModel.uiState.awaitTvState {
            it.entries is TvEntriesState.Loaded
        }.entries as TvEntriesState.Loaded
        assertEquals(listOf("movie-good"), entries.entries.map { it.id })
    }

    @Test
    fun `discovery unexpected runtime failure maps to localized message`() = runTest {
        val gateway = FakeTvGateway()
        gateway.homeHandler = { throw IllegalStateException("raw boom") }
        val homeViewModel = blue.mariner.mariner.tv.home.TvHomeViewModel(
            gateway = gateway,
            sessionGateway = FakeTvSessionGateway(),
            mapper = blue.mariner.mariner.tv.home.TvHomeMapper(context, mapper()),
            errorMessages = TvErrorMessages(context),
            context = context
        )
        val homeError = homeViewModel.uiState.awaitTvState {
            it.state is blue.mariner.mariner.tv.home.TvHomeState.Error
        }.state as blue.mariner.mariner.tv.home.TvHomeState.Error
        assertEquals(context.getString(R.string.tvErrors_requestFailed), homeError.message)
        assertFalse(homeError.message.contains("raw boom"))

        gateway.searchHandler = { _, _, _, _ -> throw IllegalStateException("raw search") }
        val searchViewModel = blue.mariner.mariner.tv.discovery.TvSearchViewModel(
            gateway = gateway,
            sessionGateway = FakeTvSessionGateway(),
            mapper = mapper(),
            errorMessages = TvErrorMessages(context),
            context = context
        )
        searchViewModel.onQueryChange("arrival")
        searchViewModel.submit()
        val searchError = searchViewModel.uiState.awaitTvState {
            it.result is blue.mariner.mariner.tv.discovery.TvSearchResultState.Error
        }.result as blue.mariner.mariner.tv.discovery.TvSearchResultState.Error
        assertEquals(context.getString(R.string.tvErrors_requestFailed), searchError.message)
        assertFalse(searchError.message.contains("raw search"))
        assertTrue(gateway.searchRequests.size == 1)
    }
}
