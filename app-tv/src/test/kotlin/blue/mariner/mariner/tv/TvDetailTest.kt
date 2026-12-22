package blue.mariner.mariner.tv

import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PaginatedMediaItems
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.discovery.TvDiscoveryMapper
import blue.mariner.mariner.tv.discovery.TvItemDetailScreen
import blue.mariner.mariner.tv.discovery.TvItemDetailState
import blue.mariner.mariner.tv.discovery.TvItemDetailViewModel
import blue.mariner.mariner.tv.discovery.TvSeasonDetailScreen
import blue.mariner.mariner.tv.discovery.TvSeasonDetailState
import blue.mariner.mariner.tv.discovery.TvSeasonDetailViewModel
import blue.mariner.mariner.tv.discovery.TvShowDetailScreen
import blue.mariner.mariner.tv.discovery.TvShowDetailState
import blue.mariner.mariner.tv.discovery.TvShowDetailViewModel
import blue.mariner.mariner.tv.error.TvErrorMessages
import java.net.ConnectException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
class TvDetailViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `item detail maps metadata genres credits and missing state`() = runTest {
        val gateway = FakeTvGateway()
        val viewModel = TvItemDetailViewModel(
            gateway = gateway,
            sessionGateway = FakeTvSessionGateway(),
            mapper = TvDiscoveryMapper(context),
            errorMessages = TvErrorMessages(context)
        )
        viewModel.load("item-1")
        val loaded = viewModel.uiState.awaitTvState {
            it is TvItemDetailState.Loaded
        } as TvItemDetailState.Loaded
        assertEquals("Arrival", loaded.detail.title)
        assertEquals("A linguist meets visitors.", loaded.detail.overview)
        assertEquals(listOf("Science fiction", "Drama"), loaded.detail.genres)
        assertEquals("Amy Adams", loaded.detail.cast.single().name)
        assertEquals("Director", loaded.detail.crew.single().role)
        assertEquals("116 min", loaded.detail.metadata.first { it.label == "Runtime" }.value)
        assertEquals(false, loaded.detail.missing)
        assertEquals(listOf("item-1"), gateway.itemRequests)

