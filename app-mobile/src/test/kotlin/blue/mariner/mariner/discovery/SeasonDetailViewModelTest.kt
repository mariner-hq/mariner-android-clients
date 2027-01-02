package blue.mariner.mariner.discovery

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PaginatedMediaItems
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.navigation.DiscoveryDestination
import blue.mariner.mariner.navigation.DiscoveryNavigationViewModel
import java.io.IOException
import java.time.Duration
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowSystemClock

@RunWith(RobolectricTestRunner::class)
class SeasonDetailViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `stale episode pages survive a refresh failure and retry drops removed episodes`() =
        runTest {
            val discovery = FakeDiscoveryGateway()
            discovery.seasonHandler = { sampleSeasonDetail(it) }
            discovery.seasonItemsHandler = { _, offset, _ ->
                PaginatedMediaItems(items = listOf(sampleEpisode("old-$offset", 1)), total = 3)
            }
            val model = createViewModel(discovery)
            model.load("season")
            model.loadMore()
            ShadowSystemClock.advanceBy(Duration.ofSeconds(61))
            discovery.seasonItemsHandler = { _, offset, _ ->
                if (offset != 0) throw MarinerError.Server(500)
                PaginatedMediaItems(items = listOf(sampleEpisode("new", 1)), total = 3)
            }
            model.load("season")
            val failed = model.uiState.value.state as SeasonDetailState.Loaded
            assertEquals(listOf("old-0", "old-1"), failed.episodes.map { it.id })
            assertTrue(failed.refreshError != null)
            model.load("season")
            model.loadMore()
            assertEquals(4, discovery.seasonItemRequests.size)
            discovery.seasonItemsHandler = { _, _, _ ->
                PaginatedMediaItems(items = listOf(sampleEpisode("new", 1)), total = 1)
            }
            model.retryEpisodes()
            val fresh = model.uiState.value.state as SeasonDetailState.Loaded
            assertEquals("new", fresh.episodes.single().id)
            assertFalse(fresh.hasMore)
            assertNull(fresh.refreshError)
        }

    @Test
    fun `play next refreshes each played page once and preserves the raw pagination offset`() =
        runTest {
            val session = FakeSessionGateway()
            val navigation = DiscoveryNavigationViewModel(session, SavedStateHandle())
            val discovery = FakeDiscoveryGateway()
            var position = 0.0
            discovery.seasonHandler = { sampleSeasonDetail(it) }
            discovery.seasonItemsHandler = { _, offset, _ ->
                val episode = sampleEpisode("ep-$offset", requireNotNull(offset) + 1)
                    .copy(positionSeconds = position, durationSeconds = 100.0)
                PaginatedMediaItems(items = listOf(episode), total = 3)
            }
            val season = createViewModel(discovery, session)
            val destination = DiscoveryDestination.SeasonDetail("season-1")
            navigation.navigate(destination)
            fun enterSeason() {
                assertEquals(destination, navigation.uiState.value.current)
                season.load(destination.seasonId)
                season.refreshProgress(navigation.takePlayedEpisodes(navigation.uiState.value))
            }
            enterSeason()
            season.loadMore()
            navigation.navigate(DiscoveryDestination.ItemDetail("ep-1"))
            navigation.back()
            enterSeason()
            assertEquals(2, discovery.seasonItemRequests.size)
            navigation.navigate(DiscoveryDestination.ItemDetail("ep-0"))
            navigation.navigate(DiscoveryDestination.Playback("ep-0", "Episode 1"))
            navigation.replaceCurrent(DiscoveryDestination.Playback("ep-1", "Episode 2"))
            position = 25.0
            assertTrue(navigation.back())
            assertTrue(navigation.back())
            enterSeason()
            enterSeason()
            val state = season.uiState.value.state as SeasonDetailState.Loaded
            assertEquals(listOf(0.25f, 0.25f), state.episodes.map { it.watchProgress })
            assertEquals(2, state.nextOffset)
            assertTrue(state.hasMore)
            position = 0.0
            season.refreshProgress(setOf("ep-1"))
            val replayed = season.uiState.value.state as SeasonDetailState.Loaded
            assertEquals(listOf(0.25f, null), replayed.episodes.map { it.watchProgress })
            season.loadMore()
            assertEquals(listOf(0, 1, 0, 1, 1, 2), discovery.seasonItemRequests.map { it.second })
            assertEquals(listOf("season-1"), discovery.seasonRequests)
        }

    @Test
    fun `episode progress uses only positive finite timing from the existing page`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.seasonHandler = { sampleSeasonDetail(it) }
        val episodes = listOf(
            sampleEpisode("a", 1).copy(positionSeconds = 15.0, durationSeconds = 60.0),
            sampleEpisode("b", 2).copy(positionSeconds = 75.0, durationSeconds = 60.0),
            sampleEpisode("c", 3).copy(positionSeconds = 0.0, durationSeconds = 60.0),
            sampleEpisode("d", 4).copy(positionSeconds = Double.NaN, durationSeconds = 60.0),
            sampleEpisode("e", 5).copy(positionSeconds = 15.0, durationSeconds = 0.0),
            sampleEpisode("f", 6).copy(positionSeconds = 15.0, durationSeconds = null)
        )
        discovery.seasonItemsHandler = { _, _, _ ->
            PaginatedMediaItems(items = episodes, total = episodes.size.toLong())
        }
        val viewModel = createViewModel(discovery)
        viewModel.load("season-1")
        val loaded = viewModel.uiState.awaitState { it.state is SeasonDetailState.Loaded }
        val rows = (loaded.state as SeasonDetailState.Loaded).episodes
        assertEquals(listOf(0.25f, 1f, null, null, null, null), rows.map { it.watchProgress })
        assertEquals(Triple("season-1", 0, 24), discovery.seasonItemRequests.single())
    }

    @Test
    fun `loads season detail and first episode page`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.seasonHandler = { sampleSeasonDetail(it) }
        discovery.seasonItemsHandler = { _, _, _ ->
            PaginatedMediaItems(
                items = listOf(sampleEpisode("ep-1", 1), sampleEpisode("ep-2", 2)),
                total = 3,
                offset = 0,
                limit = 24
            )
        }
        val viewModel = createViewModel(discovery)

        viewModel.load("season-1")

        val loaded = viewModel.uiState.awaitState { it.state is SeasonDetailState.Loaded }
        val content = loaded.state as SeasonDetailState.Loaded
        assertEquals("First Season", content.detail.title)
        assertEquals("The beginning.", content.detail.overview)
        val metadata = content.detail.metadata.associate { it.label to it.value }
        assertEquals("The Show", metadata[context.getString(R.string.detail_show)])
        assertEquals("1", metadata[context.getString(R.string.detail_season)])
        assertEquals("2020", metadata[context.getString(R.string.detail_year)])
        assertEquals(listOf("Episode 1", "Episode 2"), content.episodes.map { it.title })
        assertEquals(listOf(1L, 2L), content.episodes.map { it.episodeNumber })
        assertEquals(3L, content.total)
        assertEquals(2, content.nextOffset)
        assertTrue(content.hasMore)
        assertEquals(listOf("season-1"), discovery.seasonRequests)
        assertEquals(Triple("season-1", 0, 24), discovery.seasonItemRequests.single())
    }

    @Test
    fun `load more appends episodes until total and then stops`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.seasonHandler = { sampleSeasonDetail(it) }
        discovery.seasonItemsHandler = { _, offset, _ ->
            when (offset) {
                0 -> PaginatedMediaItems(
                    items = listOf(sampleEpisode("ep-1", 1), sampleEpisode("ep-2", 2)),
                    total = 3
                )
                2 -> PaginatedMediaItems(items = listOf(sampleEpisode("ep-3", 3)), total = 3)
                else -> error("Unexpected offset $offset")
            }
        }
        val viewModel = createViewModel(discovery)
        viewModel.load("season-1")
        viewModel.uiState.awaitState { it.state is SeasonDetailState.Loaded }

        viewModel.loadMore()

        val loaded = viewModel.uiState.awaitState {
            val state = it.state as? SeasonDetailState.Loaded
            state != null && state.episodes.size == 3 && !state.isLoadingMore
        }.state as SeasonDetailState.Loaded
        assertEquals(listOf("ep-1", "ep-2", "ep-3"), loaded.episodes.map { it.id })
        assertFalse(loaded.hasMore)
        assertEquals(listOf(0, 2), discovery.seasonItemRequests.map { it.second })

        viewModel.loadMore()
        assertEquals(2, discovery.seasonItemRequests.size)
        assertFalse((viewModel.uiState.value.state as SeasonDetailState.Loaded).hasMore)
    }

    @Test
    fun `load more failure keeps episodes and retries with inline error`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.seasonHandler = { sampleSeasonDetail(it) }
        var calls = 0
        discovery.seasonItemsHandler = { _, offset, _ ->
            if (offset == 0) {
                PaginatedMediaItems(
                    items = listOf(sampleEpisode("ep-1", 1), sampleEpisode("ep-2", 2)),
                    total = 3
                )
            } else {
                calls += 1
                if (calls == 1) throw MarinerError.Network(IOException("offline"))
                PaginatedMediaItems(items = listOf(sampleEpisode("ep-3", 3)), total = 3)
            }
        }
        val viewModel = createViewModel(discovery)
        viewModel.load("season-1")
        viewModel.uiState.awaitState { it.state is SeasonDetailState.Loaded }

        viewModel.loadMore()
        val failed = viewModel.uiState.awaitState {
            val state = it.state as? SeasonDetailState.Loaded
            state != null && state.loadMoreError != null
        }.state as SeasonDetailState.Loaded
        assertEquals(2, failed.episodes.size)
        assertFalse(failed.isLoadingMore)
        assertNull(failed.episodesError)
        assertEquals(
            context.getString(R.string.detail_episodesLoadMoreFailed),
            failed.loadMoreError
        )

        viewModel.loadMore()
        val recovered = viewModel.uiState.awaitState {
            val state = it.state as? SeasonDetailState.Loaded
            state != null && state.episodes.size == 3 && state.loadMoreError == null
        }.state as SeasonDetailState.Loaded
        assertEquals(3, recovered.episodes.size)
        assertFalse(recovered.hasMore)
    }

    @Test
    fun `failure loading season or episodes maps localized error and retry reloads`() = runTest {
        val discovery = FakeDiscoveryGateway()
        var calls = 0
        discovery.seasonHandler = {
            calls += 1
            if (calls == 1) throw MarinerError.Server(500, "raw prose")
            sampleSeasonDetail(it)
        }
        discovery.seasonItemsHandler = { _, _, _ ->
            PaginatedMediaItems(items = listOf(sampleEpisode("ep-1", 1)), total = 1)
        }
        val viewModel = createViewModel(discovery)

        viewModel.load("season-1")
        val failed = viewModel.uiState.awaitState { it.state is SeasonDetailState.Error }
        val message = (failed.state as SeasonDetailState.Error).message
        assertEquals(context.getString(R.string.errors_requestFailed), message)
        assertFalse(message.contains("raw prose"))

        viewModel.retry()
        val loaded = viewModel.uiState.awaitState { it.state is SeasonDetailState.Loaded }
        assertEquals(1, (loaded.state as SeasonDetailState.Loaded).episodes.size)
        assertEquals(2, calls)
    }

    @Test
    fun `unauthorized during episode paging clears season content and delegates`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.seasonHandler = { sampleSeasonDetail(it) }
        discovery.seasonItemsHandler = { _, offset, _ ->
            if (offset == 0) {
                PaginatedMediaItems(items = listOf(sampleEpisode("ep-1", 1)), total = 2)
            } else {
                throw MarinerError.Unauthorized()
            }
        }
        val session = FakeSessionGateway()
        val viewModel = createViewModel(discovery, session)
        viewModel.load("season-1")
        viewModel.uiState.awaitState { it.state is SeasonDetailState.Loaded }

        viewModel.loadMore()

        val cleared = viewModel.uiState.awaitState { it.state is SeasonDetailState.Loading }
        assertEquals(1, session.unauthorizedCalls)
        assertEquals(null, session.session.value)
        assertTrue(cleared.state is SeasonDetailState.Loading)
    }

    @Test
    fun `stale episode page is ignored after another season loads`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.seasonHandler = { sampleSeasonDetail(it) }
        val pagingStarted = CompletableDeferred<Unit>()
        val releasePaging = CompletableDeferred<Unit>()
        discovery.seasonItemsHandler = { id, offset, _ ->
            if (id == "season-old" && offset == 0) {
                PaginatedMediaItems(items = listOf(sampleEpisode("old-1", 1)), total = 2)
            } else if (id == "season-old") {
                pagingStarted.complete(Unit)
                releasePaging.await()
                PaginatedMediaItems(items = listOf(sampleEpisode("old-2", 2)), total = 2)
            } else {
                PaginatedMediaItems(items = listOf(sampleEpisode("new-1", 1)), total = 1)
            }
        }
        val viewModel = createViewModel(discovery)
        viewModel.load("season-old")
        viewModel.uiState.awaitState { it.state is SeasonDetailState.Loaded }

        viewModel.loadMore()
        pagingStarted.await()
        viewModel.load("season-new")
        viewModel.uiState.awaitState {
            val state = it.state as? SeasonDetailState.Loaded
            state != null && state.episodes.singleOrNull()?.id == "new-1"
        }
        releasePaging.complete(Unit)

        val content = viewModel.uiState.value.state as SeasonDetailState.Loaded
        assertEquals(listOf("new-1"), content.episodes.map { it.id })
    }

    @Test
    fun `season detail stays loaded when episode page fails and retryEpisodes recovers`() =
        runTest {
            val discovery = FakeDiscoveryGateway()
            discovery.seasonHandler = { sampleSeasonDetail(it) }
            val retryStarted = CompletableDeferred<Unit>()
            val releaseRetry = CompletableDeferred<Unit>()
            var itemsCalls = 0
            discovery.seasonItemsHandler = { _, _, _ ->
                itemsCalls += 1
                when (itemsCalls) {
                    1 -> throw MarinerError.Server(500, "raw page error")
                    2 -> {
                        retryStarted.complete(Unit)
                        releaseRetry.await()
                        PaginatedMediaItems(
                            items = listOf(sampleEpisode("ep-1", 1)),
                            total = 1,
                            offset = 0,
                            limit = 24
                        )
                    }
                    else -> error("Unexpected episode request")
                }
            }
            val viewModel = createViewModel(discovery)

            viewModel.load("season-1")
            val failed = viewModel.uiState.awaitState { it.state is SeasonDetailState.Loaded }
            val failedContent = failed.state as SeasonDetailState.Loaded
            assertEquals("First Season", failedContent.detail.title)
            assertTrue(failedContent.episodes.isEmpty())
            assertEquals(
                context.getString(R.string.detail_episodesCouldNotLoad),
                failedContent.episodesError
            )
            assertNull(failedContent.loadMoreError)
            assertEquals(1, discovery.seasonItemRequests.size)

            viewModel.loadMore()
            assertEquals(1, discovery.seasonItemRequests.size)

            viewModel.retryEpisodes()
            retryStarted.await()
            val loading = viewModel.uiState.value.state as SeasonDetailState.Loaded
            assertTrue(loading.isLoadingEpisodes)
            assertEquals("First Season", loading.detail.title)
            releaseRetry.complete(Unit)

            val loaded = viewModel.uiState.awaitState {
                val state = it.state as? SeasonDetailState.Loaded
                state != null && !state.isLoadingEpisodes && state.episodes.size == 1
            }.state as SeasonDetailState.Loaded
            assertEquals("First Season", loaded.detail.title)
            assertNull(loaded.episodesError)
            assertEquals(2, itemsCalls)
        }

    @Test
    fun `overlapping duplicate episode pages are deduplicated and empty page ends paging`() =
        runTest {
            val discovery = FakeDiscoveryGateway()
            discovery.seasonHandler = { sampleSeasonDetail(it) }
            discovery.seasonItemsHandler = { _, offset, _ ->
                when (offset) {
                    0 -> PaginatedMediaItems(
                        items = listOf(
                            sampleEpisode("ep-1", 1),
                            sampleEpisode("ep-1", 1),
                            sampleEpisode("ep-2", 2)
                        ),
                        total = 6,
                        offset = 0,
                        limit = 24
                    )
                    3 -> PaginatedMediaItems(
                        items = listOf(
                            sampleEpisode("ep-2", 2),
                            sampleEpisode("ep-3", 3)
                        ),
                        total = 6,
                        offset = 3,
                        limit = 24
                    )
                    5 -> PaginatedMediaItems(
                        items = emptyList(),
                        total = 6,
                        offset = 5,
                        limit = 24
                    )
                    else -> error("Unexpected offset $offset")
                }
            }
            val viewModel = createViewModel(discovery)
            viewModel.load("season-1")
            val first = viewModel.uiState.awaitState { it.state is SeasonDetailState.Loaded }
                .state as SeasonDetailState.Loaded
            assertEquals(listOf("ep-1", "ep-2"), first.episodes.map { it.id })
            assertEquals(3, first.nextOffset)
            assertTrue(first.hasMore)

            viewModel.loadMore()
            val second = viewModel.uiState.awaitState {
                val state = it.state as? SeasonDetailState.Loaded
                state != null && state.episodes.size == 3 && !state.isLoadingMore
            }.state as SeasonDetailState.Loaded
            assertEquals(listOf("ep-1", "ep-2", "ep-3"), second.episodes.map { it.id })
            assertEquals(5, second.nextOffset)
            assertTrue(second.hasMore)

            viewModel.loadMore()
            val ended = viewModel.uiState.awaitState {
                val state = it.state as? SeasonDetailState.Loaded
                state != null && !state.isLoadingMore && !state.hasMore
            }.state as SeasonDetailState.Loaded
            assertEquals(listOf("ep-1", "ep-2", "ep-3"), ended.episodes.map { it.id })
            assertEquals(listOf(0, 3, 5), discovery.seasonItemRequests.map { it.second })

            viewModel.loadMore()
            assertEquals(3, discovery.seasonItemRequests.size)
        }

    @Test
    fun `account switch clears loaded season detail and episodes`() = runTest {
        val discovery = FakeDiscoveryGateway()
        discovery.seasonHandler = { sampleSeasonDetail(it) }
        discovery.seasonItemsHandler = { _, _, _ ->
            PaginatedMediaItems(items = listOf(sampleEpisode("ep-1", 1)), total = 1)
        }
        val session = FakeSessionGateway()
        val viewModel = createViewModel(discovery, session)
        viewModel.load("season-1")
        viewModel.uiState.awaitState { it.state is SeasonDetailState.Loaded }

        session.sessionState.value = testSession(userId = "user-2", username = "other")

        val cleared = viewModel.uiState.awaitState { it.state is SeasonDetailState.Loading }
        assertTrue(cleared.state is SeasonDetailState.Loading)
    }

    private fun createViewModel(
        discovery: FakeDiscoveryGateway,
        session: FakeSessionGateway = FakeSessionGateway()
    ): SeasonDetailViewModel = SeasonDetailViewModel(
        discoveryGateway = discovery,
        sessionGateway = session,
        contentMapper = DiscoveryContentMapper(context),
        errorMessages = MarinerErrorMessages(context),
        context = context
    )
}