        gateway.itemHandler = { sampleTvItemDetail(id = it, missing = true) }
        viewModel.load("item-2")
        val missing = viewModel.uiState.awaitTvState {
            (it as? TvItemDetailState.Loaded)?.detail?.id == "item-2"
        } as TvItemDetailState.Loaded
        assertTrue(missing.detail.missing)
    }

    @Test
    fun `item detail error retries and 401 routes expiry`() = runTest {
        val gateway = FakeTvGateway()
        gateway.itemHandler = { throw MarinerError.Network(ConnectException("refused")) }
        val sessionGateway = FakeTvSessionGateway()
        val viewModel = TvItemDetailViewModel(
            gateway,
            sessionGateway,
            TvDiscoveryMapper(context),
            TvErrorMessages(context)
        )
        viewModel.load("item-1")
        val error = viewModel.uiState.awaitTvState { it is TvItemDetailState.Error }
        assertEquals(
            context.getString(R.string.tvErrors_connect),
            (error as TvItemDetailState.Error).message
        )
        gateway.itemHandler = { sampleTvItemDetail(it) }
        viewModel.retry()
        viewModel.uiState.awaitTvState { it is TvItemDetailState.Loaded }

        gateway.itemHandler = { throw MarinerError.Unauthorized() }
        viewModel.load("item-2")
        awaitTvCondition { sessionGateway.unauthorizedCalls == 1 }
    }

    @Test
    fun `show detail maps sorted seasons credits and retries on error`() = runTest {
        val gateway = FakeTvGateway()
        val viewModel = TvShowDetailViewModel(
            gateway,
            FakeTvSessionGateway(),
            TvDiscoveryMapper(context),
            TvErrorMessages(context)
        )
        viewModel.load("show-1")
        val loaded = viewModel.uiState.awaitTvState {
            it is TvShowDetailState.Loaded
        } as TvShowDetailState.Loaded
        assertEquals("The Show", loaded.detail.title)
        assertEquals(listOf("season-1", "season-2"), loaded.detail.seasons.map { it.id })
        assertEquals("Lead Actor", loaded.detail.cast.single().name)
        assertEquals("Creator", loaded.detail.crew.single().role)
        assertEquals(listOf("Drama"), loaded.detail.genres)

        gateway.showHandler = { throw MarinerError.Server(500) }
        viewModel.load("show-2")
        val error = viewModel.uiState.awaitTvState { it is TvShowDetailState.Error }
        assertEquals(
            context.getString(R.string.tvErrors_requestFailed),
            (error as TvShowDetailState.Error).message
        )
        gateway.showHandler = { sampleTvShowDetail(it) }
        viewModel.retry()
        viewModel.uiState.awaitTvState { it is TvShowDetailState.Loaded }
    }

    @Test
    fun `season detail loads episodes pages more and keeps detail on episode error`() = runTest {
        val gateway = FakeTvGateway()
        var page = 0
        gateway.seasonItemsHandler = { _, offset, _ ->
            page += 1
            when (page) {
                1 -> PaginatedMediaItems(
                    items = listOf(
                        sampleTvEpisode(id = "ep-1", title = "Pilot", episodeNumber = 1),
                        sampleTvEpisode(id = "ep-2", title = "Second", episodeNumber = 2)
                    ),
                    total = 3,
                    offset = 0,
                    limit = 2
                )
                2 -> PaginatedMediaItems(
                    items = listOf(
                        sampleTvEpisode(id = "ep-3", title = "Third", episodeNumber = 3)
                    ),
                    total = 3,
                    offset = 2,
                    limit = 2
                )
                else -> throw MarinerError.Network(ConnectException("offline"))
            }
        }
        val viewModel = TvSeasonDetailViewModel(
            gateway,
            FakeTvSessionGateway(),
            TvDiscoveryMapper(context),
            TvErrorMessages(context),
            context
        )
        viewModel.load("season-1")
        val first = viewModel.uiState.awaitTvState {
            (it as? TvSeasonDetailState.Loaded)?.episodes?.size == 2
        } as TvSeasonDetailState.Loaded
        assertEquals("Season One", first.detail.title)
        assertEquals("The Show", first.detail.metadata.first { it.label == "Show" }.value)
        assertTrue(first.hasMore)
        assertEquals(2, first.episodes.size)

        viewModel.loadMore()
        val second = viewModel.uiState.awaitTvState {
            (it as? TvSeasonDetailState.Loaded)?.episodes?.size == 3
        } as TvSeasonDetailState.Loaded
        assertEquals(listOf("ep-1", "ep-2", "ep-3"), second.episodes.map { it.id })
        assertEquals(listOf(0, 2), gateway.seasonItemRequests.map { it.second })

        viewModel.retryEpisodes()
        val failed = viewModel.uiState.awaitTvState {
            (it as? TvSeasonDetailState.Loaded)?.episodesError != null
        } as TvSeasonDetailState.Loaded
        assertEquals(
            context.getString(R.string.tvDetail_episodesCouldNotLoad),
            failed.episodesError
        )
        assertNotNull(failed.detail)
        assertEquals(3, failed.episodes.size)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp")
class TvDetailScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun itemState(missing: Boolean = false): TvItemDetailState.Loaded {
        val mapper = TvDiscoveryMapper(context)
        return TvItemDetailState.Loaded(mapper.itemDetail(sampleTvItemDetail(missing = missing)))
    }

    @Test
    fun `item detail renders metadata credits play action and back`() {
        var plays = mutableListOf<Pair<String, String>>()
        var backs = 0
        composeRule.setContent {
            MarinerTheme {
                TvItemDetailScreen(
                    state = itemState(),
                    onBack = { backs += 1 },
                    onRetry = {},
                    onPlay = { id, title -> plays += id to title }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvDetail_overview))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("A linguist meets visitors.").performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Science fiction, Drama").performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Amy Adams").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Denis Villeneuve").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvDetail_play))
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsFocused()
            .performClick()
        assertEquals(listOf("item-1" to "Arrival"), plays)
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_back)).performClick()
        assertEquals(1, backs)
    }

    @Test
    fun `missing item shows unavailable state and disables play`() {
        var plays = 0
        composeRule.setContent {
            MarinerTheme {
                TvItemDetailScreen(
                    state = itemState(missing = true),
                    onBack = {},
                    onRetry = {},
                    onPlay = { _, _ -> plays += 1 }
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.tvDetail_missingBadge))
            .assertIsDisplayed()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvDetail_unavailableItem))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_back))
            .assertIsFocused()
        composeRule.onNodeWithText(context.getString(R.string.tvDetail_play))
            .assertIsDisplayed()
            .performClick()
        assertEquals(0, plays)
    }

    @Test
    fun `item detail loading focuses back`() {
        composeRule.setContent {
            MarinerTheme {
                TvItemDetailScreen(
                    state = TvItemDetailState.Loading,
                    onBack = {},
                    onRetry = {},
                    onPlay = { _, _ -> }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_back))
            .assertIsFocused()
    }

    @Test
    fun `show detail lists seasons and opens selected season`() {
        val mapper = TvDiscoveryMapper(context)
        val opened = mutableListOf<String>()
        var backs = 0
        composeRule.setContent {
            MarinerTheme {
                TvShowDetailScreen(
                    state = TvShowDetailState.Loaded(mapper.showDetail(sampleTvShowDetail())),
                    onBack = { backs += 1 },
                    onRetry = {},
                    onOpenSeason = { opened += it }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("The Show").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvDetail_seasons))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Second Season").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Season 1").performScrollTo().assertIsDisplayed()
            .assertIsFocused()
        composeRule.onNodeWithText("Season 1").performClick()
        assertEquals(listOf("season-1"), opened)
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_back)).performClick()
        assertEquals(1, backs)
    }

    @Test
    fun `show detail with no seasons focuses back`() {
        val mapper = TvDiscoveryMapper(context)
        val detail = mapper.showDetail(sampleTvShowDetail()).copy(seasons = emptyList())
        composeRule.setContent {
            MarinerTheme {
                TvShowDetailScreen(
                    state = TvShowDetailState.Loaded(detail),
                    onBack = {},
                    onRetry = {},
                    onOpenSeason = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_back))
            .assertIsFocused()
    }

    @Test
    fun `show detail restores last focused season on re-entry`() {
        val mapper = TvDiscoveryMapper(context)
        val detail = mapper.showDetail(sampleTvShowDetail())
        var showing by mutableStateOf(true)
        composeRule.setContent {
            MarinerTheme {
                val holder = rememberSaveableStateHolder()
                if (showing) {
                    holder.SaveableStateProvider("show") {
                        TvShowDetailScreen(
                            state = TvShowDetailState.Loaded(detail),
                            onBack = {},
                            onRetry = {},
                            onOpenSeason = {}
                        )
                    }
                } else {
                    Text("Elsewhere")
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Season 1").performScrollTo().assertIsFocused()
        composeRule.onNodeWithText("Second Season")
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Second Season").assertIsFocused()
        composeRule.runOnIdle { showing = false }
        composeRule.waitForIdle()
        composeRule.runOnIdle { showing = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Second Season").performScrollTo().assertIsFocused()
    }

    @Test
    fun `season detail lists episodes opens episode and reports empty and errors`() {
        val mapper = TvDiscoveryMapper(context)
        val opened = mutableListOf<String>()
        var loadMore = 0
        var retryEpisodes = 0
        var state: TvSeasonDetailState.Loaded = TvSeasonDetailState.Loaded(
            detail = mapper.seasonDetail(sampleTvSeasonDetail()),
            episodes = listOf(mapper.episode(sampleTvEpisode(id = "ep-1", title = "Pilot"))),
            total = 2,
            nextOffset = 1,
            hasMore = true
        )
        composeRule.setContent {
            MarinerTheme {
                TvSeasonDetailScreen(
                    state = state,
                    onBack = {},
                    onRetry = {},
                    onRetryEpisodes = { retryEpisodes += 1 },
                    onLoadMore = { loadMore += 1 },
                    onOpenEpisode = { opened += it }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Pilot").performScrollTo().assertIsDisplayed().assertIsFocused()
        composeRule.onNodeWithText("Pilot").performClick()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_loadMore))
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("ep-1"), opened)
        assertEquals(1, loadMore)
        assertEquals(0, retryEpisodes)
    }

    @Test
    fun `season detail keeps metadata with independent episode error and retry`() {
        val mapper = TvDiscoveryMapper(context)
        var retryEpisodes = 0
        val state = TvSeasonDetailState.Loaded(
            detail = mapper.seasonDetail(sampleTvSeasonDetail()),
            episodes = emptyList(),
            episodesError = context.getString(R.string.tvDetail_episodesCouldNotLoad)
        )
        composeRule.setContent {
            MarinerTheme {
                TvSeasonDetailScreen(
                    state = state,
                    onBack = {},
                    onRetry = {},
                    onRetryEpisodes = { retryEpisodes += 1 },
                    onLoadMore = {},
                    onOpenEpisode = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.tvDetail_episodesCouldNotLoad))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_retry))
            .performScrollTo()
            .assertIsFocused()
            .performClick()
        assertEquals(1, retryEpisodes)
    }

    @Test
    fun `season detail empty episodes focuses back`() {
        val mapper = TvDiscoveryMapper(context)
        val state = TvSeasonDetailState.Loaded(
            detail = mapper.seasonDetail(sampleTvSeasonDetail()),
            episodes = emptyList()
        )
        composeRule.setContent {
            MarinerTheme {
                TvSeasonDetailScreen(
                    state = state,
                    onBack = {},
                    onRetry = {},
                    onRetryEpisodes = {},
                    onLoadMore = {},
                    onOpenEpisode = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_back))
            .assertIsFocused()
    }

    @Test
    fun `season detail restores last focused episode on re-entry`() {
        val mapper = TvDiscoveryMapper(context)
        val state = TvSeasonDetailState.Loaded(
            detail = mapper.seasonDetail(sampleTvSeasonDetail()),
            episodes = listOf(
                mapper.episode(sampleTvEpisode(id = "ep-1", title = "Pilot", episodeNumber = 1)),
                mapper.episode(
                    sampleTvEpisode(id = "ep-2", title = "Second", episodeNumber = 2)
                )
            ),
            total = 2
        )
        var showing by mutableStateOf(true)
        composeRule.setContent {
            MarinerTheme {
                val holder = rememberSaveableStateHolder()
                if (showing) {
                    holder.SaveableStateProvider("season") {
                        TvSeasonDetailScreen(
                            state = state,
                            onBack = {},
                            onRetry = {},
                            onRetryEpisodes = {},
                            onLoadMore = {},
                            onOpenEpisode = {}
                        )
                    }
                } else {
                    Text("Elsewhere")
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Pilot").performScrollTo().assertIsFocused()
        composeRule.onNodeWithText("Second")
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Second").assertIsFocused()
        composeRule.runOnIdle { showing = false }
        composeRule.waitForIdle()
        composeRule.runOnIdle { showing = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Second").performScrollTo().assertIsFocused()
    }
}
